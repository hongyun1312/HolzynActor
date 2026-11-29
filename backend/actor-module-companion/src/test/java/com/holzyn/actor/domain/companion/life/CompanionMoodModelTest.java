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

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 心情模型：半衰期回归、聊天只吃一半、幅度夹取与「仍有值的情绪」。
 *
 * <p>断言按公式手算：半衰期 8 小时经过 8 小时，正好走完到基线距离的一半
 * （{@code 1 - exp(-ln2) = 0.5}）。这些数字若与实现同源生成，就失去了守卫意义。</p>
 */
class CompanionMoodModelTest {

    private static final long MINUTE = 60_000L;
    private static final long HOUR = 60 * MINUTE;

    @Test
    @DisplayName("基调按 8 小时半衰期回归：90 分过 8 小时落到 78（走一半到 65）")
    void moodDecaysToHalfwayInOneHalfLife() {
        long now = 1_700_000_000_000L;
        CompanionMoodModel.Mood mood = CompanionMoodModel.decayed(90, Map.of(), now - 8 * HOUR, now,
                CompanionMoodModel.DEFAULT_BASE, CompanionMoodModel.DEFAULT_HALF_LIFE_HOURS);
        assertEquals(78, mood.value());
    }

    @Test
    @DisplayName("刚变化过（Δt=0）时不做任何回归")
    void noAgeMeansNoDecay() {
        long now = 1_700_000_000_000L;
        CompanionMoodModel.Mood mood = CompanionMoodModel.decayed(42, Map.of("happy", 60.0), now, now,
                CompanionMoodModel.DEFAULT_BASE, CompanionMoodModel.DEFAULT_HALF_LIFE_HOURS);
        assertEquals(42, mood.value());
        assertEquals(60.0, mood.dims().get("happy"), 0.001);
    }

    @Test
    @DisplayName("瞬态情绪散得快：害羞 45 分钟减半，开心 120 分钟减半")
    void transientDimsDecayFaster() {
        long now = 1_700_000_000_000L;
        CompanionMoodModel.Mood shy = CompanionMoodModel.decayed(65, Map.of("shy", 80.0), now - 45 * MINUTE, now,
                CompanionMoodModel.DEFAULT_BASE, CompanionMoodModel.DEFAULT_HALF_LIFE_HOURS);
        assertEquals(40.0, shy.dims().get("shy"), 0.01);

        CompanionMoodModel.Mood happy = CompanionMoodModel.decayed(65, Map.of("happy", 80.0), now - 120 * MINUTE, now,
                CompanionMoodModel.DEFAULT_BASE, CompanionMoodModel.DEFAULT_HALF_LIFE_HOURS);
        assertEquals(40.0, happy.dims().get("happy"), 0.01);
    }

    @Test
    @DisplayName("聊天来源的基调变化只吃一半（一句话挪不动她）")
    void chatSourceHalvesDelta() {
        CompanionMoodModel.Mood current = new CompanionMoodModel.Mood(60, Map.of());
        assertEquals(65, CompanionMoodModel.apply(current, 10, Map.of(), CompanionMoodModel.SOURCE_CHAT).value());
        assertEquals(70, CompanionMoodModel.apply(current, 10, Map.of(), CompanionMoodModel.SOURCE_EVENT).value());
    }

    @Test
    @DisplayName("幅度夹取：基调单次 ±25，瞬态单次 −30~+40，结果不出 0–100")
    void deltasAreClamped() {
        CompanionMoodModel.Mood current = new CompanionMoodModel.Mood(50, Map.of("happy", 90.0));
        CompanionMoodModel.Mood up = CompanionMoodModel.apply(current, 100,
                Map.of("happy", 100, "angry", 5), CompanionMoodModel.SOURCE_EVENT);
        assertEquals(75, up.value(), "基调单次最多 +25");
        assertEquals(100.0, up.dims().get("happy"), 0.001);
        assertEquals(5.0, up.dims().get("angry"), 0.001);

        CompanionMoodModel.Mood down = CompanionMoodModel.apply(current, -100,
                Map.of("happy", -100), CompanionMoodModel.SOURCE_EVENT);
        assertEquals(25, down.value(), "基调单次最多 −25");
        assertEquals(60.0, down.dims().get("happy"), 0.001, "瞬态单次最多 −30");
    }

    @Test
    @DisplayName("未知情绪键被忽略（词表之外的东西不进状态）")
    void unknownDimIsIgnored() {
        CompanionMoodModel.Mood current = new CompanionMoodModel.Mood(60, Map.of());
        CompanionMoodModel.Mood after = CompanionMoodModel.apply(current, 0,
                Map.of("not_a_dim", 30), CompanionMoodModel.SOURCE_EVENT);
        assertTrue(after.dims().isEmpty(), "未知键不应写进状态：" + after.dims());
    }

    @Test
    @DisplayName("进提示词的情绪只取 ≥15 的前几项，且带中文标签")
    void topDimsFilterAndLabel() {
        CompanionMoodModel.Mood mood = new CompanionMoodModel.Mood(70, Map.of(
                "happy", 40.0, "miss", 30.0, "calm", 10.0));
        List<CompanionMoodModel.DimView> top = CompanionMoodModel.top(mood, 2);
        assertEquals(2, top.size());
        assertEquals("happy", top.get(0).key());
        assertEquals("开心", top.get(0).label());
        assertEquals("miss", top.get(1).key());
        assertEquals("想念", top.get(1).label());
    }

    @Test
    @DisplayName("基调分档与表情覆盖六个区间")
    void moodLabelsCoverAllBands() {
        assertEquals("特别开心", CompanionMoodModel.label(90));
        assertEquals("挺开心", CompanionMoodModel.label(70));
        assertEquals("还行", CompanionMoodModel.label(55));
        assertEquals("有点低落", CompanionMoodModel.label(40));
        assertEquals("难过", CompanionMoodModel.label(25));
        assertEquals("很难过", CompanionMoodModel.label(10));
        assertEquals("😊", CompanionMoodModel.emoji(90));
        assertEquals("😢", CompanionMoodModel.emoji(10));
    }
}
