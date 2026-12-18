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

import com.holzyn.actor.domain.usage.entity.ActorUsageLog;
import com.holzyn.actor.shared.port.project.WorldStoreAccessPort;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Cross-world AI usage archive.
 *
 * <p>{@code sys.usage_log} lives in each world database, so while no world is mounted the catalog can
 * only read the three totals kept on {@code sys.project}. This service mirrors those rows into the
 * catalog once and then incrementally, which is what lets the gallery usage page group by scene,
 * model and date and still report cache tokens and latency.</p>
 *
 * <p>Rows are copied lazily: a project is inspected on the first usage query and again whenever the
 * world may have changed (mounted, freshly closed, or its catalog row was touched by the startup
 * mount reset). The cursor row records how far the copy got, so a repeated page load only reads new
 * rows and never scans the whole archive again.</p>
 *
 * <p>The world connection is borrowed through {@link WorldStoreAccessPort}; this service never opens
 * files itself and never writes to a world database.</p>
 */
@Slf4j
@Service
public class UsageArchiveService {

    /** Rows per JDBC batch. */
    private static final int BATCH_SIZE = 500;

    /** Character ids per name lookup. */
    private static final int NAME_BATCH = 400;

    /** Columns mirrored from {@code sys.usage_log}. */
    private static final String ARCHIVE_COLUMNS = "world_id, source_id, user_id, project_id, character_id, "
            + "character_name, provider_id, scene, model, token_in, token_out, cache_hit_tokens, "
            + "cache_miss_tokens, duration_ms, cost, game_second, created_at";

    private final DataSource registryDataSource;

    private final WorldStoreAccessPort worldStore;

    /** Worlds another request is already archiving. */
    private final Set<Long> inFlight = ConcurrentHashMap.newKeySet();

    public UsageArchiveService(@Qualifier("registryDataSource") DataSource registryDataSource,
                               @Autowired(required = false) WorldStoreAccessPort worldStore) {
        this.registryDataSource = registryDataSource;
        this.worldStore = worldStore;
    }

    /**
     * Archived rows for one user, optionally narrowed to one project and a date range.
     *
     * @param logs           usage rows (newest first)
     * @param characterNames character id to name, resolved at copy time
     * @param available      false when the archive cannot work in this deployment; callers then fall back
     */
    public record Slice(List<ActorUsageLog> logs, Map<Long, String> characterNames, boolean available) {

        static Slice unavailable() {
            return new Slice(List.of(), Map.of(), false);
        }
    }

    /** Catalog row of a project plus its archive cursor. */
    private record ProjectCursor(long id, String worldStatus, LocalDateTime updatedAt,
                                 Long archivedId, LocalDateTime archivedAt) {
    }

    /**
     * Ensures the requested projects are archived and returns their rows.
     *
     * @param userId    owner id
     * @param projectId optional single project
     * @param start     optional lower bound
     * @param end       optional upper bound
     *
     * @return archived slice; {@code available=false} means the caller should use the legacy summary path
     */
    public Slice read(long userId, Long projectId, LocalDateTime start, LocalDateTime end) {
        if (registryDataSource == null || worldStore == null) {
            return Slice.unavailable();
        }
        List<ProjectCursor> projects = projectsOf(userId, projectId);
        if (projects.isEmpty()) {
            return new Slice(List.of(), Map.of(), true);
        }
        for (ProjectCursor p : projects) {
            archiveIfNeeded(p);
        }
        List<Long> ids = projects.stream().map(ProjectCursor::id).toList();
        List<ActorUsageLog> logs = new ArrayList<>();
        Map<Long, String> names = new HashMap<>();
        StringBuilder sql = new StringBuilder("select source_id as id, user_id, project_id, character_id, "
                + "provider_id, scene, model, token_in, token_out, cache_hit_tokens, cache_miss_tokens, "
                + "duration_ms, cost, game_second, created_at, character_name "
                + "from sys.usage_archive where project_id in (")
                .append(placeholders(ids.size())).append(')');
        List<Object> args = new ArrayList<>(ids);
        if (start != null) {
            sql.append(" and created_at >= ?");
            args.add(Timestamp.valueOf(start));
        }
        if (end != null) {
            sql.append(" and created_at <= ?");
            args.add(Timestamp.valueOf(end));
        }
        sql.append(" order by created_at desc, id desc");
        try (Connection c = registryDataSource.getConnection();
             PreparedStatement ps = c.prepareStatement(sql.toString())) {
            bind(ps, args);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    ActorUsageLog l = readLog(rs);
                    logs.add(l);
                    if (l.getCharacterId() != null) {
                        String name = rs.getString("character_name");
                        if (name != null && !name.isBlank()) {
                            names.putIfAbsent(l.getCharacterId(), name);
                        }
                    }
                }
            }
        } catch (SQLException e) {
            log.warn("[usage] 读取用量归档失败（回退摘要列）：{}", e.getMessage());
            return Slice.unavailable();
        }
        return new Slice(logs, names, true);
    }

    /** Projects of a user with their archive cursor (one query, newest state). */
    private List<ProjectCursor> projectsOf(long userId, Long projectId) {
        StringBuilder sql = new StringBuilder(
                "select p.id, p.world_status, p.updated_at, c.archived_id, c.updated_at as archived_at "
                        + "from sys.project p left join sys.usage_archive_cursor c on c.world_id = p.id "
                        + "where p.user_id = ? and (p.deleted is null or p.deleted = false)");
        if (projectId != null) {
            sql.append(" and p.id = ?");
        }
        sql.append(" order by p.id");
        List<ProjectCursor> out = new ArrayList<>();
        try (Connection c = registryDataSource.getConnection();
             PreparedStatement ps = c.prepareStatement(sql.toString())) {
            ps.setLong(1, userId);
            if (projectId != null) {
                ps.setLong(2, projectId);
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(new ProjectCursor(rs.getLong("id"), rs.getString("world_status"),
                            timeOf(rs, "updated_at"), nullableLong(rs, "archived_id"), timeOf(rs, "archived_at")));
                }
            }
        } catch (SQLException e) {
            log.debug("[usage] 读取项目归档状态失败：{}", e.getMessage());
        }
        return out;
    }

    /**
     * Copies the project's pending usage rows when the catalog row changed since the last copy.
     *
     * <p>A mounted world is copied on every query because its rows keep growing; a closed world is
     * copied only when {@code updated_at} is newer than the cursor, which is exactly the close and the
     * startup mount reset.</p>
     */
    private void archiveIfNeeded(ProjectCursor p) {
        if (!needsArchive(p)) {
            return;
        }
        if (!inFlight.add(p.id())) {
            return;
        }
        try {
            long after = p.archivedId() == null ? 0L : p.archivedId();
            List<ActorUsageLog> rows = new ArrayList<>();
            Map<Long, String> names = new HashMap<>();
            long[] max = {after};
            worldStore.withWorldDb(p.id(), conn -> {
                rows.addAll(readWorldRows(conn, after, max));
                names.putAll(readNames(conn, rows));
            });
            writeRows(p.id(), rows, names, max[0], p.archivedId() == null);
        } catch (RuntimeException e) {
            log.debug("[usage] 世界用量归档跳过 world={}：{}", p.id(), e.getMessage());
        } finally {
            inFlight.remove(p.id());
        }
    }

    /** Whether the catalog row suggests rows were written since the last copy. */
    private boolean needsArchive(ProjectCursor p) {
        if (p.archivedId() == null) {
            return true;
        }
        if (p.worldStatus() != null && !"closed".equalsIgnoreCase(p.worldStatus())) {
            return true;
        }
        return p.updatedAt() != null && p.archivedAt() != null && p.updatedAt().isAfter(p.archivedAt());
    }

    /** Reads world usage rows newer than the cursor; updates {@code max[0]} to the highest id. */
    private List<ActorUsageLog> readWorldRows(Connection conn, long after, long[] max) {
        String sql = "select id, user_id, project_id, character_id, provider_id, scene, model, token_in, "
                + "token_out, prompt_cache_hit_tokens as cache_hit_tokens, "
                + "prompt_cache_miss_tokens as cache_miss_tokens, duration_ms, cost, "
                + "game_second, created_at from sys.usage_log where id > ? order by id";
        List<ActorUsageLog> rows = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, after);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    ActorUsageLog l = readLog(rs);
                    rows.add(l);
                    if (l.getId() != null && l.getId() > max[0]) {
                        max[0] = l.getId();
                    }
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("read world usage failed: " + e.getMessage(), e);
        }
        return rows;
    }

    /** Resolves character names inside the world, because the gallery has no world library to join. */
    private Map<Long, String> readNames(Connection conn, List<ActorUsageLog> rows) {
        Set<Long> ids = new LinkedHashSet<>();
        for (ActorUsageLog l : rows) {
            if (l.getCharacterId() != null) {
                ids.add(l.getCharacterId());
            }
        }
        Map<Long, String> names = new HashMap<>();
        if (ids.isEmpty()) {
            return names;
        }
        List<Long> all = new ArrayList<>(ids);
        for (int from = 0; from < all.size(); from += NAME_BATCH) {
            List<Long> chunk = all.subList(from, Math.min(all.size(), from + NAME_BATCH));
            String sql = "select id, name from act.profile where id in (" + placeholders(chunk.size()) + ")";
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                for (int i = 0; i < chunk.size(); i++) {
                    ps.setLong(i + 1, chunk.get(i));
                }
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        names.put(rs.getLong("id"), rs.getString("name"));
                    }
                }
            } catch (SQLException e) {
                throw new IllegalStateException("read world character names failed: " + e.getMessage(), e);
            }
        }
        return names;
    }

    /** Writes mirrored rows and advances the cursor in one registry transaction. */
    private void writeRows(long worldId, List<ActorUsageLog> rows, Map<Long, String> names,
                           long maxId, boolean cursorMissing) {
        if (rows.isEmpty() && !cursorMissing) {
            return;
        }
        try (Connection c = registryDataSource.getConnection()) {
            boolean autoCommit = c.getAutoCommit();
            c.setAutoCommit(false);
            try {
                if (!rows.isEmpty()) {
                    String sql = "merge into sys.usage_archive (" + ARCHIVE_COLUMNS + ") key (world_id, source_id) "
                            + "values (" + "?,".repeat(16) + "?)";
                    try (PreparedStatement ps = c.prepareStatement(sql)) {
                        int n = 0;
                        for (ActorUsageLog l : rows) {
                            bindArchive(ps, worldId, l, names.get(l.getCharacterId()));
                            ps.addBatch();
                            if (++n % BATCH_SIZE == 0) {
                                ps.executeBatch();
                            }
                        }
                        if (n % BATCH_SIZE != 0) {
                            ps.executeBatch();
                        }
                    }
                }
                try (PreparedStatement ps = c.prepareStatement(
                        "merge into sys.usage_archive_cursor (world_id, archived_id, updated_at) "
                                + "key (world_id) values (?,?,?)")) {
                    ps.setLong(1, worldId);
                    ps.setLong(2, maxId);
                    ps.setTimestamp(3, Timestamp.valueOf(LocalDateTime.now()));
                    ps.executeUpdate();
                }
                c.commit();
            } catch (SQLException e) {
                c.rollback();
                throw e;
            } finally {
                c.setAutoCommit(autoCommit);
            }
        } catch (SQLException e) {
            log.warn("[usage] 写入用量归档失败 world={}：{}", worldId, e.getMessage());
        }
    }

    /** Binds one mirrored row. */
    private static void bindArchive(PreparedStatement ps, long worldId, ActorUsageLog l, String characterName)
            throws SQLException {
        int i = 1;
        ps.setLong(i++, worldId);
        ps.setLong(i++, l.getId() == null ? 0L : l.getId());
        ps.setLong(i++, l.getUserId() == null ? 0L : l.getUserId());
        nullableLong(ps, i++, l.getProjectId());
        nullableLong(ps, i++, l.getCharacterId());
        ps.setString(i++, characterName);
        nullableLong(ps, i++, l.getProviderId());
        ps.setString(i++, l.getScene());
        ps.setString(i++, l.getModel());
        nullableInt(ps, i++, l.getTokenIn());
        nullableInt(ps, i++, l.getTokenOut());
        nullableInt(ps, i++, l.getCacheHitTokens());
        nullableInt(ps, i++, l.getCacheMissTokens());
        nullableInt(ps, i++, l.getDurationMs());
        ps.setBigDecimal(i++, l.getCost() == null ? BigDecimal.ZERO : l.getCost());
        nullableLong(ps, i++, l.getGameSecond());
        ps.setTimestamp(i, l.getCreatedAt() == null ? null : Timestamp.valueOf(l.getCreatedAt()));
    }

    /** Reads one row (world or archive, same column names). */
    private static ActorUsageLog readLog(ResultSet rs) throws SQLException {
        ActorUsageLog l = new ActorUsageLog();
        l.setId(rs.getLong("id"));
        l.setUserId(rs.getLong("user_id"));
        l.setProjectId(nullableLong(rs, "project_id"));
        l.setCharacterId(nullableLong(rs, "character_id"));
        l.setProviderId(nullableLong(rs, "provider_id"));
        l.setScene(rs.getString("scene"));
        l.setModel(rs.getString("model"));
        l.setTokenIn(rs.getInt("token_in"));
        l.setTokenOut(rs.getInt("token_out"));
        l.setCacheHitTokens(rs.getInt("cache_hit_tokens"));
        l.setCacheMissTokens(rs.getInt("cache_miss_tokens"));
        l.setDurationMs(rs.getInt("duration_ms"));
        l.setCost(rs.getBigDecimal("cost"));
        l.setGameSecond(nullableLong(rs, "game_second"));
        l.setCreatedAt(timeOf(rs, "created_at"));
        return l;
    }

    private static void bind(PreparedStatement ps, List<Object> args) throws SQLException {
        for (int i = 0; i < args.size(); i++) {
            ps.setObject(i + 1, args.get(i));
        }
    }

    private static String placeholders(int count) {
        return String.join(",", java.util.Collections.nCopies(count, "?"));
    }

    private static void nullableLong(PreparedStatement ps, int index, Long value) throws SQLException {
        if (value == null) {
            ps.setNull(index, java.sql.Types.BIGINT);
        } else {
            ps.setLong(index, value);
        }
    }

    private static void nullableInt(PreparedStatement ps, int index, Integer value) throws SQLException {
        if (value == null) {
            ps.setNull(index, java.sql.Types.INTEGER);
        } else {
            ps.setInt(index, value);
        }
    }

    private static Long nullableLong(ResultSet rs, String column) throws SQLException {
        long v = rs.getLong(column);
        return rs.wasNull() ? null : v;
    }

    private static LocalDateTime timeOf(ResultSet rs, String column) throws SQLException {
        Timestamp ts = rs.getTimestamp(column);
        return ts == null ? null : ts.toLocalDateTime();
    }
}
