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

package com.holzyn.actor.domain.companion.rhythm;

import com.holzyn.actor.shared.util.CompanionPhase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 节奏器的时长计算：字数反推、相位倍率、上下限与中途等待。
 *
 * <p>这些断言值都是手算出来的（10 字 ÷ 5 字/秒 = 2000ms，×1.4 = 2800ms），
 * 不是"跑一遍看看是多少"——后者会把实现里的错误一并写进期望值。</p>
 */
class PresencePacerTest {

    private static final CompanionRhythmSettings SETTINGS = new CompanionRhythmSettings(
            5.0, 900, 9000, 0.25, 600, 1600, 15000, 2.5, 8.0, 1200, 3, true, "on-seen");

    private final PresencePacer pacer = new PresencePacer(SETTINGS);

    @Test
    @DisplayName("打字时长 = 字数 ÷ 语速（10 字 5 字/秒 = 2 秒）")
    void typingFollowsCharCount() {
        assertEquals(2000, pacer.typingMs(10, 0.5));
        assertEquals(1000, pacer.typingMs(5, 0.5));
    }

    @Test
    @DisplayName("太短夹到下限、太长夹到上限（一句「嗯」也要喘口气）")
    void typingIsClamped() {
        assertEquals(900, pacer.typingMs(1, 0.5));
        assertEquals(9000, pacer.typingMs(200, 0.5));
    }

    @Test
    @DisplayName("抖动只改变多少，不改变量级（±25%）")
    void jitterScalesWithinRatio() {
        assertEquals(1500, pacer.typingMs(10, 0.0));
        assertEquals(2500, pacer.typingMs(10, 1.0));
    }

    @Test
    @DisplayName("相位倍率：醒着 1.0 / 刚醒 1.4 / 困了 1.6")
    void phaseMultipliesDelay() {
        assertEquals(2000, pacer.delayMs(10, CompanionPhase.AWAKE, false, 0.5));
        assertEquals(2800, pacer.delayMs(10, CompanionPhase.WAKING, false, 0.5));
        assertEquals(3200, pacer.delayMs(10, CompanionPhase.SLEEPY, false, 0.5));
    }

    @Test
    @DisplayName("睡着时按配置倍率，并受单条等待上限截断")
    void asleepDelayIsCapped() {
        // 6 字 → 1200ms，×8 = 9600ms（未超上限）
        assertEquals(9600, pacer.delayMs(6, CompanionPhase.ASLEEP, false, 0.5));
        // 10 字 → 2000ms，×8 = 16 秒，超过 maxDelay=15 秒 → 截到上限
        assertEquals(15000, pacer.delayMs(10, CompanionPhase.ASLEEP, false, 0.5));
    }

    @Test
    @DisplayName("「在忙」在相位倍率之上再乘一次")
    void busyMultipliesAgain() {
        assertEquals(5000, pacer.delayMs(10, CompanionPhase.AWAKE, true, 0.5));
    }

    @Test
    @DisplayName("分段停顿落在区间内，两端可命中")
    void segmentPauseWithinRange() {
        assertEquals(600, pacer.segmentPauseMs(0.0));
        assertEquals(1600, pacer.segmentPauseMs(1.0));
        long middle = pacer.segmentPauseMs(0.5);
        assertTrue(middle > 600 && middle < 1600, "中点应落在区间内，实际=" + middle);
    }

    @Test
    @DisplayName("emoji 与组合字符按一个字符算（不能因为编码长度变成三倍时长）")
    void charCountUsesCodePoints() {
        assertEquals(1, PresencePacer.charCount("🐳"));
        assertEquals(3, PresencePacer.charCount("a🐳好"));
    }
}
