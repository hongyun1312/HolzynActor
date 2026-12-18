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

package com.holzyn.actor.ai.budget;

import com.holzyn.actor.shared.kernel.SimClock;
import lombok.Getter;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Token budget of a world per game day, with a degradation ladder instead of a hard stop.
 *
 * <p><b>Why a budget at all</b>: the measured run spent 13.8M input tokens per game day for 174
 * actions, roughly 38 US dollars per real day at rate=24. Nothing capped that number: every
 * service decided on its own whether to call the model, and the only world-level knob
 * ({@code holzyn.actor.ai.intensity}) is a four-position switch that a human has to move.</p>
 *
 * <p><b>Why a ladder instead of a stop</b>: switching the world off when the budget is gone
 * produces "the world stops walking at 3pm", which is worse than spending a little more. The
 * ladder therefore sheds by the priority a scene already carries in {@code routing.category-map},
 * cheapest value first:</p>
 * <ul>
 *   <li>at {@link #SOFT_RATIO} of the budget: {@code memory} and {@code crowd} stop calling the
 *       model; consolidation waits for tomorrow, residents fall back to their local rules;</li>
 *   <li>at {@link #HARD_RATIO}: {@code world} joins them; environment prose and macro narrative
 *       fall back to templates;</li>
 *   <li>never: {@code dialog} (the product), {@code decision} (it is what makes a character a
 *       character), {@code tool} (one-off generation, not the steady-state burn), and the two
 *       scenes that carry a daily guarantee ({@link #NEVER_SHED_SCENES}).</li>
 * </ul>
 *
 * <p><b>Why the cap can still be exceeded</b>: dialog is unbounded on purpose. A world may spend
 * more than the cap by talking to the player, and that is the intended trade; the cap bounds the
 * mechanical layer that nobody would miss.</p>
 *
 * <p><b>Fail-open</b>: no clock, no project, a non-positive cap, or the switch turned off all mean
 * "allow everything". A cost guard must never be the reason a world cannot run.</p>
 */
@Slf4j
@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "holzyn.actor.ai.budget")
public class AiBudgetGuard {

    /** Share of the daily budget after which consolidation is shed. */
    public static final double SOFT_RATIO = 0.8D;

    /** Share of the daily budget after which perception is shed as well. */
    public static final double HARD_RATIO = 1.0D;

    /** Categories shed at the soft level: their output can wait for another day. */
    private static final Set<String> SOFT_SHED = Set.of("memory", "crowd");

    /** Categories shed at the hard level: templates and mechanisms already cover them. */
    private static final Set<String> HARD_SHED = Set.of("memory", "crowd", "world");

    /**
     * Scenes that carry a daily guarantee and are never shed: the world frame is what the opening
     * screen of the next day is built from, and the chronicle is the day's only durable record.
     */
    public static final Set<String> NEVER_SHED_SCENES =
            Set.of("world_frame_daily", "chronicle_distill");

    /** Master switch; false counts nothing and sheds nothing. */
    private boolean enabled = true;

    /**
     * Input tokens allowed per game day.
     *
     * <p>Below the measured baseline on purpose: a budget is a ceiling, not a target, so it only
     * bites on heavy days. A world that spends less than this is never degraded.</p>
     */
    private long inputTokensPerGameDay = 10_000_000L;

    /** World clock (the game day is the accounting period); null means the guard stays inactive. */
    private SimClock simClock;

    /**
     * Inject the world clock.
     *
     * <p>Setter injection because ArchUnit R03 forbids {@code @Autowired} fields and the freeze
     * store only shrinks. The field stays null in unit tests, which is the documented "inactive"
     * state rather than a special case.</p>
     *
     * @param simClock world clock (nullable)
     */
    @Autowired(required = false)
    public void setSimClock(SimClock simClock) {
        this.simClock = simClock;
    }

    /** Per-project counter of the current game day. */
    private final Map<Long, DayCounter> counters = new ConcurrentHashMap<>();

    /** One project's current-day token count and the level it was last logged at. */
    private static final class DayCounter {
        /** Game day the counter belongs to; {@link Long#MIN_VALUE} until the first read. */
        volatile long day = Long.MIN_VALUE;
        /** Input tokens spent in that day. */
        final AtomicLong tokens = new AtomicLong();
        /** Calls shed in that day, for observation only. */
        final AtomicLong shedCalls = new AtomicLong();
        /** Last logged level ("", "soft", "hard"), so a crossing is logged once, not per call. */
        volatile String level = "";
    }

    /**
     * Whether a call of this scene may be made now.
     *
     * @param projectId project id (null = no world budget, allowed)
     * @param category routing category of the scene ({@code dialog} / {@code decision} /
     *                 {@code world} / {@code memory} / {@code crowd} / {@code tool}; null = unknown)
     * @param scene scene code, checked against {@link #NEVER_SHED_SCENES}
     * @return true when the call may proceed
     */
    public boolean allows(Long projectId, String category, String scene) {
        if (category == null) {
            return true;
        }
        if (scene != null && NEVER_SHED_SCENES.contains(scene)) {
            return true;
        }
        String level = levelOf(projectId);
        if (level.isEmpty()) {
            return true;
        }
        Set<String> shed = "hard".equals(level) ? HARD_SHED : SOFT_SHED;
        if (shed.contains(category)) {
            DayCounter counter = counters.get(projectId);
            if (counter != null) {
                counter.shedCalls.incrementAndGet();
            }
            return false;
        }
        return true;
    }

    /**
     * Add the input tokens actually spent by one call and log a level crossing.
     *
     * @param projectId project id (null = ignored)
     * @param scene scene code (for the log line)
     * @param category routing category (for the log line)
     * @param promptTokens input tokens reported by the provider ({@code <= 0} = ignored)
     */
    public void record(Long projectId, String scene, String category, int promptTokens) {
        if (projectId == null || promptTokens <= 0 || !active()) {
            return;
        }
        DayCounter counter = counterOf(projectId);
        long used = counter.tokens.addAndGet(promptTokens);
        String level = levelOf(counter);
        if (level.equals(counter.level)) {
            return;
        }
        counter.level = level;
        if (level.isEmpty()) {
            log.info("[AI预算] 项目 {} 游戏日 {} 回落到预算内：used={} / budget={}",
                    projectId, counter.day, used, inputTokensPerGameDay);
            return;
        }
        log.warn("[AI预算] 项目 {} 游戏日 {} 进入{}档（首次越线调用 scene={} category={}）："
                        + "used={} / budget={}，降级类别={}；对话与决策不受影响",
                projectId, counter.day, "soft".equals(level) ? "降级" : "收紧", scene, category,
                used, inputTokensPerGameDay, "hard".equals(level) ? HARD_SHED : SOFT_SHED);
    }

    /**
     * Current level of a project, recomputed from the counter.
     *
     * @param projectId project id
     * @return "", "soft" or "hard"; empty when the guard is inactive
     */
    public String levelOf(Long projectId) {
        if (projectId == null || !active()) {
            return "";
        }
        return levelOf(counterOf(projectId));
    }

    /**
     * Read-only snapshot for the debug page.
     *
     * @param projectId project id (null = only the configuration)
     * @return flat map: enabled, inputTokensPerGameDay, gameDay, usedTokens, usedRatio, level, shedCalls
     */
    public Map<String, Object> snapshot(Long projectId) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("enabled", enabled);
        out.put("inputTokensPerGameDay", inputTokensPerGameDay);
        DayCounter counter = projectId == null ? null : counters.get(projectId);
        long used = counter == null ? 0L : counter.tokens.get();
        out.put("gameDay", counter == null || counter.day == Long.MIN_VALUE ? null : counter.day);
        out.put("usedTokens", used);
        out.put("usedRatio", inputTokensPerGameDay <= 0 ? 0D
                : Math.round(used * 10_000D / inputTokensPerGameDay) / 10_000D);
        out.put("level", counter == null ? "" : levelOf(counter));
        out.put("shedCalls", counter == null ? 0L : counter.shedCalls.get());
        return out;
    }

    // ==================== internal ====================

    /** The guard counts only when it is switched on, has a positive cap, and can read the clock. */
    private boolean active() {
        return enabled && inputTokensPerGameDay > 0;
    }

    /** Level of one counter, scaled by the configured cap. */
    private String levelOf(DayCounter counter) {
        if (counter == null || counter.day == Long.MIN_VALUE) {
            return "";
        }
        long used = counter.tokens.get();
        if (used >= inputTokensPerGameDay) {
            return "hard";
        }
        if (used >= (long) (inputTokensPerGameDay * SOFT_RATIO)) {
            return "soft";
        }
        return "";
    }

    /**
     * Counter of the current game day, reset when the day rolls over.
     *
     * <p>The day comes from {@link SimClock}, the single source of world time: a paused world keeps
     * its counter, and a fast-forwarded one does not get a fresh budget per real hour.</p>
     */
    private DayCounter counterOf(Long projectId) {
        long day = dayOf(projectId);
        DayCounter counter = counters.computeIfAbsent(projectId, key -> new DayCounter());
        if (counter.day != day) {
            counter.day = day;
            counter.tokens.set(0);
            counter.shedCalls.set(0);
            counter.level = "";
        }
        return counter;
    }

    /** Current game day, or {@link Long#MIN_VALUE} when the clock cannot be read (guard inactive). */
    private long dayOf(Long projectId) {
        SimClock clock = simClock;
        if (clock == null || projectId == null) {
            return Long.MIN_VALUE;
        }
        try {
            return Math.floorDiv(clock.gameSecond(projectId), 86_400L);
        } catch (RuntimeException e) {
            return Long.MIN_VALUE;
        }
    }
}
