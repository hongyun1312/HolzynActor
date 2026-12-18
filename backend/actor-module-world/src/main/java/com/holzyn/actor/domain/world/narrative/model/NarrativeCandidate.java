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

package com.holzyn.actor.domain.world.narrative.model;

import java.util.List;

/**
 * Something the director could turn into today's line.
 *
 * <p>Candidates are plain data on purpose: selection must stay explainable, so the score is
 * computed from {@code baseScore}, the number of participants and a stall penalty, and all
 * three are visible here. {@code threadId} being non-null means "continue that line".</p>
 *
 * @param title one-line name of the matter
 * @param premise what is going on, in one or two sentences
 * @param stakes what is lost if nothing happens
 * @param origin one of the {@code NarrativeThread.ORIGIN_*} constants
 * @param baseScore score before participants and penalties
 * @param participantRefs character refs already involved (npc:1, crowd:12)
 * @param scene preferred location name, may be null
 * @param dueDay day the matter should resolve by, may be null
 * @param threadId existing thread id for a continuation, null for a new line
 * @param daysOpen days since the thread started (0 for new candidates)
 * @param lastEvidenceDay last day evidence arrived (null when never)
 */
public record NarrativeCandidate(
        String title,
        String premise,
        String stakes,
        String origin,
        int baseScore,
        List<String> participantRefs,
        String scene,
        Long dueDay,
        Long threadId,
        long daysOpen,
        Long lastEvidenceDay
) {

    /**
     * Normalises the nullable collections so callers never have to.
     */
    public NarrativeCandidate {
        if (participantRefs == null) {
            participantRefs = List.of();
        }
        if (title == null || title.isBlank()) {
            title = "未命名的事";
        }
        if (premise == null || premise.isBlank()) {
            premise = title;
        }
    }

    /**
     * A brand new line (no thread yet).
     *
     * @return candidate
     */
    public static NarrativeCandidate fresh(String title, String premise, String stakes, String origin,
                                           int baseScore, List<String> participants, String scene, Long dueDay) {
        return new NarrativeCandidate(title, premise, stakes, origin, baseScore, participants, scene, dueDay,
                null, 0L, null);
    }
}
