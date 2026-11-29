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

package com.holzyn.actor.life.memory.recall;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 词表：情绪价、事件类型、睡眠判定。
 */
class LifeLexiconTest {

    @Test
    @DisplayName("情绪价：正词为正、负词为负、中性为 0")
    void affectFollowsKeywords() {
        assertTrue(LifeLexicon.affectOf("他笑着向我道谢") > 0);
        assertTrue(LifeLexicon.affectOf("他骂了我一顿") < 0);
        assertEquals(0, LifeLexicon.affectOf("桌子上有一只杯子"));
    }

    @Test
    @DisplayName("事件类型：承诺/冲突/帮助/会面可区分")
    void eventKindIsStable() {
        assertEquals("promise", LifeLexicon.eventKindOf("我答应你明天来", 3));
        assertEquals("conflict", LifeLexicon.eventKindOf("他翻脸骂人", 3));
        assertEquals("help", LifeLexicon.eventKindOf("她帮我把米扛回去", 3));
        assertEquals("meeting", LifeLexicon.eventKindOf("我们在桥头碰上了", 3));
    }

    @Test
    @DisplayName("睡眠判定：大睡命中，小憩不算")
    void sleepActionIsNarrow() {
        assertTrue(LifeLexicon.isSleepAction("回屋睡觉"));
        assertTrue(LifeLexicon.isSleepAction("就寝"));
        assertFalse(LifeLexicon.isSleepAction("在椅子上打了个盹"));
        assertFalse(LifeLexicon.isSleepAction(null));
    }

    @Test
    @DisplayName("唤醒度：感叹号会抬高，封顶 1")
    void arousalRisesWithExclamation() {
        double plain = LifeLexicon.arousalOf("他生气了", -1);
        double loud = LifeLexicon.arousalOf("他生气了！！", -1);
        assertTrue(loud > plain);
        assertTrue(LifeLexicon.arousalOf("！！！！！", -2) <= 1.0);
    }

    @Test
    @DisplayName("印象分量：重要 + 强情绪才算 formative")
    void impactWeight() {
        assertEquals("formative", LifeLexicon.impactOf(5, 2));
        assertEquals("remembered", LifeLexicon.impactOf(4, 0));
        assertEquals("passing", LifeLexicon.impactOf(1, 0));
    }
}
