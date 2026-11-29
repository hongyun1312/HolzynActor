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

import com.holzyn.actor.domain.companion.entity.CompanionMoodLog;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 心情曲线的采样口径：整条曲线不能只在"大起大落"的那天才有点。
 *
 * <p>实测 49 次判定、基调从 65 漂到 78，曲线却是空白——因为单次变化最大只有 5，而门槛写着 6。
 * 这里守的是三种补点方式：第一个点、累计漂移、距上个点够久。</p>
 */
class CompanionMoodLogServiceTest {

    private static final LocalDateTime AT = LocalDateTime.of(2026, 11, 27, 20, 0);

    @Test
    @DisplayName("第一个点无条件记录：没有起点就没有曲线")
    void firstPointAlwaysRecorded() {
        assertTrue(CompanionMoodLogService.worthPoint(null, AT, 65, 0, Map.of()));
    }

    @Test
    @DisplayName("小幅变化（Δ2）且距上个点很近：不记，避免每轮一个点")
    void smallChangeIsSkipped() {
        assertFalse(CompanionMoodLogService.worthPoint(point(66, AT.minusHours(1)), AT, 68, 2, Map.of()));
    }

    @Test
    @DisplayName("一次明显变化（Δ6）就记")
    void bigDeltaIsRecorded() {
        assertTrue(CompanionMoodLogService.worthPoint(point(70, AT.minusHours(1)), AT, 76, 6, Map.of()));
    }

    @Test
    @DisplayName("累计漂移够 6 就记：慢慢变也是变")
    void driftFromLastPointIsRecorded() {
        assertTrue(CompanionMoodLogService.worthPoint(point(65, AT.minusHours(1)), AT, 71, 0, Map.of()));
    }

    @Test
    @DisplayName("距上个点超过 4 小时就补一个点（平淡的一天也要在曲线上）")
    void stalePointIsRecorded() {
        assertTrue(CompanionMoodLogService.worthPoint(point(66, AT.minusHours(5)), AT, 66, 0, Map.of()));
    }

    @Test
    @DisplayName("瞬态情绪变化够 20 也单独记一个点")
    void dimSpikeIsRecorded() {
        assertTrue(CompanionMoodLogService.worthPoint(point(65, AT.minusMinutes(10)), AT, 65, 0,
                Map.of("happy", 20)));
    }

    private static CompanionMoodLog point(int mood, LocalDateTime at) {
        CompanionMoodLog log = new CompanionMoodLog();
        log.setMood(mood);
        log.setCreatedAt(at);
        return log;
    }
}
