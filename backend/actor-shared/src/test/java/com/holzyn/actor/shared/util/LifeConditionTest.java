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

package com.holzyn.actor.shared.util;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Contract tests for the life baseline: the distribution must hold over a large sample, and the
 * same world and name must always land on the same band.
 */
class LifeConditionTest {

    private static final long WORLD = 42L;

    @Test
    void householdDistributionIsSevenTwoOne() {
        int total = 10000;
        int stable = 0;
        int modest = 0;
        int hard = 0;
        for (int i = 0; i < total; i++) {
            switch (LifeCondition.householdOf(WORLD, "居民" + i)) {
                case STABLE -> stable++;
                case MODEST -> modest++;
                case HARD -> hard++;
            }
        }
        assertTrue(Math.abs(stable - total * 0.7) < total * 0.02, "安稳应约七成：" + stable);
        assertTrue(Math.abs(modest - total * 0.2) < total * 0.02, "清苦应约两成：" + modest);
        assertTrue(Math.abs(hard - total * 0.1) < total * 0.02, "难处应约一成：" + hard);
    }

    @Test
    void afflictedRateIsOneInFive() {
        int total = 10000;
        int afflicted = 0;
        for (int i = 0; i < total; i++) {
            if (LifeCondition.afflictedOf(WORLD, "居民" + i)) {
                afflicted++;
            }
        }
        assertTrue(Math.abs(afflicted - total * 0.2) < total * 0.01, "带病应约两成：" + afflicted);
    }

    @Test
    void bandIsStableForTheSameWorldAndName() {
        assertEquals(LifeCondition.householdOf(WORLD, "沈守拙"), LifeCondition.householdOf(WORLD, "沈守拙"));
        assertEquals(LifeCondition.afflictedOf(WORLD, "沈守拙"), LifeCondition.afflictedOf(WORLD, "沈守拙"));
    }

    @Test
    void anotherWorldGetsAnotherDraw() {
        List<LifeCondition.Household> first = new ArrayList<>();
        List<LifeCondition.Household> second = new ArrayList<>();
        for (int i = 0; i < 50; i++) {
            first.add(LifeCondition.householdOf(1L, "同名" + i));
            second.add(LifeCondition.householdOf(2L, "同名" + i));
        }
        assertFalse(first.equals(second), "不同世界的同名角色应落到不同档位");
    }

    @Test
    void promptBlockCarriesBothLinesAndTraumaRule() {
        String block = LifeCondition.promptBlock(WORLD, "沈守拙");
        assertTrue(block.startsWith("[Life condition]"));
        assertTrue(block.contains("Household:"));
        assertTrue(block.contains("Health:"));
        assertTrue(block.contains("do not give this person an illness"));
    }

    @Test
    void promptBlockIsEmptyWithoutAName() {
        assertEquals("", LifeCondition.promptBlock(WORLD, null));
        assertEquals("", LifeCondition.promptBlock(WORLD, " "));
    }

    @Test
    void batchBlockSplitsTheSample() {
        String six = LifeCondition.batchBlock(6);
        assertTrue(six.contains("about 4 live comfortably"), six);
        assertTrue(six.contains("1 make do"), six);
        assertTrue(six.contains("1 are in real hardship"), six);
        assertTrue(six.contains("at most 1 carries"), six);
        assertEquals("", LifeCondition.batchBlock(0));
    }
}
