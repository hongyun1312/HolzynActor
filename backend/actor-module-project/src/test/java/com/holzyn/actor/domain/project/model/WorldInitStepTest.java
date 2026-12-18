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

package com.holzyn.actor.domain.project.model;

import com.holzyn.actor.shared.view.WorldMode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Shape of the initialisation step table: order, requirement flags and the wording of the steps whose
 * meaning changed.
 *
 * Order is asserted because three consumers read it as the execution order: the wizard rail, the gate that
 * requires every earlier required step to be done, and the status rows. The labels are asserted because they
 * are the only place a user learns what a step now does, and three of them describe behaviour that used to be
 * something else entirely: the cast step now designs the relation web, the resident step fills open slots
 * first, and the relation step validates instead of generating from scratch. A label that quietly reverts to
 * the old wording would describe a pipeline that no longer exists.
 */
class WorldInitStepTest {

    @Test
    @DisplayName("顺序：index 从 1 起严格递增，且与枚举声明顺序一致")
    void indexesFollowDeclarationOrder() {
        WorldInitStep[] steps = WorldInitStep.values();
        assertEquals(11, steps.length, "步骤数变化时前端步骤条与状态快照分母要一起改");
        for (int i = 0; i < steps.length; i++) {
            assertEquals(i + 1, steps[i].index(), steps[i].code() + " 的执行序号应为 " + (i + 1));
        }
        assertEquals(steps.length, WorldInitStep.total());
    }

    @Test
    @DisplayName("编码：全小写、无重复，且能被 of() 反查（大小写与空白不敏感）")
    void codesAreUniqueAndResolvable() {
        Set<String> seen = new HashSet<>();
        for (WorldInitStep step : WorldInitStep.values()) {
            String code = step.code();
            assertNotNull(code);
            assertEquals(code.toLowerCase(java.util.Locale.ROOT), code, "步骤编码应全小写：" + code);
            assertTrue(seen.add(code), "步骤编码重复：" + code);
            assertSame(step, WorldInitStep.of(code).orElseThrow());
            assertSame(step, WorldInitStep.of("  " + code.toUpperCase(java.util.Locale.ROOT) + " ").orElseThrow());
        }
        assertTrue(WorldInitStep.of("no_such_step").isEmpty());
        assertTrue(WorldInitStep.of(null).isEmpty());
    }

    @Test
    @DisplayName("必需性：六个地基步骤必需，家族/地图/宏观/知识可选")
    void requiredFlagsMatchTheGate() {
        Set<String> required = new HashSet<>();
        Set<String> optional = new HashSet<>();
        for (WorldInitStep step : WorldInitStep.values()) {
            (step.required() ? required : optional).add(step.code());
        }
        assertEquals(Set.of("worldview", "locations", "cast", "characters", "npcs", "relations", "world_time"),
                required);
        assertEquals(Set.of("family", "world_map", "macro", "knowledge"), optional);
    }

    @Test
    @DisplayName("标签：阵容/居民/关系三步写的是新语义，不是旧的「生成角色」「生成关系」")
    void labelsDescribeTheCurrentPipeline() {
        assertEquals("角色阵容与关系网", WorldInitStep.CAST.label());
        assertEquals("普通居民（补位）", WorldInitStep.NPCS.label());
        assertEquals("关系校验与落边", WorldInitStep.RELATIONS.label());
        assertEquals("家族与基因", WorldInitStep.FAMILY.label());
        assertEquals("世界地图与住所", WorldInitStep.WORLD_MAP.label());
    }

    @Test
    @DisplayName("说明：每步都有引导文案，且降级步骤写明「不做什么」")
    void descriptionsStateWhatIsNoLongerDone() {
        for (WorldInitStep step : WorldInitStep.values()) {
            assertNotNull(step.desc(), step.code() + " 缺说明");
            assertFalse(step.desc().isBlank(), step.code() + " 说明为空");
        }
        assertTrue(WorldInitStep.FAMILY.desc().contains("基因档案"), "家族步骤说明应写明降级为基因建档");
        assertTrue(WorldInitStep.FAMILY.desc().contains("不再按姓氏聚户"), "家族步骤说明应写明不再聚户");
        assertTrue(WorldInitStep.WORLD_MAP.desc().contains("按人分配住所"), "地图步骤说明应写明按人分配住所");
        assertTrue(WorldInitStep.RELATIONS.desc().contains("校验"), "关系步骤说明应写明校验");
    }

    @Test
    @DisplayName("可见性：日常世界不列宏观模板，正常世界 11 步全列")
    void macroStepHidesInDailyWorlds() {
        List<String> daily = new ArrayList<>();
        for (WorldInitStep step : WorldInitStep.values()) {
            if (step.visibleIn(WorldMode.DAILY)) {
                daily.add(step.code());
            }
        }
        assertEquals(10, daily.size());
        assertFalse(daily.contains("macro"));
        assertEquals(11, WorldInitStep.visibleCount(WorldMode.NORMAL));
        assertEquals(10, WorldInitStep.visibleCount(WorldMode.DAILY));
        assertEquals(11, WorldInitStep.visibleCount(null));
        assertTrue(WorldInitStep.MACRO.visibleIn(WorldMode.NORMAL));
    }
}
