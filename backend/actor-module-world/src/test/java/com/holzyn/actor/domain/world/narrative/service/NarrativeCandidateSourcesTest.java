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

import com.holzyn.actor.domain.world.narrative.entity.NarrativeThread;
import com.holzyn.actor.domain.world.narrative.model.NarrativeCandidate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Candidate reading rules: a conflict is only a conflict when the setting names one, and duplicate
 * titles must not compete with themselves.
 */
class NarrativeCandidateSourcesTest {

    @Test
    @DisplayName("世界设定里点名冲突的句子被识别；纯风景描述不算")
    void findsConflictLine() {
        String text = "上游青石坝与下游三村为分水旧约争执多年。\n村口有一棵老槐树，树下是集市。";
        assertEquals("上游青石坝与下游三村为分水旧约争执多年", NarrativeCandidateSources.firstConflictLine(text));
        assertNull(NarrativeCandidateSources.firstConflictLine("村口有一棵老槐树，树下是集市。"));
        assertNull(NarrativeCandidateSources.firstConflictLine(null));
    }

    @Test
    @DisplayName("同日同名候选去重，保留基础分更高的一条")
    void dedupesByTitleKeepingHigherBase() {
        NarrativeCandidate low = NarrativeCandidate.fresh("分水之争", "旧约", null,
                NarrativeThread.ORIGIN_WORLD_EVENT, 25, List.of(), null, null);
        NarrativeCandidate high = NarrativeCandidate.fresh("分水 之争", "旧约", null,
                NarrativeThread.ORIGIN_SEED, 35, List.of(), null, null);

        List<NarrativeCandidate> deduped = NarrativeCandidateSources.dedupe(List.of(low, high));

        assertEquals(1, deduped.size());
        assertEquals(35, deduped.get(0).baseScore());
        assertEquals(NarrativeThread.ORIGIN_SEED, deduped.get(0).origin());
    }

    @Test
    @DisplayName("候选按基础分降序，空列表不抛异常")
    void sortsAndToleratesEmpty() {
        List<NarrativeCandidate> deduped = NarrativeCandidateSources.dedupe(List.of(
                NarrativeCandidate.fresh("甲", "前情", null, NarrativeThread.ORIGIN_GOAL, 15, List.of(), null, null),
                NarrativeCandidate.fresh("乙", "前情", null, NarrativeThread.ORIGIN_PROMISE, 30, List.of(), null, null)));
        assertEquals(List.of("乙", "甲"), deduped.stream().map(NarrativeCandidate::title).toList());
        assertTrue(NarrativeCandidateSources.dedupe(List.of()).isEmpty());
    }

    @Test
    @DisplayName("截断按码点处理，不切坏代理对")
    void abbreviatesOnCodePoints() {
        assertEquals("分水之争", NarrativeCandidateSources.abbreviate("分水之争", 4));
        assertEquals("分水", NarrativeCandidateSources.abbreviate("分水之争", 2));
        assertEquals("", NarrativeCandidateSources.abbreviate("", 4));
        assertNull(NarrativeCandidateSources.abbreviate(null, 4));
    }
}
