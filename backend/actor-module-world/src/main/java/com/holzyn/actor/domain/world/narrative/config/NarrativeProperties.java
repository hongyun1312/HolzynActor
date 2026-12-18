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

package com.holzyn.actor.domain.world.narrative.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Director layer switches and knobs.
 *
 * <p>Defaults keep the layer cheap: one main line per day, two model calls at most, and a
 * template fallback for both. Setting {@code enabled=false} restores the previous behaviour
 * completely - nothing else in the engine reads these flags.</p>
 */
@Data
@Component
@ConfigurationProperties(prefix = "holzyn.actor.narrative")
public class NarrativeProperties {

    /** Master switch; false means the day-boundary hook does nothing at all. */
    private boolean enabled = true;

    /** Ask the model for the day's beat (false = rule-based beat, zero calls). */
    private boolean beatAiEnabled = true;

    /** Ask the model for the day's story (false = template story, zero calls). */
    private boolean renderAiEnabled = true;

    /**
     * How far the director may go: {@code stimulus-only} only injects a situation,
     * {@code stimulus-and-goal} also creates or advances the goal of the protagonist.
     */
    private String interventionLevel = "stimulus-and-goal";

    /** Cast members put into the situation (the first N targets of the plan). */
    private int beatTargetCount = 3;

    /** Days without evidence before a line becomes stalled. */
    private int stallDays = 2;

    /** Days after stalling before a line is archived. */
    private int archiveDays = 7;

    /** Lines shown as hooks on the home page. */
    private int hookLimit = 3;

    /** Evidence events handed to the story prompt. */
    private int evidenceLimit = 5;

    /** Score added to today's live main line when choosing the next day's line. */
    private int mainContinuityBonus = 10;

    /** Candidates considered by the beat prompt. */
    private int candidateLimit = 6;

    /** Recent world events considered by selection. */
    private int recentEventDays = 3;

    /** Expose the manual advance endpoint (development and tests only). */
    private boolean devAdvanceEnabled = false;
}
