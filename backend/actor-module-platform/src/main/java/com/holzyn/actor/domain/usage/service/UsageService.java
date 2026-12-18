/*
 * Copyright (c) 2026 HONGYUN
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package com.holzyn.actor.domain.usage.service;

import com.holzyn.actor.shared.port.project.ProjectPort;
import com.holzyn.actor.domain.usage.entity.ActorUsageLog;
import com.holzyn.actor.domain.usage.repository.ActorUsageLogRepository;
import com.holzyn.actor.shared.dto.character.CharacterProfileView;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * AI usage statistics service.
 *
 * <p>Responsibilities: aggregate {@code sys.usage_log} for the current user by project, model, scene
 * and date, and return the detail rows behind the gallery usage page. Every read is scoped by user
 * ownership.</p>
 *
 * <p>Storage has two shapes since split storage (V1.1.2-beta.1):</p>
 * <ul>
 *   <li><b>World mounted</b>: {@code sys.usage_log} is readable live and every dimension is exact.</li>
 *   <li><b>No world mounted</b>: the catalog database has no usage rows of its own, so the archive
 *       built by {@link UsageArchiveService} is the source. It mirrors world rows on first use and on
 *       every world close, keeping scene/model/date/cache/latency available outside a world.</li>
 * </ul>
 *
 * <p>The catalog summary columns on {@code sys.project} remain the last-resort fallback when a world
 * file is missing, so totals never silently disappear.</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class UsageService {

    /** Maximum detail rows returned in one response; totals and groups always cover every row. */
    static final int DETAIL_LIMIT = 2000;

    /** Usage log repository. */
    private final ActorUsageLogRepository logRepository;

    /** Project port (resolves project names and ownership). */
    private final ProjectPort projectPort;

    /**
     * Character read port.
     *
     * <p>Usage statistics only need the id-to-name mapping, which is a read model rather than an
     * entity; the port keeps the usage domain from importing npc repositories.</p>
     */
    private final CharacterQueryPort characterRepository;

    /**
     * Catalog data source, used by the legacy summary path when the archive is unavailable.
     *
     * <p>Field injection keeps the constructor stable for existing tests.</p>
     */
    @Autowired(required = false)
    @Qualifier("registryDataSource")
    private DataSource registryDataSource;

    /** Cross-world archive; a null value in narrow unit tests falls back to the catalog summary. */
    private final UsageArchiveService usageArchiveService;

    /**
     * Aggregates usage for one user with optional project, scene, model and date filters.
     *
     * @param userId owner id
     * @param projectId optional project filter
     * @param scene optional scene filter
     * @param model optional model filter
     * @param startDate optional start date (yyyy-MM-dd)
     * @param endDate optional end date (yyyy-MM-dd)
     *
     * @return summary, grouped dimensions, detail rows and mode marker
     */
    public Map<String, Object> stats(Long userId, Long projectId, String scene, String model,
                                     String startDate, String endDate) {
        if (projectId != null && worldMounted()) {
            return liveStats(userId, projectId, scene, model, startDate, endDate);
        }
        return archivedStats(userId, projectId, scene, model, startDate, endDate);
    }

    /**
     * Live aggregation while a world is mounted.
     *
     * @param userId owner id
     * @param projectId project filter
     * @param scene scene filter
     * @param model model filter
     * @param startDate start date
     * @param endDate end date
     *
     * @return usage map
     */
    private Map<String, Object> liveStats(Long userId, Long projectId, String scene, String model,
                                          String startDate, String endDate) {
        LocalDateTime start = parseDate(startDate, true);
        LocalDateTime end = parseDate(endDate, false);
        List<ActorUsageLog> logs;
        if (start != null && end != null) {
            logs = logRepository.findByUserIdAndCreatedAtBetweenOrderByIdDesc(userId, start, end);
        } else {
            logs = logRepository.findByUserIdOrderByIdDesc(userId);
        }
        List<ActorUsageLog> filtered = filter(logs, projectId, scene, model);
        Set<Long> charIds = characterIds(filtered);
        Map<Long, String> charNames = characterNameMap(userId, charIds);
        Map<String, Object> result = baseResult(filtered, userId, charNames);
        result.put("mode", "live");
        return result;
    }

    /**
     * Aggregation from the cross-world archive while no world is mounted.
     *
     * <p>Falls back to {@link #registryStats} when the archive is not wired or cannot copy a world,
     * which keeps totals available even if an archive file is missing.</p>
     *
     * @param userId owner id
     * @param projectId project filter
     * @param scene scene filter
     * @param model model filter
     * @param startDate start date
     * @param endDate end date
     *
     * @return usage map
     */
    private Map<String, Object> archivedStats(Long userId, Long projectId, String scene, String model,
                                              String startDate, String endDate) {
        if (usageArchiveService == null) {
            return registryStats(userId, projectId);
        }
        UsageArchiveService.Slice slice = usageArchiveService.read(userId, projectId,
                parseDate(startDate, true), parseDate(endDate, false));
        if (!slice.available()) {
            return registryStats(userId, projectId);
        }
        List<ActorUsageLog> filtered = filter(slice.logs(), projectId, scene, model);
        Map<String, Object> result = baseResult(filtered, userId, slice.characterNames());
        result.put("mode", "archive");
        return result;
    }

    /** Applies the in-memory project/scene/model filters shared by both storage shapes. */
    private static List<ActorUsageLog> filter(List<ActorUsageLog> logs, Long projectId, String scene, String model) {
        return logs.stream()
                .filter(l -> projectId == null || projectId.equals(l.getProjectId()))
                .filter(l -> scene == null || scene.isBlank() || scene.equals(l.getScene()))
                .filter(l -> model == null || model.isBlank() || model.equals(l.getModel()))
                .toList();
    }

    /** Character ids referenced by the rows. */
    private static Set<Long> characterIds(List<ActorUsageLog> logs) {
        return logs.stream()
                .map(ActorUsageLog::getCharacterId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
    }

    /**
     * Builds the response shared by live and archived aggregation.
     *
     * <p>Detail rows are capped at {@link #DETAIL_LIMIT}; totals and groups always cover the full
     * filtered set, and {@code byCharacter} is computed here so the cap does not skew it.</p>
     */
    private Map<String, Object> baseResult(List<ActorUsageLog> filtered, Long userId,
                                           Map<Long, String> charNames) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("summary", summary(filtered));
        result.put("byProject", groupBy(filtered,
                l -> String.valueOf(l.getProjectId() == null ? 0 : l.getProjectId()),
                id -> projectName(userId, id)));
        result.put("byScene", groupBy(filtered, l -> l.getScene() == null ? "unknown" : l.getScene(),
                UsageService::sceneName));
        result.put("byModel", groupBy(filtered, l -> l.getModel() == null ? "unknown" : l.getModel(),
                m -> m));
        result.put("byDate", groupBy(filtered, l -> l.getCreatedAt() == null
                ? "" : l.getCreatedAt().toLocalDate().toString(), d -> d));
        result.put("byCharacter", groupBy(filtered, UsageService::characterKey,
                key -> characterLabel(key, charNames)));
        result.put("detail", detailRows(filtered, charNames));
        result.put("detailTruncated", filtered.size() > DETAIL_LIMIT);
        return result;
    }

    /** Grouping key for character aggregation (0 means project-level rows). */
    private static String characterKey(ActorUsageLog l) {
        return l.getCharacterId() == null ? "0" : String.valueOf(l.getCharacterId());
    }

    /** Display label for a character grouping key. */
    private static String characterLabel(String key, Map<Long, String> names) {
        if ("0".equals(key)) {
            return "项目级";
        }
        try {
            Long id = Long.parseLong(key);
            String name = names.get(id);
            return name == null || name.isBlank() ? "角色 " + id : name;
        } catch (NumberFormatException e) {
            return "角色 " + key;
        }
    }

    /** Detail rows, newest first, capped to {@link #DETAIL_LIMIT}. */
    private static List<Map<String, Object>> detailRows(List<ActorUsageLog> logs, Map<Long, String> names) {
        List<ActorUsageLog> page = logs.size() <= DETAIL_LIMIT ? logs : logs.subList(0, DETAIL_LIMIT);
        return page.stream()
                .map(l -> detailRow(l, characterLabel(characterKey(l), names), sceneName(l.getScene())))
                .toList();
    }

    /**
     * Whether a world library is currently readable.
     *
     * <p>A null project port (unit test without Spring) is treated as mounted so legacy tests keep
     * exercising the {@code sys.usage_log} path.</p>
     *
     * @return true = live usage rows are available
     */
    boolean worldMounted() {
        return projectPort.worldSessionOpen();
    }

    /**
     * Last-resort totals from {@code sys.project} summary columns.
     *
     * <p>Only used when the archive cannot run. It never opens a world database and therefore has no
     * scene/model/date detail, cache tokens or latency; those columns stay zero on purpose.</p>
     *
     * @param userId owner id
     * @param projectId optional project filter
     *
     * @return usage map with {@code mode=registry}
     */
    Map<String, Object> registryStats(Long userId, Long projectId) {
        List<Map<String, Object>> byProject = new ArrayList<>();
        long tokenIn = 0;
        long tokenOut = 0;
        long count = 0;
        if (registryDataSource != null && userId != null) {
            StringBuilder sql = new StringBuilder("select id, name, coalesce(token_in_total, 0), "
                    + "coalesce(token_out_total, 0), coalesce(ai_call_count, 0) from sys.project "
                    + "where user_id = ? and (deleted is null or deleted = false)");
            if (projectId != null) {
                sql.append(" and id = ?");
            }
            try (Connection c = registryDataSource.getConnection();
                 PreparedStatement ps = c.prepareStatement(sql.toString())) {
                ps.setLong(1, userId);
                if (projectId != null) {
                    ps.setLong(2, projectId);
                }
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        long tin = rs.getLong(3);
                        long tout = rs.getLong(4);
                        long n = rs.getLong(5);
                        Map<String, Object> row = new LinkedHashMap<>();
                        row.put("key", String.valueOf(rs.getLong(1)));
                        row.put("label", rs.getString(2));
                        row.put("count", n);
                        row.put("tokenIn", tin);
                        row.put("tokenOut", tout);
                        row.put("cacheHit", 0);
                        row.put("cacheMiss", 0);
                        row.put("cacheHitRate", 0.0);
                        row.put("durationMs", 0);
                        byProject.add(row);
                        tokenIn += tin;
                        tokenOut += tout;
                        count += n;
                    }
                }
            } catch (SQLException e) {
                log.warn("[usage] reading project summary failed (empty totals returned): {}", e.getMessage());
            }
        }
        byProject.sort((a, b) -> Long.compare((long) b.get("count"), (long) a.get("count")));

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("count", count);
        summary.put("tokenIn", tokenIn);
        summary.put("tokenOut", tokenOut);
        summary.put("cacheHit", 0);
        summary.put("cacheMiss", 0);
        summary.put("cacheHitRate", 0.0);
        summary.put("durationMs", 0);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("mode", "registry");
        result.put("summary", summary);
        result.put("byProject", byProject);
        result.put("byScene", List.of());
        result.put("byModel", List.of());
        result.put("byDate", List.of());
        result.put("byCharacter", List.of());
        result.put("detail", List.of());
        result.put("detailTruncated", false);
        return result;
    }

    /**
     * Summary counters (calls, input/output tokens, cache tokens, latency).
     *
     * @param logs usage rows
     *
     * @return summary map
     */
    static Map<String, Object> summary(List<ActorUsageLog> logs) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("count", logs.size());
        m.put("tokenIn", logs.stream().mapToInt(l -> l.getTokenIn() == null ? 0 : l.getTokenIn()).sum());
        m.put("tokenOut", logs.stream().mapToInt(l -> l.getTokenOut() == null ? 0 : l.getTokenOut()).sum());
        int cacheHit = logs.stream().mapToInt(l -> l.getCacheHitTokens() == null ? 0 : l.getCacheHitTokens()).sum();
        int cacheMiss = logs.stream().mapToInt(l -> effectiveMiss(l.getTokenIn(), l.getCacheHitTokens(),
                l.getCacheMissTokens())).sum();
        m.put("cacheHit", cacheHit);
        m.put("cacheMiss", cacheMiss);
        m.put("cacheHitRate", cacheHitRate(cacheHit, cacheMiss));
        m.put("durationMs", logs.stream().mapToInt(l -> l.getDurationMs() == null ? 0 : l.getDurationMs()).sum());
        return m;
    }

    /**
     * Effective miss tokens (historical self-healing).
     *
     * <p>Some gateways only return {@code prompt_cache_hit_tokens} and omit the miss count, which
     * would make the hit rate a constant 100%. When miss is zero but hit is positive and the prompt is
     * larger than the hit, the miss is derived as {@code tokenIn - hit}.</p>
     *
     * @param tokenIn input tokens (nullable)
     * @param hit cached input tokens (nullable)
     * @param miss reported miss tokens (nullable)
     *
     * @return effective miss tokens
     */
    public static int effectiveMiss(Integer tokenIn, Integer hit, Integer miss) {
        return com.holzyn.actor.shared.util.AiUsageTexts.effectiveMiss(tokenIn, hit, miss);
    }

    /**
     * Input cache hit rate (percent, one decimal).
     *
     * @param hit cached input tokens
     * @param miss non-cached input tokens
     *
     * @return rate in 0-100, or 0 when no cache data exists
     */
    static double cacheHitRate(int hit, int miss) {
        long total = (long) hit + miss;
        return total == 0 ? 0.0 : Math.round(hit * 1000.0 / total) / 10.0;
    }

    /**
     * Groups rows by a key and aggregates counters.
     *
     * @param logs usage rows
     * @param keyExtractor grouping key
     * @param labelResolver display label
     *
     * @return groups sorted by call count descending
     */
    static List<Map<String, Object>> groupBy(List<ActorUsageLog> logs, Function<ActorUsageLog, String> keyExtractor,
                                             Function<String, String> labelResolver) {
        Map<String, List<ActorUsageLog>> groups = logs.stream().collect(Collectors.groupingBy(keyExtractor));
        return groups.entrySet().stream()
                .map(e -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("key", e.getKey());
                    m.put("label", labelResolver.apply(e.getKey()));
                    m.put("count", e.getValue().size());
                    m.put("tokenIn", e.getValue().stream().mapToInt(l -> l.getTokenIn() == null ? 0 : l.getTokenIn()).sum());
                    m.put("tokenOut", e.getValue().stream().mapToInt(l -> l.getTokenOut() == null ? 0 : l.getTokenOut()).sum());
                    int gHit = e.getValue().stream().mapToInt(l -> l.getCacheHitTokens() == null ? 0 : l.getCacheHitTokens()).sum();
                    int gMiss = e.getValue().stream().mapToInt(l -> effectiveMiss(l.getTokenIn(), l.getCacheHitTokens(),
                            l.getCacheMissTokens())).sum();
                    m.put("cacheHit", gHit);
                    m.put("cacheMiss", gMiss);
                    m.put("cacheHitRate", cacheHitRate(gHit, gMiss));
                    m.put("durationMs", e.getValue().stream().mapToInt(l -> l.getDurationMs() == null ? 0 : l.getDurationMs()).sum());
                    return m;
                })
                .sorted((a, b) -> Integer.compare((int) b.get("count"), (int) a.get("count")))
                .toList();
    }

    /**
     * Resolves a project name (id=0 means unattributed rows).
     *
     * @param userId owner id
     * @param idStr project id string
     *
     * @return display name
     */
    private String projectName(Long userId, String idStr) {
        if ("0".equals(idStr)) {
            return "未归属项目";
        }
        try {
            Long id = Long.parseLong(idStr);
            com.holzyn.actor.shared.dto.project.ProjectDetailView view =
                    userId == null ? null : projectPort.detailOf(id);
            if (view == null || !userId.equals(view.userId()) || view.name() == null) {
                return "项目 " + id;
            }
            return view.name();
        } catch (Exception e) {
            return "项目 " + idStr;
        }
    }

    /**
     * Resolves character names in bulk, limited to characters owned by the current user.
     *
     * @param userId owner id
     * @param ids character ids (nullable)
     *
     * @return id-to-name map (missing characters omitted)
     */
    private Map<Long, String> characterNameMap(Long userId, Collection<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return Map.of();
        }
        Set<Long> ownedProjectIds = new HashSet<>(projectPort.projectIdsOf(userId));
        return characterRepository.profilesOf(new ArrayList<>(ids)).stream()
                .filter(c -> c.projectId() != null && ownedProjectIds.contains(c.projectId()))
                .collect(Collectors.toMap(CharacterProfileView::characterId, CharacterProfileView::name,
                        (a, b) -> a));
    }

    /**
     * Converts one usage row to the front-end shape.
     *
     * <p>Keeps every persisted field and adds the resolved character name and scene label. Package
     * private so unit tests can assert the shape.</p>
     *
     * @param l usage row
     * @param characterName resolved name or fallback text
     * @param sceneName resolved scene label
     *
     * @return detail row
     */
    static Map<String, Object> detailRow(ActorUsageLog l, String characterName, String sceneName) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", l.getId());
        m.put("userId", l.getUserId());
        m.put("projectId", l.getProjectId());
        m.put("characterId", l.getCharacterId());
        m.put("providerId", l.getProviderId());
        m.put("model", l.getModel());
        m.put("scene", l.getScene());
        m.put("tokenIn", l.getTokenIn());
        m.put("tokenOut", l.getTokenOut());
        m.put("cacheHitTokens", l.getCacheHitTokens());
        m.put("cacheMissTokens", effectiveMiss(l.getTokenIn(), l.getCacheHitTokens(), l.getCacheMissTokens()));
        m.put("durationMs", l.getDurationMs());
        m.put("cost", l.getCost());
        m.put("createdAt", l.getCreatedAt());
        m.put("characterName", characterName);
        m.put("sceneName", sceneName);
        return m;
    }

    /**
     * Scene label.
     *
     * <p>Kept public because the debug usage aggregation reuses the same labels; two label tables
     * would drift apart on the next new scene code.</p>
     *
     * @param scene scene code
     *
     * @return readable label
     */
    public static String sceneName(String scene) {
        return com.holzyn.actor.shared.util.AiUsageTexts.sceneName(scene);
    }

    /**
     * Parses a date filter bound.
     *
     * @param raw raw yyyy-MM-dd text
     * @param isStart true for 00:00, false for 23:59:59.999
     *
     * @return bound or null when unparseable
     */
    private LocalDateTime parseDate(String raw, boolean isStart) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            LocalDate d = LocalDate.parse(raw.trim(), DateTimeFormatter.ISO_LOCAL_DATE);
            return isStart ? d.atStartOfDay() : d.atStartOfDay().plusDays(1).minusNanos(1);
        } catch (Exception e) {
            return null;
        }
    }
}
