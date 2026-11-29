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

package com.holzyn.actor.domain.world.mode;

import com.holzyn.actor.shared.util.ModeCapabilities;
import com.holzyn.actor.shared.util.ModeCapabilityState;
import com.holzyn.actor.shared.util.OperatingMode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 能力矩阵的结构性断言。
 *
 * <p>矩阵是一张手写常量表，最容易坏的地方不是某个格子填错，而是「某个模式少了一行」——
 * 少一行不会报错，只会让那个能力在该模式下静默变成「不可用」。因此这里守的是结构：
 * 每个模式覆盖全部能力词、顺序与词表一致、三态取值合法。</p>
 */
class ModeCapabilityCatalogTest {

    @Test
    @DisplayName("每个模式都覆盖全部能力词，且行序与词表一致")
    void everyModeCoversAllCapabilitiesInOrder() {
        for (OperatingMode mode : OperatingMode.values()) {
            List<String> keys = new ArrayList<>(ModeCapabilityCatalog.matrix().get(mode).keySet());
            assertEquals(ModeCapabilities.ALL, keys, "模式 " + mode + " 的能力行与词表不一致（含顺序）");
        }
    }

    @Test
    @DisplayName("世界模式：推进、实时对话、关系、记忆、化身、入场直接可用；冻结类能力需切模式")
    void worldModeCapabilities() {
        List<String> available = ModeCapabilityCatalog.availableIn(OperatingMode.WORLD);
        assertTrue(available.contains(ModeCapabilities.WORLD_ADVANCE));
        assertTrue(available.contains(ModeCapabilities.WORLD_LIVE_DIALOGUE));
        assertTrue(available.contains(ModeCapabilities.PLAYER_AVATAR));
        assertTrue(available.contains(ModeCapabilities.COMPANION_PRESENCE));
        // 冻结对谈与群聊在世界模式里是「切一下就能用」，不是「没有」
        assertFalse(available.contains(ModeCapabilities.DIALOGUE_FROZEN));
        assertEquals(ModeCapabilityState.SWITCH_REQUIRED,
                ModeCapabilityCatalog.stateOf(OperatingMode.WORLD, ModeCapabilities.DIALOGUE_FROZEN));
        // 陪伴生活要等角色入场，同属「先切模式」
        assertEquals(ModeCapabilityState.SWITCH_REQUIRED,
                ModeCapabilityCatalog.stateOf(OperatingMode.WORLD, ModeCapabilities.COMPANION_LIFE));
        // 陪伴空间与任何世界无关
        assertEquals(ModeCapabilityState.UNAVAILABLE,
                ModeCapabilityCatalog.stateOf(OperatingMode.WORLD, ModeCapabilities.COMPANION_SPACE));
    }

    @Test
    @DisplayName("聊天模式：冻结对谈/群聊/世界书可用，世界推进需切回世界模式")
    void chatModeCapabilities() {
        List<String> available = ModeCapabilityCatalog.availableIn(OperatingMode.CHAT);
        assertTrue(available.contains(ModeCapabilities.DIALOGUE_FROZEN));
        assertTrue(available.contains(ModeCapabilities.DIALOGUE_GROUP));
        assertTrue(available.contains(ModeCapabilities.DIALOGUE_WORLDBOOK));
        assertFalse(available.contains(ModeCapabilities.WORLD_ADVANCE));
        // 世界推进不是「聊天模式里没有这个能力」，而是「切回世界模式就能用」——
        // 这是「恢复世界」唯一合法入口的界面表述（要弹确认，不是把入口藏掉）
        assertEquals(ModeCapabilityState.SWITCH_REQUIRED,
                ModeCapabilityCatalog.stateOf(OperatingMode.CHAT, ModeCapabilities.WORLD_ADVANCE));
        assertEquals(ModeCapabilityState.UNAVAILABLE,
                ModeCapabilityCatalog.stateOf(OperatingMode.CHAT, ModeCapabilities.PLAYER_AVATAR));
    }

    @Test
    @DisplayName("陪伴模式：生活与陪伴空间可用，世界与对谈能力「切一下就能用」（不是没有）")
    void companionModeCapabilities() {
        List<String> available = ModeCapabilityCatalog.availableIn(OperatingMode.COMPANION);
        assertTrue(available.contains(ModeCapabilities.COMPANION_LIFE));
        assertTrue(available.contains(ModeCapabilities.COMPANION_SPACE));
        assertTrue(available.contains(ModeCapabilities.MEMORY_TIERED));
        assertEquals(ModeCapabilityState.SWITCH_REQUIRED,
                ModeCapabilityCatalog.stateOf(OperatingMode.COMPANION, ModeCapabilities.COMPANION_PRESENCE));
        // 世界推进判成「需切换」而不是「不可用」：陪伴模式下点世界页面应当弹一次确认并切回去，
        // 判成不可用会让所有世界入口变成弹回原地的死路（见矩阵里的注释）
        assertEquals(ModeCapabilityState.SWITCH_REQUIRED,
                ModeCapabilityCatalog.stateOf(OperatingMode.COMPANION, ModeCapabilities.WORLD_ADVANCE));
        assertEquals(ModeCapabilityState.SWITCH_REQUIRED,
                ModeCapabilityCatalog.stateOf(OperatingMode.COMPANION, ModeCapabilities.DIALOGUE_GROUP));
        // 世界内实时对话要先进世界并站到场上，仍属「切模式」；但它不可能在本模式下直接可用
        assertFalse(available.contains(ModeCapabilities.WORLD_ADVANCE));
        assertFalse(available.contains(ModeCapabilities.DIALOGUE_FROZEN));
    }

    @Test
    @DisplayName("每个能力至少有一个模式可直接用——否则它只是文档里的形容词")
    void everyCapabilityIsAvailableSomewhere() {
        for (String capability : ModeCapabilities.ALL) {
            boolean usable = false;
            for (OperatingMode mode : OperatingMode.values()) {
                usable |= ModeCapabilityCatalog.stateOf(mode, capability) == ModeCapabilityState.AVAILABLE;
            }
            assertTrue(usable, "能力 " + capability + " 在任何模式下都不可用");
        }
    }

    @Test
    @DisplayName("未知能力词抛 IllegalArgumentException，不静默返回不可用")
    void unknownCapabilityIsRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> ModeCapabilityCatalog.stateOf(OperatingMode.WORLD, "world.advance.typo"));
        assertThrows(IllegalArgumentException.class,
                () -> ModeCapabilityCatalog.stateOf(OperatingMode.WORLD, null));
    }

    @Test
    @DisplayName("空模式按世界模式处理（缺行项目的历史语义）")
    void nullModeFallsBackToWorld() {
        assertEquals(ModeCapabilityCatalog.stateOf(OperatingMode.WORLD, ModeCapabilities.WORLD_ADVANCE),
                ModeCapabilityCatalog.stateOf(null, ModeCapabilities.WORLD_ADVANCE));
    }

    @Test
    @DisplayName("对外矩阵是只读视图，调用方改不动内部表")
    void matrixIsReadOnly() {
        Map<OperatingMode, Map<String, ModeCapabilityState>> matrix = ModeCapabilityCatalog.matrix();
        assertThrows(UnsupportedOperationException.class,
                () -> matrix.get(OperatingMode.WORLD).put(ModeCapabilities.WORLD_ADVANCE,
                        ModeCapabilityState.UNAVAILABLE));
    }
}
