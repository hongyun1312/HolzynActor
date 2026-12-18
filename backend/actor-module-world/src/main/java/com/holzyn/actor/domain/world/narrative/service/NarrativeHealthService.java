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

import com.holzyn.actor.domain.world.entity.ActorEvent;
import com.holzyn.actor.domain.world.narrative.config.NarrativeProperties;
import com.holzyn.actor.domain.world.narrative.entity.NarrativeBeat;
import com.holzyn.actor.domain.world.narrative.entity.NarrativeHealthRow;
import com.holzyn.actor.domain.world.narrative.entity.NarrativeThread;
import com.holzyn.actor.domain.world.narrative.repository.NarrativeBeatRepository;
import com.holzyn.actor.domain.world.narrative.repository.NarrativeHealthRepository;
import com.holzyn.actor.domain.world.narrative.repository.NarrativeThreadRepository;
import com.holzyn.actor.domain.world.repository.ActorEventRepository;
import com.holzyn.actor.shared.dto.character.CharacterGoalView;
import com.holzyn.actor.shared.kernel.SimClock;
import com.holzyn.actor.shared.port.character.CharacterGoalPort;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Freezes one row of narrative metrics per game day.
 *
 * <p>The numbers are stored rather than recomputed because events are kept in a rolling window:
 * a metric recomputed a week later would silently describe a different world. The row is what
 * the report and the {@code /narrative/health} endpoint compare across runs.</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class NarrativeHealthService {

    private final NarrativeHealthRepository healthRepository;
    private final NarrativeThreadRepository threadRepository;
    private final NarrativeBeatRepository beatRepository;
    private final ActorEventRepository eventRepository;
    private final CharacterGoalPort characterGoalPort;
    private final SimClock simClock;
    private final NarrativeProperties properties;

    /**
     * Writes (or replaces) the metrics of one day.
     *
     * @param projectId project id
     * @param day the day being measured
     * @param storySource ai / template / none
     */
    @Transactional
    public void persist(long projectId, long day, String storySource) {
        NarrativeHealthRow row = healthRepository.findFirstByProjectIdAndGameDay(projectId, day)
                .orElseGet(NarrativeHealthRow::new);
        row.setProjectId(projectId);
        row.setGameDay(day);
        row.setBeats((int) beatRepository.countByProjectIdAndGameDay(projectId, day));
        row.setThreads(countThreads(projectId, day));
        row.setClosedThreads(countClosed(projectId, day));
        row.setGoalsClosed(countGoalsClosed(projectId, day));
        row.setHooks(countHooks(projectId, day));
        applyEventShares(row, projectId, day);
        row.setStorySource(storySource == null || storySource.isBlank()
                ? NarrativeHealthRow.STORY_NONE : storySource);
        healthRepository.save(row);
        log.info("[叙事] 指标落库: project={} day={} 线={} 节拍={} 收束={} 钩子={} relation={} 模板={} 因果={} 故事={}",
                projectId, day, row.getThreads(), row.getBeats(), row.getClosedThreads(), row.getHooks(),
                String.format("%.1f%%", row.getRelationShare() * 100),
                String.format("%.1f%%", row.getTemplateShare() * 100),
                String.format("%.1f%%", row.getCausalityRate() * 100),
                row.getStorySource());
    }

    /**
     * Metrics rows of a day range, oldest first.
     *
     * @param projectId project id
     * @param fromDay first day (null = earliest stored)
     * @param toDay last day (null = latest stored)
     * @return rows
     */
    @Transactional(readOnly = true)
    public List<NarrativeHealthRow> range(long projectId, Long fromDay, Long toDay) {
        if (fromDay == null || toDay == null) {
            List<NarrativeHealthRow> latest = healthRepository.findTop10ByProjectIdOrderByGameDayDesc(projectId);
            return latest.reversed();
        }
        return healthRepository.findByProjectIdAndGameDayBetweenOrderByGameDayAsc(projectId, fromDay, toDay);
    }

    /**
     * Latest stored row.
     *
     * @param projectId project id
     * @return row or null
     */
    @Transactional(readOnly = true)
    public NarrativeHealthRow latest(long projectId) {
        List<NarrativeHealthRow> latest = healthRepository.findTop10ByProjectIdOrderByGameDayDesc(projectId);
        return latest.isEmpty() ? null : latest.get(0);
    }

    /**
     * Story source recorded for one day, or {@code none} when no row exists.
     *
     * @param projectId project id
     * @param day game day
     * @return ai, template or none
     */
    @Transactional(readOnly = true)
    public String storySource(long projectId, Long day) {
        if (day == null) {
            return NarrativeHealthRow.STORY_NONE;
        }
        return healthRepository.findFirstByProjectIdAndGameDay(projectId, day)
                .map(NarrativeHealthRow::getStorySource)
                .filter(source -> source != null && !source.isBlank())
                .orElse(NarrativeHealthRow.STORY_NONE);
    }

    /** Distinct threads that carried a beat on the given day. */
    private int countThreads(long projectId, long day) {
        Set<Long> threads = new HashSet<>();
        for (NarrativeBeat beat : beatRepository.findByProjectIdAndGameDayOrderByIdAsc(projectId, day)) {
            if (beat.getThreadId() != null) {
                threads.add(beat.getThreadId());
            }
        }
        return threads.size();
    }

    /** Threads that reached a payoff on the given day. */
    private int countClosed(long projectId, long day) {
        List<NarrativeThread> closed = threadRepository.findByProjectIdAndStatusOrderByStartDayDescIdDesc(
                projectId, NarrativeThread.STATUS_CLOSED);
        int count = 0;
        for (NarrativeThread thread : closed) {
            if (thread.getTargetDay() != null && thread.getTargetDay() == day) {
                count++;
            }
        }
        return count;
    }

    /** Hooks are the lines that are still live at the end of the day. */
    private int countHooks(long projectId, long day) {
        List<NarrativeThread> live = threadRepository.findByProjectIdAndStatusInOrderBySalienceDesc(
                projectId, List.of(NarrativeThread.STATUS_OPEN, NarrativeThread.STATUS_ESCALATING,
                        NarrativeThread.STATUS_TURNING));
        int count = 0;
        for (NarrativeThread thread : live) {
            if (thread.getStartDay() == null || thread.getStartDay() <= day) {
                count++;
            }
        }
        return count;
    }

    /**
     * Goals finished on the given game day. The goal table stores real timestamps, so the day is
     * derived through the clock; when the clock is unreadable the metric stays at zero instead of
     * guessing.
     */
    private int countGoalsClosed(long projectId, long day) {
        List<CharacterGoalView> goals;
        try {
            goals = characterGoalPort.goalsOfProject(projectId);
        } catch (Exception e) {
            return 0;
        }
        int count = 0;
        for (CharacterGoalView goal : goals) {
            if (goal == null || goal.finishedAt() == null) {
                continue;
            }
            if (!"done".equalsIgnoreCase(goal.status()) && !"abandoned".equalsIgnoreCase(goal.status())) {
                continue;
            }
            Long finishedDay = gameDayOf(projectId, goal.finishedAt());
            if (finishedDay != null && finishedDay == day) {
                count++;
            }
        }
        return count;
    }

    /** Real timestamp to game day, null when the clock cannot answer. */
    private Long gameDayOf(long projectId, LocalDateTime realTime) {
        try {
            return Math.floorDiv(simClock.gameHourAt(projectId, realTime), 24L);
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Shares that only depend on the day's event stream: relation share, repeated-title share and
     * causality rate. Kept in one pass over the events because the table is the expensive read.
     */
    private void applyEventShares(NarrativeHealthRow row, long projectId, long day) {
        List<ActorEvent> events = eventRepository.findByProjectIdAndGameSecondRange(
                projectId, day * 86400L, (day + 1) * 86400L);
        int total = events.size();
        if (total == 0) {
            row.setRelationShare(0.0d);
            row.setTemplateShare(0.0d);
            row.setCausalityRate(0.0d);
            return;
        }
        int relation = 0;
        int causal = 0;
        Map<String, Integer> titleCounts = new HashMap<>();
        for (ActorEvent event : events) {
            if ("relation".equals(event.getKind())) {
                relation++;
            }
            if (event.getCauseEventId() != null) {
                causal++;
            }
            String title = normalizeTitle(event.getTitle());
            if (title != null) {
                titleCounts.merge(title, 1, Integer::sum);
            }
        }
        int repeated = 0;
        for (Map.Entry<String, Integer> entry : titleCounts.entrySet()) {
            if (entry.getValue() >= 3 || entry.getKey().contains("往来渐密")) {
                repeated += entry.getValue();
            }
        }
        row.setRelationShare(ratio(relation, total));
        row.setTemplateShare(ratio(repeated, total));
        row.setCausalityRate(ratio(causal, total));
    }

    /** Title normalisation for the repeat metric: whitespace removed, case folded. */
    private static String normalizeTitle(String title) {
        if (title == null || title.isBlank()) {
            return null;
        }
        String value = title.replaceAll("\\s+", "").toLowerCase(java.util.Locale.ROOT);
        return value.isEmpty() ? null : value;
    }

    private static double ratio(int part, int total) {
        return total <= 0 ? 0.0d : (double) part / total;
    }
}
