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

package com.holzyn.actor.domain.agent.brain.strategy;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 阶段行为骨架构的「近期已说」台账单元测试（D26）。
 *
 * <p>守四条不变量：<b>时间窗按游戏秒滑</b>（跨日自然遗忘）、<b>最新在前</b>
 * （池子耗尽时的降级要拿到最近一条）、<b>连续重复不堆叠</b>（降级路径的重复不该吃满容量）、
 * <b>空引用不记账</b>（不能因为一个 null 就建出一个桶）。</p>
 */
class StageBehaviorRepeatHistoryTest {

    /** 一天 = 86400 游戏秒。 */
    private static final long DAY = 86400L;

    @Test
    void recordsNewestFirst() {
        StageBehaviorRepeatHistory h = new StageBehaviorRepeatHistory();
        h.record(1L, "npc:1", 1000L, "闭目养神");
        h.record(1L, "npc:1", 2000L, "数干菜");
        assertEquals(List.of("数干菜", "闭目养神"), h.recentTexts(1L, "npc:1", 2000L),
                "最新在前（首项即最近一条，降级口径依赖它）");
    }

    @Test
    void windowExpiresAfterOneGameDay() {
        StageBehaviorRepeatHistory h = new StageBehaviorRepeatHistory();
        h.record(1L, "npc:1", 0L, "闭目养神");
        h.record(1L, "npc:1", DAY - 10, "数干菜");
        // 第 0 秒那条已经在窗口外（floor = DAY - 86400 = 0 → 0 不小于 floor? 见下）
        List<String> atDayEnd = h.recentTexts(1L, "npc:1", DAY - 1);
        assertTrue(atDayEnd.contains("闭目养神"), "24 游戏小时内仍然算「近期」");
        // 再过一天：两条都滑出窗口
        List<String> nextDay = h.recentTexts(1L, "npc:1", DAY * 2);
        assertTrue(nextDay.isEmpty(), "超过 24 游戏小时自然遗忘（老话回到候选池）");
    }

    @Test
    void zeroGameSecondFallsBackToCountOnly() {
        StageBehaviorRepeatHistory h = new StageBehaviorRepeatHistory();
        h.record(1L, "npc:1", null, "闭目养神");
        h.record(1L, "npc:1", 0L, "数干菜");
        assertEquals(2, h.recentTexts(1L, "npc:1", null).size(),
                "游戏时间未起步（0/null）时不做时间滑窗，只按条数截断");
    }

    @Test
    void consecutiveDuplicateNotCountedTwice() {
        StageBehaviorRepeatHistory h = new StageBehaviorRepeatHistory();
        h.record(1L, "npc:1", 100L, "闭目养神");
        h.record(1L, "npc:1", 200L, "闭目养神");
        assertEquals(1, h.recentTexts(1L, "npc:1", 200L).size(), "同一条连续重复不再堆一份");
        assertEquals(1L, h.recordedCount(), "累计记录按实际落账计");
    }

    @Test
    void blankRefOrTextNotRecorded() {
        StageBehaviorRepeatHistory h = new StageBehaviorRepeatHistory();
        h.record(null, null, 100L, "闭目养神");
        h.record(1L, "  ", 100L, "闭目养神");
        h.record(1L, "npc:1", 100L, "  ");
        assertTrue(h.recentTexts(1L, null, 100L).isEmpty(), "空引用不记账");
        assertEquals(0, h.characterCount(), "没有落账就不该建桶");
    }

    @Test
    void perCharacterBucketsDoNotLeak() {
        StageBehaviorRepeatHistory h = new StageBehaviorRepeatHistory();
        h.record(1L, "npc:1", 100L, "闭目养神");
        assertTrue(h.recentTexts(1L, "npc:2", 100L).isEmpty(), "台账按角色隔离");
        assertFalse(h.recentTexts(2L, "npc:1", 100L).contains("闭目养神"),
                "台账按项目隔离（不同存档的同名引用不是同一个人）");
    }

    @Test
    void cappedPerCharacter() {
        StageBehaviorRepeatHistory h = new StageBehaviorRepeatHistory();
        for (int i = 0; i < StageBehaviorRepeatHistory.MAX_PER_CHARACTER + 10; i++) {
            h.record(1L, "npc:1", 100L + i, "行动" + i);
        }
        assertEquals(StageBehaviorRepeatHistory.MAX_PER_CHARACTER,
                h.recentTexts(1L, "npc:1", 100L + StageBehaviorRepeatHistory.MAX_PER_CHARACTER + 9).size(),
                "每角色条数封顶（内存上限）");
    }
}
