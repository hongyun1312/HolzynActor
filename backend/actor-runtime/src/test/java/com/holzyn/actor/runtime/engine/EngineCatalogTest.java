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

package com.holzyn.actor.runtime.engine;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 引擎归属表单测（P1）。
 *
 * <p><b>为什么把 5/6/5 写死</b>：这不是“数字洁癖”，而是边界设计文档 §4.1 的唯一一张人工裁决表。
 * 新增/移动模块必须同时改 {@link EngineCatalog} 与本测试，评审时能看到“边界变了”；
 * 如果测试只断言“总数 16”，把一个模块从世界挪到角色会静默通过，边界就无人看守了。</p>
 *
 * <p><b>为什么 owner 表也要逐项断言</b>：{@code @FrozenApi.owner} 是端口台账的词，历史上
 * 按域书写（{@code sandbox}/{@code knowledge}/{@code runtime} 都不是模块 id）。漏映射一个词，
 * {@code EngineBoundaryTest} 会把合法端口误报成“未知 owner”，或者把真实倒置漏掉。</p>
 */
class EngineCatalogTest {

    /** 世界引擎的 5 个模块（设计文档 §4.1；改这里等于改边界）。 */
    private static final Set<String> WORLD_MODULES =
            Set.of("world", "map", "item", "worldgen", "unity");

    /** 角色引擎的 6 个模块。 */
    private static final Set<String> CHARACTER_MODULES =
            Set.of("npc", "agent", "growth", "memory", "dialogue", "companion");

    /** 共享内核的 5 个模块。 */
    private static final Set<String> SHARED_MODULES =
            Set.of("project", "decision", "platform", "ops", "infra-ai");

    /** 19 个 owner 的期望归属（按设计文档 §7.2）。 */
    private static final Map<String, EngineId> EXPECTED_OWNERS = Map.ofEntries(
            Map.entry("world", EngineId.WORLD),
            Map.entry("map", EngineId.WORLD),
            Map.entry("item", EngineId.WORLD),
            Map.entry("worldgen", EngineId.WORLD),
            Map.entry("unity", EngineId.WORLD),
            Map.entry("sandbox", EngineId.WORLD),
            Map.entry("npc", EngineId.CHARACTER),
            Map.entry("agent", EngineId.CHARACTER),
            Map.entry("growth", EngineId.CHARACTER),
            Map.entry("memory", EngineId.CHARACTER),
            Map.entry("dialogue", EngineId.CHARACTER),
            Map.entry("knowledge", EngineId.CHARACTER),
            Map.entry("companion", EngineId.CHARACTER),
            Map.entry("project", EngineId.SHARED),
            Map.entry("decision", EngineId.SHARED),
            Map.entry("platform", EngineId.SHARED),
            Map.entry("ops", EngineId.SHARED),
            Map.entry("infra-ai", EngineId.SHARED),
            Map.entry("runtime", EngineId.SHARED));

    @Test
    @DisplayName("模块表：16 个模块分成世界 5 / 角色 6 / 共享 5 三组")
    void moduleTableIsExactlyThreeEvenGroups() {
        assertEquals(16, EngineCatalog.moduleCount(), "模块归属表应覆盖 16 个 @ActorModule");
        assertEquals(WORLD_MODULES, new HashSet<>(EngineCatalog.modulesOf(EngineId.WORLD)));
        assertEquals(CHARACTER_MODULES, new HashSet<>(EngineCatalog.modulesOf(EngineId.CHARACTER)));
        assertEquals(SHARED_MODULES, new HashSet<>(EngineCatalog.modulesOf(EngineId.SHARED)));
        assertEquals(5, EngineCatalog.modulesOf(EngineId.WORLD).size(), "世界引擎应为 5 个模块");
        assertEquals(6, EngineCatalog.modulesOf(EngineId.CHARACTER).size(), "角色引擎应为 6 个模块");
        assertEquals(5, EngineCatalog.modulesOf(EngineId.SHARED).size(), "共享内核应为 5 个模块");

        Set<String> all = new HashSet<>();
        all.addAll(WORLD_MODULES);
        all.addAll(CHARACTER_MODULES);
        all.addAll(SHARED_MODULES);
        assertEquals(16, all.size(), "三组不得重叠（并集必须 16）");
        assertEquals(all, EngineCatalog.moduleEngines().keySet(), "归属表的键集合必须与三组并集一致");
    }

    @Test
    @DisplayName("owner 表：19 个 @FrozenApi.owner 全部有明确归属")
    void ownerTableCoversAllKnownOwners() {
        assertEquals(19, EngineCatalog.ownerCount(), "owner 归属表应覆盖 19 个已出现的 owner 词");
        for (Map.Entry<String, EngineId> entry : EXPECTED_OWNERS.entrySet()) {
            assertEquals(entry.getValue(), EngineCatalog.engineOfOwner(entry.getKey()),
                    "owner 归属不符：" + entry.getKey());
        }
        assertEquals(EXPECTED_OWNERS.keySet(), EngineCatalog.ownerEngines().keySet(),
                "归属表的键集合必须与期望 owner 集合一致");
    }

    @Test
    @DisplayName("未知模块/owner 返回 null，不静默归类")
    void unknownValuesReturnNull() {
        assertNull(EngineCatalog.engineOfModule(null));
        assertNull(EngineCatalog.engineOfModule(""));
        assertNull(EngineCatalog.engineOfModule("no-such-module"));
        assertNull(EngineCatalog.engineOfOwner(null));
        assertNull(EngineCatalog.engineOfOwner(""));
        assertNull(EngineCatalog.engineOfOwner("no-such-owner"));
        assertNull(EngineId.fromId("no-such-engine"));
    }

    @Test
    @DisplayName("requireEngineOfModule：未登记模块 fail-fast，诊断含模块名")
    void requireEngineOfModuleFailsFast() {
        assertEquals(EngineId.WORLD, EngineCatalog.requireEngineOfModule("world"));
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> EngineCatalog.requireEngineOfModule("no-such-module"));
        assertTrue(error.getMessage().contains("no-such-module"), "诊断必须带模块 id");
        assertTrue(error.getMessage().contains("EngineCatalog.MODULE_ENGINES"), "诊断必须指出去哪登记");
    }

    @Test
    @DisplayName("归属表不可变：外部只能读，不能改")
    void tablesAreImmutable() {
        assertThrows(UnsupportedOperationException.class,
                () -> EngineCatalog.moduleEngines().put("hacked", EngineId.SHARED));
        assertThrows(UnsupportedOperationException.class,
                () -> EngineCatalog.ownerEngines().put("hacked", EngineId.SHARED));
        assertThrows(UnsupportedOperationException.class,
                () -> EngineCatalog.modulesOf(EngineId.WORLD).add("hacked"));
    }

    @Test
    @DisplayName("EngineId：id 与枚举一一对应，fromId 可反查")
    void engineIdRoundTrip() {
        for (EngineId engine : EngineId.values()) {
            assertEquals(engine, EngineId.fromId(engine.id()));
        }
        assertEquals("world", EngineId.WORLD.id());
        assertEquals("角色引擎", EngineId.CHARACTER.displayName());
    }
}
