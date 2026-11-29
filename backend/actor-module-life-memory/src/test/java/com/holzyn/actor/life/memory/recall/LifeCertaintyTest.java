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
 * 确信度：衰减曲线与措辞分档。
 */
class LifeCertaintyTest {

    @Test
    @DisplayName("时间越久越不确定；重要且情绪强的事衰减更慢")
    void decaySlowsForImportantAndEmotionalMemories() {
        int ordinary = LifeCertainty.decay(85, 10, 2, 0);
        int important = LifeCertainty.decay(85, 10, 5, 0);
        int emotional = LifeCertainty.decay(85, 10, 2, 2);
        assertTrue(important > ordinary, "重要的事应比日常琐事更清楚");
        assertTrue(emotional > ordinary, "情绪强的事应比平淡的事更清楚");
    }

    @Test
    @DisplayName("刚发生的事不会被衰减到不确定；上限 98、下限 5")
    void decayStaysWithinBounds() {
        assertEquals(85, LifeCertainty.decay(85, 0, 3, 0));
        assertTrue(LifeCertainty.decay(98, 0, 5, 2) <= 98);
        assertTrue(LifeCertainty.decay(10, 100, 1, 0) >= 5);
    }

    @Test
    @DisplayName("措辞：清楚/记得/印象里/好像记得，且不出现命令式")
    void wordingIsFirstPersonAndHedged() {
        assertEquals("我记得很清楚", LifeCertainty.wording(90));
        assertEquals("我记得", LifeCertainty.wording(70));
        assertEquals("我印象里", LifeCertainty.wording(40));
        assertEquals("我好像记得", LifeCertainty.wording(10));
        assertFalse(LifeCertainty.wording(10).contains("不得"));
    }

    @Test
    @DisplayName("档位与 hedge 判定与措辞同源")
    void tiersMatchWording() {
        assertEquals(0, LifeCertainty.tier(90));
        assertEquals(1, LifeCertainty.tier(70));
        assertEquals(2, LifeCertainty.tier(20));
        assertTrue(LifeCertainty.needsHedge(20));
        assertFalse(LifeCertainty.needsHedge(70));
    }
}
