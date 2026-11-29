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

package com.holzyn.actor.runtime.random;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link LegacyDeterministicRandom} 单元测试（R4b-B4：{@code random.mode=legacy} 回退开关）。
 *
 * <p>三条判据对应回退语义：① 四参派生<b>不再可复现</b>（这就是 legacy）；② 显式种子重载
 * 仍与 {@code new Random(seed)} 逐位一致（B 类 8 处不受回退影响）；③ {@code seedOf} 仍是纯函数
 * （日志/指纹可用，但它不再决定派生结果）。</p>
 */
class LegacyDeterministicRandomTest {

    private final LegacyDeterministicRandom random = new LegacyDeterministicRandom();

    @Test
    @DisplayName("legacy：四参派生每次新建无种子流（不再可复现）")
    void fourArgDerivationIsUnseeded() {
        Set<Long> values = new HashSet<>();
        for (int i = 0; i < 8; i++) {
            values.add(random.nextLong("npc", "project:1:npc:2", 60L, "npc.action"));
        }
        assertTrue(values.size() > 1, "legacy 模式下同参多次取值必须不同（否则回退没生效）");

        long a = random.nextLong("npc", "project:1:npc:2", 60L, "npc.action");
        long b = random.nextLong("npc", "project:1:npc:2", 60L, "npc.action");
        assertNotEquals(a, b, "连续两次派生不得相等（2^64 分之一的事故概率可忽略）");

        Random stream = random.randomOf("growth", "project:1:npc:3", 120L, "growth.death");
        assertTrue(stream.nextDouble() >= 0.0 && stream.nextDouble() < 1.0, "流仍产出 [0,1)");
    }

    @Test
    @DisplayName("legacy：显式种子重载与 new Random(seed) 逐位一致（B 类 8 处行为不变）")
    void explicitSeedIsUnchanged() {
        long seed = 20261118L;
        Random expected = new Random(seed);
        Random actual = random.randomOf(seed);
        for (int i = 0; i < 100; i++) {
            assertEquals(expected.nextLong(), actual.nextLong(), "第 " + i + " 个 long 必须一致");
        }
        Random expectedDouble = new Random(seed);
        Random actualDouble = random.randomOf(seed);
        for (int i = 0; i < 100; i++) {
            assertEquals(expectedDouble.nextDouble(), actualDouble.nextDouble(), 0.0,
                    "第 " + i + " 个 double 必须一致");
        }
    }

    @Test
    @DisplayName("legacy：seedOf 仍是纯函数（同参同值）")
    void seedOfIsStillPure() {
        long first = random.seedOf("npc", "project:1:npc:2", 60L, "npc.action");
        assertEquals(first, random.seedOf("npc", "project:1:npc:2", 60L, "npc.action"));
        assertNotEquals(first, random.seedOf("npc", "project:1:npc:2", 61L, "npc.action"));
    }
}
