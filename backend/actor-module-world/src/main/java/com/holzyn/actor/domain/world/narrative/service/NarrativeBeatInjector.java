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

import com.holzyn.actor.domain.world.narrative.entity.NarrativeBeat;
import com.holzyn.actor.domain.world.narrative.entity.NarrativeThread;
import com.holzyn.actor.domain.world.narrative.repository.NarrativeBeatRepository;
import com.holzyn.actor.shared.dto.character.CharacterGoalView;
import com.holzyn.actor.shared.dto.world.WorldEventCommand;
import com.holzyn.actor.shared.dto.world.WorldEventView;
import com.holzyn.actor.shared.dto.world.WorldLocationView;
import com.holzyn.actor.shared.port.character.CharacterGoalPort;
import com.holzyn.actor.shared.port.world.LocationQueryPort;
import com.holzyn.actor.shared.port.agent.StimulusPort;
import com.holzyn.actor.shared.port.world.WorldEventPublishPort;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Turns a planned beat into things the world can actually feel.
 *
 * <p>The injection is deliberately mechanical and free of model calls: one world event, one
 * stimulus per target, and one goal for the protagonist. Whatever the cast does with that is
 * their own decision - the director never writes dialogue or orders an action, it only changes
 * the situation they wake up in.</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class NarrativeBeatInjector {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final WorldEventPublishPort worldEventPublishPort;
    private final StimulusPort stimulusPort;
    private final CharacterGoalPort characterGoalPort;
    private final NarrativeThreadService threadService;
    private final NarrativeBeatRepository beatRepository;
    private final LocationQueryPort locationQueryPort;

    /**
     * What one injection produced.
     *
     * @param eventId published event id, null when the event bus is switched off
     * @param published true when the event was persisted
     */
    public record Injection(Long eventId, boolean published) {
    }

    /**
     * Publishes the beat as a world event, then nudges the cast and the protagonist's goal.
     *
     * @param userId owner user id (may be null)
     * @param projectId project id
     * @param thread the line being pushed
     * @param beat the planned beat (already persisted)
     * @param day game day of the beat
     * @param hour game hour of the beat
     * @return injection result
     */
    public Injection inject(Long userId, long projectId, NarrativeThread thread, NarrativeBeat beat,
                            long day, long hour) {
        WorldEventView published = publish(userId, projectId, thread, beat, hour);
        Long eventId = published == null ? null : published.id();

        // The situation is addressed to the cast as "what happened", never as an instruction.
        String situation = situationOf(beat);
        long gameSecond = hour * 3600L;
        List<String> refs = refsOf(beat.getTargetRefs());
        for (String ref : refs) {
            try {
                stimulusPort.onWorldEvent(projectId, ref, situation, gameSecond);
            } catch (Exception e) {
                log.warn("[叙事] 节拍刺激投递失败（隔离）: project={} ref={} : {}", projectId, ref, e.getMessage());
            }
        }
        linkGoal(projectId, thread, refs, day);
        log.info("[叙事] 节拍注入: project={} day={} 线={} 类型={} 事件={} 目标角色={}",
                projectId, day, thread.getTitle(), beat.getBeatType(), eventId, refs);
        return new Injection(eventId, published != null);
    }

    /**
     * Publishes the beat as a world event and returns the stored view, or null when the bus is off.
     *
     * <p>Split out of {@link #inject} because publishing is idempotent on (project, source key):
     * a retry after a lost write-back recovers the id of the event that already exists, without
     * sending the cast a second stimulus.</p>
     *
     * @param userId owner user id (may be null)
     * @param projectId project id
     * @param thread the line being pushed
     * @param beat the planned beat (already persisted)
     * @param hour game hour of the beat
     * @return the published or already existing event, null when nothing could be published
     */
    public WorldEventView publish(Long userId, long projectId, NarrativeThread thread, NarrativeBeat beat,
                                  long hour) {
        String title = abbreviate(beat.getIntent(), 40);
        List<String> refs = refsOf(beat.getTargetRefs());
        Long locationId = null;
        String locationName = beat.getSceneName();
        if (locationName != null && !locationName.isBlank()) {
            WorldLocationView location = findLocation(projectId, locationName);
            if (location != null) {
                locationId = location.getId();
                locationName = location.getName();
            }
        }
        Long causeEventId = previousEventId(projectId, thread.getId(), beat.getId());
        try {
            return worldEventPublishPort.publish(userId, projectId, new WorldEventCommand(
                    "narrative", "director", "global", title, situationOf(beat), 4, hour,
                    "narrative:" + projectId + ":" + beat.getGameDay() + ":" + thread.getId(),
                    null, refs.isEmpty() ? null : refs, null, null,
                    locationId, locationName, payload(thread, beat), causeEventId, null));
        } catch (Exception e) {
            log.warn("[叙事] 节拍事件发布失败（继续投递处境）: project={} 线={} : {}",
                    projectId, thread.getTitle(), e.getMessage());
            return null;
        }
    }

    /**
     * Marks the line's goal as done once the payoff landed.
     *
     * @param projectId project id
     * @param thread the closed line
     * @param beat the payoff beat
     * @param day day of the payoff
     */
    public void closeGoal(long projectId, NarrativeThread thread, NarrativeBeat beat, long day) {
        String ref = firstRef(beat);
        if (ref == null) {
            return;
        }
        String goalTitle = goalTitle(thread);
        for (CharacterGoalView goal : safeGoals(projectId, ref)) {
            if (goal.goalId() != null && goalTitle.equals(goal.title())) {
                try {
                    characterGoalPort.updateGoal(goal.goalId(), "done", null, null);
                    characterGoalPort.markGoalProgress(goal.goalId(), day);
                    log.info("[叙事] 主线目标收束: project={} 目标={} 线={}", projectId, goalTitle, thread.getTitle());
                } catch (Exception e) {
                    log.warn("[叙事] 目标收束失败（隔离）: project={} goal={} : {}",
                            projectId, goal.goalId(), e.getMessage());
                }
                return;
            }
        }
    }

    /**
     * Marks the line's goal as blocked when the deadline passed without a payoff.
     *
     * @param projectId project id
     * @param thread the overdue line
     * @param day current day
     */
    public void blockGoal(long projectId, NarrativeThread thread, long day) {
        for (NarrativeBeat beat : threadService.beatsOf(projectId, thread.getId())) {
            String ref = firstRef(beat);
            if (ref == null) {
                continue;
            }
            String goalTitle = goalTitle(thread);
            for (CharacterGoalView goal : safeGoals(projectId, ref)) {
                if (goal.goalId() != null && goalTitle.equals(goal.title())
                        && !"blocked".equalsIgnoreCase(goal.status())) {
                    try {
                        characterGoalPort.markGoalBlocked(goal.goalId(), "约定期限已过，事情仍无结果");
                    } catch (Exception e) {
                        log.warn("[叙事] 目标阻滞标记失败（隔离）: project={} : {}", projectId, e.getMessage());
                    }
                    return;
                }
            }
        }
    }

    /**
     * Creates the protagonist's goal once, then keeps reporting progress on it.
     */
    private void linkGoal(long projectId, NarrativeThread thread, List<String> refs, long day) {
        if (refs.isEmpty()) {
            return;
        }
        String ref = refs.get(0);
        String goalTitle = goalTitle(thread);
        CharacterGoalView existing = safeGoals(projectId, ref).stream()
                .filter(g -> g.goalId() != null && goalTitle.equals(g.title()))
                .findFirst().orElse(null);
        try {
            if (existing != null) {
                characterGoalPort.markGoalProgress(existing.goalId(), day);
                return;
            }
            characterGoalPort.createGoal(projectId, ref, goalTitle, thread.getPremise(), 4, "active");
        } catch (Exception e) {
            log.warn("[叙事] 主线目标联动失败（隔离）: project={} ref={} : {}", projectId, ref, e.getMessage());
        }
    }

    private List<CharacterGoalView> safeGoals(long projectId, String ref) {
        try {
            List<CharacterGoalView> goals = characterGoalPort.goalsOfAgent(projectId, ref);
            return goals == null ? List.of() : goals;
        } catch (Exception e) {
            return List.of();
        }
    }

    /** Goal title convention; the collector relies on it to find the row again. */
    static String goalTitle(NarrativeThread thread) {
        return "了结「" + abbreviate(thread.getTitle(), 40) + "」";
    }

    /** World event payload read by the evidence collector. */
    private String payload(NarrativeThread thread, NarrativeBeat beat) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("threadId", thread.getId());
        payload.put("beatId", beat.getId());
        payload.put("beatType", beat.getBeatType());
        payload.put("payoffKeywords", beat.getPayoffCondition());
        try {
            return MAPPER.writeValueAsString(payload);
        } catch (Exception e) {
            return null;
        }
    }

    /** Causal parent: the newest earlier beat of the same line that has an event. */
    private Long previousEventId(long projectId, Long threadId, Long currentBeatId) {
        try {
            return beatRepository.findByProjectIdAndThreadIdOrderByGameDayAscIdAsc(projectId, threadId).stream()
                    .filter(b -> b.getEventId() != null && !b.getId().equals(currentBeatId))
                    .reduce((first, second) -> second)
                    .map(NarrativeBeat::getEventId)
                    .orElse(null);
        } catch (Exception e) {
            return null;
        }
    }

    private WorldLocationView findLocation(long projectId, String name) {
        try {
            List<WorldLocationView> locations = locationQueryPort.locationsOf(projectId);
            if (locations == null) {
                return null;
            }
            for (WorldLocationView location : locations) {
                if (location.getName() != null && location.getName().contains(name)) {
                    return location;
                }
            }
        } catch (Exception e) {
            log.debug("[叙事] 地点解析失败（事件不带地点）: project={} scene={}", projectId, name);
        }
        return null;
    }

    private static List<String> refsOf(String csv) {
        if (csv == null || csv.isBlank()) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (String part : csv.split(",")) {
            String ref = part.trim();
            if (!ref.isEmpty()) {
                out.add(ref);
            }
        }
        return out;
    }

    private static String firstRef(NarrativeBeat beat) {
        List<String> refs = refsOf(beat.getTargetRefs());
        return refs.isEmpty() ? null : refs.get(0);
    }

    private static String situationOf(NarrativeBeat beat) {
        StringBuilder sb = new StringBuilder();
        appendClause(sb, beat.getIntent());
        appendClause(sb, beat.getObstacle());
        appendClause(sb, beat.getTurnHint());
        appendClause(sb, beat.getStakes());
        return sb.toString();
    }

    /**
     * Appends one beat clause, keeping a single full stop between clauses.
     *
     * <p>The model writes each field as its own sentence, so joining them with "。" produced
     * "…乱了序。。传言已传到镇上…" in the timeline. A clause that already ends a sentence keeps its
     * own punctuation; otherwise one is added.</p>
     */
    private static void appendClause(StringBuilder sb, String clause) {
        String text = clause == null ? "" : clause.trim();
        if (text.isEmpty()) {
            return;
        }
        if (sb.length() > 0 && !endsSentence(sb)) {
            sb.append('。');
        }
        sb.append(text);
    }

    private static boolean endsSentence(StringBuilder sb) {
        if (sb.length() == 0) {
            return true;
        }
        char last = sb.charAt(sb.length() - 1);
        return last == '。' || last == '！' || last == '？' || last == '…' || last == '；';
    }

    private static String abbreviate(String text, int max) {
        if (text == null) {
            return null;
        }
        String trimmed = text.trim();
        if (trimmed.length() <= max) {
            return trimmed;
        }
        return trimmed.substring(0, trimmed.offsetByCodePoints(0, max));
    }
}
