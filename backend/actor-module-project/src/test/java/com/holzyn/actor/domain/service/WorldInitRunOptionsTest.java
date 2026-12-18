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

package com.holzyn.actor.domain.service;

import com.holzyn.actor.domain.project.service.WorldInitService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Scale normalisation of one initialisation run.
 *
 * Two rules are pinned here. A resident count of zero is clamped up to one, because the resident step is
 * required and its completion test is "resident rows > 0"; a world with no residents could never finish
 * initialising, and the user would see a stuck world with no reason on screen.
 *
 * A missing resident count is not zero. It means "let the world decide", and the decision is the cast size:
 * a world of N core characters opens with N residents. The relation web leaves open slots for roughly that
 * many people, so a fixed default of five under-populates every world with more than five characters.
 */
class WorldInitRunOptionsTest {

    @Test
    @DisplayName("居民人数传 0 → 钳到最小 1（不产生 0 人世界）")
    void npcCountZeroClampsToMinimum() {
        assertEquals(1, new WorldInitService.InitRunOptions(6, 0).npcCount());
        assertEquals(1, WorldInitService.InitRunOptions.clampNpcCount(0));
    }

    @Test
    @DisplayName("居民人数未提供（负数）→ 跟随核心角色人数")
    void npcCountMissingFollowsCastSize() {
        assertEquals(6, new WorldInitService.InitRunOptions(6, -1).npcCount());
        assertEquals(10, new WorldInitService.InitRunOptions(10, -1).npcCount());
        assertEquals(3, new WorldInitService.InitRunOptions(3, -9).npcCount());
    }

    @Test
    @DisplayName("核心角色也缺省时，居民人数跟随默认阵容 6")
    void npcCountMissingWithDefaultCastFallsBackToSix() {
        assertEquals(6, new WorldInitService.InitRunOptions(0, -1).npcCount());
        assertEquals(6, WorldInitService.InitRunOptions.DEFAULT.npcCount());
        assertEquals(6, WorldInitService.InitRunOptions.DEFAULT.castCount());
    }

    @Test
    @DisplayName("居民人数超上限钳到 40，区间内原值保留")
    void npcCountClampsRange() {
        assertEquals(40, new WorldInitService.InitRunOptions(6, 500).npcCount());
        assertEquals(7, new WorldInitService.InitRunOptions(6, 7).npcCount());
        assertEquals(40, WorldInitService.InitRunOptions.clampNpcCount(500));
    }

    @Test
    @DisplayName("核心角色口径不变：0/负数回落默认 6，超上限钳到 20")
    void castCountKeepsDefaultSemantics() {
        assertEquals(6, new WorldInitService.InitRunOptions(0, 5).castCount());
        assertEquals(6, new WorldInitService.InitRunOptions(-3, 5).castCount());
        assertEquals(20, new WorldInitService.InitRunOptions(999, 5).castCount());
    }

    @Test
    @DisplayName("阵容在 1–20 之间时，跟随的居民人数与阵容逐位相等")
    void npcCountFollowingCastMatchesEveryCastSize() {
        for (int cast = 1; cast <= 20; cast++) {
            assertEquals(cast, new WorldInitService.InitRunOptions(cast, -1).npcCount(),
                    "核心角色 " + cast + " 位时居民人数应同为 " + cast);
        }
    }
}
