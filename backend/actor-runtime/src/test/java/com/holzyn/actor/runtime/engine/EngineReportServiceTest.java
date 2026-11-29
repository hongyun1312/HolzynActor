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

import com.holzyn.actor.runtime.module.ModuleRegistry;
import com.holzyn.actor.runtime.module.ModuleReport;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 引擎诊断服务单测（P1）。
 *
 * <p><b>为什么测这个“只是分组”的服务</b>：端点最终给运维看的就是这份分组。分组错一位
 * （把 agent 归到世界、把 unassigned 静默塞进 Shared），引擎边界在运行期就失真，而单测
 * 只覆盖 {@link EngineCatalog} 是发现不了的——那是“表对不对”，这里是“表用没用对”。</p>
 */
class EngineReportServiceTest {

    @Test
    @DisplayName("按引擎分组：计数、排序、未登记模块不静默归类")
    void groupsModulesByEngine() {
        ModuleRegistry registry = mock(ModuleRegistry.class);
        ModuleReport snapshot = mock(ModuleReport.class);
        when(registry.snapshot()).thenReturn(snapshot);
        when(snapshot.modules()).thenReturn(List.of(
                module("npc", "角色与状态", "UP", 50, 4, List.of("NpcStatePort")),
                module("world", "世界运行时", "UP", 20, 3, List.of("WorldTickPort", "WorldRuntimePort")),
                module("project", "项目与世界存档", "DOWN", 30, 2, List.of()),
                module("mystery", "未登记模块", "UP", 999, 1, List.of())));

        EngineReport report = new EngineReportService(registry).report();

        assertEquals(List.of("world", "character", "shared"),
                report.engines().stream().map(EngineReport.Engine::id).toList(),
                "引擎顺序必须与 EngineId 声明顺序一致（端点稳定输出）");

        EngineReport.Engine world = engine(report, "world");
        assertEquals(1, world.moduleCount());
        assertEquals(3, world.beanCount());
        assertEquals(2, world.portsProvided());
        assertEquals("world", world.modules().get(0).id());

        EngineReport.Engine character = engine(report, "character");
        assertEquals(1, character.moduleCount());
        assertEquals("npc", character.modules().get(0).id());
        assertEquals(4, character.beanCount());

        EngineReport.Engine shared = engine(report, "shared");
        assertEquals(1, shared.moduleCount());
        assertEquals("DOWN", shared.modules().get(0).status());

        assertEquals(4, report.totals().modules(), "模块总数应包含未登记模块");
        assertEquals(10, report.totals().beans());
        assertEquals(3, report.totals().portsProvided());
        assertEquals(List.of("mystery"), report.totals().unassignedModules(),
                "未登记模块必须显式暴露，不能静默归入 Shared");
    }

    @Test
    @DisplayName("空快照：仍返回三个引擎，而不是 null/404")
    void emptySnapshotStillReturnsThreeEngines() {
        ModuleRegistry registry = mock(ModuleRegistry.class);
        ModuleReport snapshot = mock(ModuleReport.class);
        when(registry.snapshot()).thenReturn(snapshot);
        when(snapshot.modules()).thenReturn(List.of());

        EngineReport report = new EngineReportService(registry).report();

        assertEquals(3, report.engines().size());
        assertEquals(0, report.engines().get(0).moduleCount());
        assertEquals(0, report.totals().modules());
        assertEquals(List.of(), report.totals().unassignedModules());
    }

    private static ModuleReport.Module module(String id, String name, String status, int order,
                                              int beanCount, List<String> ports) {
        return new ModuleReport.Module(
                id,
                "actor-module-" + id,
                status,
                order,
                List.of(),
                List.of(),
                beanCount,
                0,
                ports,
                List.of());
    }

    private static EngineReport.Engine engine(EngineReport report, String id) {
        return report.engines().stream()
                .filter(engine -> engine.id().equals(id))
                .findFirst()
                .orElseThrow(() -> new AssertionError("缺少引擎：" + id));
    }
}
