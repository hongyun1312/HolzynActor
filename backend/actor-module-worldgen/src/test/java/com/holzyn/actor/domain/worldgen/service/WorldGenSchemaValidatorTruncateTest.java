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

package com.holzyn.actor.domain.worldgen.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * One-line field truncation.
 *
 * <p>The era column is capped at 50 characters. Chinese text broke after a sentence mark and read
 * fine; Latin text had no such marks, so the hard cut landed mid-word and the era ended with
 * {@code ...travel by foot and ba}.</p>
 */
class WorldGenSchemaValidatorTruncateTest {

    @Test
    @DisplayName("Latin text cuts at a word boundary instead of mid-word")
    void latinTextCutsAtWordBoundary() {
        String text = "A pre-industrial era of salt works and river trade, where most people travel by"
                + " foot and barter";

        String cut = WorldGenSchemaValidator.truncateAtSentence(text, WorldGenSchemaValidator.ERA_MAX_CHARS);

        assertEquals(WorldGenSchemaValidator.ERA_MAX_CHARS, 50);
        assertTrue(cut.length() <= WorldGenSchemaValidator.ERA_MAX_CHARS, cut);
        assertFalse(cut.endsWith(" "), "no trailing space: [" + cut + "]");
        // The last character must be the end of a word, not the middle of one.
        char next = text.charAt(cut.length());
        assertEquals(' ', next, "the cut must fall on a word boundary, got [" + cut + "]");
    }

    @Test
    @DisplayName("Chinese text still cuts before a sentence mark")
    void chineseTextKeepsSentenceCut() {
        String text = "蒸汽前夜：齿轮与煤烟主导的时代，手工行会仍在，街道上跑着马车，报纸刚刚出现，"
                + "运河上漂着煤船，工人开始聚集";

        String cut = WorldGenSchemaValidator.truncateAtSentence(text, WorldGenSchemaValidator.ERA_MAX_CHARS);

        assertTrue(text.startsWith(cut), cut);
        assertTrue("，；。、".indexOf(text.charAt(cut.length())) >= 0,
                "the cut must stop before a sentence mark, got [" + cut + "]");
    }

    @Test
    @DisplayName("Text within the cap is returned unchanged")
    void shortTextUnchanged() {
        assertEquals("short era", WorldGenSchemaValidator.truncateAtSentence("short era", 50));
        assertEquals("", WorldGenSchemaValidator.truncateAtSentence("", 50));
        assertNull(WorldGenSchemaValidator.truncateAtSentence(null, 50));
    }

    @Test
    @DisplayName("A single long word with no space still falls back to the hard cut")
    void singleLongWordFallsBack() {
        String word = "x".repeat(80);
        assertEquals(50, WorldGenSchemaValidator.truncateAtSentence(word, 50).length());
    }
}
