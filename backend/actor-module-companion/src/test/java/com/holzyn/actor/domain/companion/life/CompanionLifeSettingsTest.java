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

package com.holzyn.actor.domain.companion.life;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 个人层参数与落库门槛。
 *
 * <p>这两组断言都很短，但它们守的是"配置错了会在装配期就炸"这件事：节拍间隔、离线上限、
 * 心情半衰期任意一项写错，症状都要过几天才显现。</p>
 */
class CompanionLifeSettingsTest {

    @Test
    @DisplayName("默认值可用：60s 节拍 / 3 条离线 / 65 基线 / 8h 半衰期")
    void defaultsAreUsable() {
        CompanionLifeSettings settings = new CompanionLifeSettings(60_000, 3, 72, 65, 8.0, 2, true);
        assertEquals(60_000, settings.tickIntervalMs());
        assertEquals(3, settings.maxOfflineEvents());
        assertEquals(65, settings.moodBase());
        assertTrue(settings.diaryEnabled());
    }

    @Test
    @DisplayName("节拍间隔越界拒绝（太短是空转，太长会错过「刚睡着」）")
    void tickIntervalBounds() {
        assertThrows(IllegalArgumentException.class,
                () -> new CompanionLifeSettings(1_000, 3, 72, 65, 8.0, 2, true));
        assertThrows(IllegalArgumentException.class,
                () -> new CompanionLifeSettings(600_000, 3, 72, 65, 8.0, 2, true));
    }

    @Test
    @DisplayName("离线条数至少 3：否则「几点睡、几点醒」都放不下")
    void offlineEventsLowerBound() {
        assertThrows(IllegalArgumentException.class,
                () -> new CompanionLifeSettings(60_000, 2, 72, 65, 8.0, 2, true));
        assertThrows(IllegalArgumentException.class,
                () -> new CompanionLifeSettings(60_000, 11, 72, 65, 8.0, 2, true));
    }

    @Test
    @DisplayName("心情参数越界拒绝（基线 20–95、半衰期 0.5–72h）")
    void moodBounds() {
        assertThrows(IllegalArgumentException.class,
                () -> new CompanionLifeSettings(60_000, 3, 72, 10, 8.0, 2, true));
        assertThrows(IllegalArgumentException.class,
                () -> new CompanionLifeSettings(60_000, 3, 72, 65, 100.0, 2, true));
    }

    @Test
    @DisplayName("自己的时间每日上限允许 0（关掉）")
    void selfTimeCanBeDisabled() {
        assertEquals(0, new CompanionLifeSettings(60_000, 3, 72, 65, 8.0, 0, true).selfTimeDailyMax());
    }

    @Test
    @DisplayName("心情落库门槛：|delta|≥6 或某项瞬态 |变化|≥20")
    void moodLogThreshold() {
        assertTrue(CompanionMoodLogService.worthRecording(6, Map.of()));
        assertTrue(CompanionMoodLogService.worthRecording(-7, Map.of()));
        assertTrue(CompanionMoodLogService.worthRecording(0, Map.of("happy", 20)));
        assertTrue(CompanionMoodLogService.worthRecording(0, Map.of("angry", -20)));
        assertTrue(!CompanionMoodLogService.worthRecording(5, Map.of("happy", 19)));
        assertTrue(!CompanionMoodLogService.worthRecording(0, Map.of()));
    }
}
