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

import com.holzyn.actor.shared.util.OperatingMode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 模式预设与偏离判定的单元测试。
 *
 * <p>这组断言守的是模式的「语义后果」：切到聊天模式必须冻结、切到陪伴模式必须连常驻开关一起关、
 * 切回世界模式不能替用户解冻。它们看着像是三个常量断言，实际是三条产品承诺。</p>
 */
class ModePresetTest {

    @Test
    @DisplayName("聊天模式预设：冻结 + 保留常驻开关 + 关掉实时决策")
    void chatPreset() {
        ModePreset preset = ModePreset.of(OperatingMode.CHAT, false, true);
        assertTrue(preset.paused());
        assertTrue(preset.worldRunning());
        assertFalse(preset.realtimeDecision());
    }

    @Test
    @DisplayName("陪伴模式预设：冻结 + 关闭常驻开关（这一层没有世界可跑）")
    void companionPreset() {
        ModePreset preset = ModePreset.of(OperatingMode.COMPANION, false, true);
        assertTrue(preset.paused());
        assertFalse(preset.worldRunning());
        assertFalse(preset.realtimeDecision());
    }

    @Test
    @DisplayName("世界模式预设：沿用现值，只保证允许推进")
    void worldPresetKeepsCurrentSwitches() {
        ModePreset preset = ModePreset.of(OperatingMode.WORLD, true, true);
        assertTrue(preset.paused(), "用户手动暂停的世界，切模式不该悄悄跑起来");
        assertTrue(preset.worldRunning());
        assertTrue(preset.realtimeDecision());

        ModePreset thawed = ModePreset.of(OperatingMode.WORLD, false, false);
        assertFalse(thawed.paused());
        assertFalse(thawed.realtimeDecision(), "解冻不等于自动激活实时决策（恢复世界是显式动作）");
    }

    @Test
    @DisplayName("完全一致时没有偏离项")
    void noDeviationWhenMatches() {
        ModePreset preset = ModePreset.of(OperatingMode.CHAT, false, false);
        assertTrue(preset.matches(true, true, false));
        assertEquals(List.of(), preset.deviations(true, true, false));
    }

    @Test
    @DisplayName("偏离项按固定顺序给出：暂停 → 持续运行 → 实时决策")
    void deviationsInFixedOrder() {
        ModePreset preset = ModePreset.of(OperatingMode.CHAT, false, false);
        assertEquals(List.of(ModePreset.DEVIATION_PAUSED,
                        ModePreset.DEVIATION_WORLD_RUNNING,
                        ModePreset.DEVIATION_REALTIME_DECISION),
                preset.deviations(false, false, true));
        assertFalse(preset.matches(false, false, true));

        assertEquals(List.of(ModePreset.DEVIATION_PAUSED), preset.deviations(false, true, false));
    }
}
