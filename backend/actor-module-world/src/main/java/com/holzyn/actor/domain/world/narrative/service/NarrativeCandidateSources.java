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

package com.holzyn.actor.domain.world.narrative.service;

import com.holzyn.actor.domain.world.entity.ActorWorldSetting;
import com.holzyn.actor.domain.world.narrative.entity.NarrativeThread;
import com.holzyn.actor.domain.world.narrative.model.NarrativeCandidate;
import com.holzyn.actor.domain.world.repository.ActorWorldSettingRepository;
import com.holzyn.actor.shared.dto.character.CharacterGoalView;
import com.holzyn.actor.shared.dto.world.WorldEventQuery;
import com.holzyn.actor.shared.dto.world.WorldEventView;
import com.holzyn.actor.shared.dto.world.WorldFactView;
import com.holzyn.actor.shared.port.character.CharacterGoalPort;
import com.holzyn.actor.shared.port.world.WorldEventQueryPort;
import com.holzyn.actor.shared.port.world.WorldFactPort;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Reads the world and turns what is already there into narrative candidates.
 *
 * <p>Nothing here calls a model. Selection has to stay explainable and cheap: four sources
 * (open lines, world events, promises, goals) plus one seed read from the world setting, all
 * scored by {@link NarrativeThreadService}. Keeping the reads in one place also means the
 * director never queries the world directly.</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class NarrativeCandidateSources {

    /** Keywords that mark a world-setting sentence as a standing conflict. */
    private static final List<String> CONFLICT_MARKERS = List.of(
            "争", "仇", "怨", "税", "灾", "禁", "限", "夺", "占", "斗", "讼", "债", "荒", "疫", "役", "掠");

    private final WorldEventQueryPort worldEventQueryPort;
    private final WorldFactPort worldFactPort;
    private final CharacterGoalPort characterGoalPort;
    private final ActorWorldSettingRepository worldSettingRepository;

    /**
     * Builds the candidate list for one day.
     *
     * @param projectId project id
     * @param day game day being planned
     * @param liveThreads threads that are still open
     * @param recentEventDays how many days back world events are considered
     * @return candidates, deduplicated by title, highest base score first
     */
    public List<NarrativeCandidate> gather(long projectId, long day, List<NarrativeThread> liveThreads,
                                           int recentEventDays) {
        List<NarrativeCandidate> out = new ArrayList<>();
        out.addAll(continuations(liveThreads, day));
        out.addAll(worldEvents(projectId, day, Math.max(1, recentEventDays)));
        out.addAll(promises(projectId, day));
        out.addAll(goals(projectId));
        NarrativeCandidate seed = settingConflict(projectId);
        if (seed != null) {
            out.add(seed);
        }
        return dedupe(out);
    }

    /**
     * Continues open lines; the longer a line has been running, the more it wants a payoff.
     */
    private List<NarrativeCandidate> continuations(List<NarrativeThread> liveThreads, long day) {
        List<NarrativeCandidate> out = new ArrayList<>();
        for (NarrativeThread thread : liveThreads) {
            long daysOpen = Math.max(0L, day - (thread.getStartDay() == null ? day : thread.getStartDay()));
            out.add(new NarrativeCandidate(thread.getTitle(), thread.getPremise(), thread.getStakes(),
                    NarrativeThread.ORIGIN_OPEN_THREAD, (int) (40 + daysOpen * 5), List.of(), null,
                    thread.getTargetDay(), thread.getId(), daysOpen, thread.getLastEvidenceDay()));
        }
        return out;
    }

    /**
     * Promotes recent world events into candidates. Events the director itself published are
     * skipped, otherwise each day would feed on yesterday's own beat.
     */
    private List<NarrativeCandidate> worldEvents(long projectId, long day, int recentEventDays) {
        long fromHour = Math.max(0L, (day - recentEventDays) * 24L);
        List<NarrativeCandidate> out = new ArrayList<>();
        for (String kind : List.of("world", "event", "macro")) {
            List<WorldEventView> views;
            try {
                views = worldEventQueryPort.query(projectId,
                        new WorldEventQuery(kind, null, null, null, fromHour, null, 6));
            } catch (Exception e) {
                log.warn("[叙事] 世界事件读取失败（源跳过）: project={} kind={} : {}", projectId, kind, e.getMessage());
                continue;
            }
            for (WorldEventView view : views) {
                if (view == null || isOwnBeat(view)) {
                    continue;
                }
                String title = firstNonBlank(view.title(), abbreviate(view.content(), 40));
                if (title == null) {
                    continue;
                }
                int importance = view.importance() == null ? 3 : view.importance();
                String premise = firstNonBlank(view.content(), title);
                out.add(NarrativeCandidate.fresh(title, abbreviate(premise, 200), null,
                        NarrativeThread.ORIGIN_WORLD_EVENT, 25 + importance * 3,
                        view.characterRefs() == null ? List.of() : view.characterRefs(),
                        view.locationName(), null));
            }
        }
        return out;
    }

    /**
     * Promises are contract facts; an overdue promise is the strongest hook the world has.
     */
    private List<NarrativeCandidate> promises(long projectId, long day) {
        List<NarrativeCandidate> out = new ArrayList<>();
        List<WorldFactView> facts;
        try {
            facts = worldFactPort.byType(projectId, "contract", "active", 10);
        } catch (Exception e) {
            log.warn("[叙事] 承诺事实读取失败（源跳过）: project={} : {}", projectId, e.getMessage());
            return out;
        }
        for (WorldFactView fact : facts) {
            if (fact == null) {
                continue;
            }
            String title = firstNonBlank(fact.name(), fact.factKey());
            if (title == null) {
                continue;
            }
            Long dueDay = fact.validToGameSecond() == null ? null : Math.floorDiv(fact.validToGameSecond(), 86400L);
            long overdue = dueDay == null ? 0L : Math.max(0L, day - dueDay);
            out.add(NarrativeCandidate.fresh(title, abbreviate(firstNonBlank(fact.stateText(), title), 200),
                    "若不能兑现，承诺会变成怨言", NarrativeThread.ORIGIN_PROMISE,
                    (int) (30 + overdue * 10), List.of(), null, dueDay));
        }
        return out;
    }

    /**
     * Active goals are the weakest source: they are intentions, not events, but they carry a name.
     */
    private List<NarrativeCandidate> goals(long projectId) {
        List<NarrativeCandidate> out = new ArrayList<>();
        List<CharacterGoalView> goals;
        try {
            goals = characterGoalPort.goalsOfProject(projectId);
        } catch (Exception e) {
            log.warn("[叙事] 角色目标读取失败（源跳过）: project={} : {}", projectId, e.getMessage());
            return out;
        }
        Set<String> agents = new LinkedHashSet<>();
        for (CharacterGoalView goal : goals) {
            if (goal == null || goal.title() == null || goal.title().isBlank()) {
                continue;
            }
            if (goal.status() != null && !"active".equalsIgnoreCase(goal.status())) {
                continue;
            }
            if (goal.agentRef() == null || goal.agentRef().isBlank() || !agents.add(goal.agentRef())) {
                continue;
            }
            if (agents.size() > 8) {
                break;
            }
            out.add(NarrativeCandidate.fresh(goal.title(),
                    abbreviate(firstNonBlank(goal.description(), goal.title()), 200),
                    null, NarrativeThread.ORIGIN_GOAL, 15, List.of(goal.agentRef()), null, null));
        }
        return out;
    }

    /**
     * One standing conflict named by the world setting, if any sentence reads like one.
     */
    private NarrativeCandidate settingConflict(long projectId) {
        ActorWorldSetting setting;
        try {
            setting = worldSettingRepository.findTopByProjectIdOrderByVersionDesc(projectId).orElse(null);
        } catch (Exception e) {
            log.warn("[叙事] 世界设定读取失败（源跳过）: project={} : {}", projectId, e.getMessage());
            return null;
        }
        if (setting == null) {
            return null;
        }
        String text = String.join("\n", nullToEmpty(setting.getFactions()), nullToEmpty(setting.getHistory()),
                nullToEmpty(setting.getFreeText()));
        String line = firstConflictLine(text);
        if (line == null) {
            return null;
        }
        return NarrativeCandidate.fresh(abbreviate(line, 40), abbreviate(line, 200),
                "旧怨未解，谁先退让谁吃亏", NarrativeThread.ORIGIN_SEED, 35, List.of(), null, null);
    }

    /**
     * First sentence that names a conflict, trimmed to a usable length.
     */
    static String firstConflictLine(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        for (String raw : text.split("[\\n。；;]")) {
            String line = raw.trim();
            if (line.length() < 6 || line.length() > 60) {
                continue;
            }
            String lower = line.toLowerCase(Locale.ROOT);
            for (String marker : CONFLICT_MARKERS) {
                if (lower.contains(marker)) {
                    return line;
                }
            }
        }
        return null;
    }

    /**
     * Deduplicates by title (case and whitespace insensitive), keeping the highest base score.
     */
    static List<NarrativeCandidate> dedupe(List<NarrativeCandidate> candidates) {
        Map<String, NarrativeCandidate> byTitle = new LinkedHashMap<>();
        for (NarrativeCandidate candidate : candidates) {
            if (candidate == null) {
                continue;
            }
            String key = candidate.title().replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
            NarrativeCandidate existing = byTitle.get(key);
            if (existing == null || candidate.baseScore() > existing.baseScore()) {
                byTitle.put(key, candidate);
            }
        }
        List<NarrativeCandidate> out = new ArrayList<>(byTitle.values());
        out.sort(Comparator.comparingInt(NarrativeCandidate::baseScore).reversed());
        return out;
    }

    /** True when the event was published by this director. */
    private static boolean isOwnBeat(WorldEventView view) {
        return view.sourceKey() != null && view.sourceKey().startsWith("narrative:");
    }

    /** First non-blank of two candidates, trimmed; null when both are blank. */
    static String firstNonBlank(String first, String second) {
        if (first != null && !first.isBlank()) {
            return first.trim();
        }
        if (second != null && !second.isBlank()) {
            return second.trim();
        }
        return null;
    }

    /** Truncates to a maximum length without splitting a surrogate pair. */
    static String abbreviate(String text, int max) {
        if (text == null) {
            return null;
        }
        String trimmed = text.trim();
        if (trimmed.length() <= max) {
            return trimmed;
        }
        return trimmed.substring(0, Math.max(0, trimmed.offsetByCodePoints(0, max)));
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}
