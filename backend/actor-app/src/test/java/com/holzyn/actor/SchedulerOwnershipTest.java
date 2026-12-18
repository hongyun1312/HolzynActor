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

package com.holzyn.actor;

import com.holzyn.actor.shared.port.world.WorldActionDispatchPort;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Scheduling ownership guard: the container decides the cadence and never calls the ports of the character
 * engine.
 *
 * A structural assertion is needed because this kind of overreach is not a single wrong line but a situation
 * where anyone can call anything. A container holding the action execution port still works, and one holding
 * the decision activation port still makes decisions, so no unit test goes red. The cost appears much later:
 * the release cadence of the container becomes tied to that of the character engine, and narrowing a contract
 * once can revive an incident where characters keep moving in a paused world while everything looks normal.
 * Four structural checks guard the boundary.
 * First, the container uses no character engine port: the main sources of the runtime artifact import none of
 * the plan, execution, activation, and character read ports, and none of the five character engine artifact
 * packages.
 * Second, access goes only through the world entry point: the world tick scheduler source mentions the world
 * action dispatch port and no longer mentions the action execution or action plan ports.
 * Third, the implementation is unique and lives in the world: the world action dispatch port has exactly one
 * implementation in the whole repository.
 * Fourth, the scanner checks itself: both the positive and the negative side match, which prevents a wrong path
 * from making the assertion vacuously true.
 *
 * The approach matches ActionBoundaryTest and WorldViewEntryTest: scan the sources and look only at src/main.
 */
class SchedulerOwnershipTest {

    /** The four ports owned by the character engine that the container used to call directly. */
    private static final List<String> CHARACTER_OWNED_PORTS = List.of(
            "import com.holzyn.actor.shared.port.agent.ActionPlanPort;",
            "import com.holzyn.actor.shared.port.character.ActionPlanCommandPort;",
            "import com.holzyn.actor.shared.port.agent.ActionExecutionPort;",
            "import com.holzyn.actor.shared.port.decision.DecisionActivationPort;",
            "import com.holzyn.actor.shared.port.CharacterQueryPort;");

    /** Package prefixes of the five character engine artifacts, which the container must not know. */
    private static final List<String> CHARACTER_MODULE_PACKAGES = List.of(
            "import com.holzyn.actor.domain.agent.",
            "import com.holzyn.actor.domain.npc.",
            "import com.holzyn.actor.domain.growth.",
            "import com.holzyn.actor.domain.memory.",
            "import com.holzyn.actor.domain.dialogue.",
            "import com.holzyn.actor.domain.knowledge.");

    @Test
    @DisplayName("容器零角色引擎依赖：actor-runtime 主源码不 import 四个 CE 端口与 CE 构件包")
    void containerDoesNotImportCharacterEngine() throws IOException {
        List<Path> sources = mainSourcesOf("actor-runtime");
        assertTrue(sources.size() > 5, "扫描面异常：" + sources.size());
        List<String> violations = new ArrayList<>();
        for (Path file : sources) {
            String text = Files.readString(file);
            for (String needle : CHARACTER_OWNED_PORTS) {
                if (text.contains(needle)) {
                    violations.add(file.getFileName() + " → " + needle);
                }
            }
            for (String needle : CHARACTER_MODULE_PACKAGES) {
                if (text.contains(needle)) {
                    violations.add(file.getFileName() + " → " + needle);
                }
            }
        }
        assertTrue(violations.isEmpty(),
                "容器（actor-runtime）不得直接依赖角色引擎（调度所有权归位 P5）: " + violations);
    }

    @Test
    @DisplayName("只经世界入口：调度器 import 世界派发端口，且不再 import 执行/计划/激活端口")
    void schedulerOnlyTalksToWorldDispatchPort() throws IOException {
        Path scheduler = backendRoot().resolve("actor-runtime").resolve("src").resolve("main")
                .resolve("java").resolve("com").resolve("holzyn").resolve("actor")
                .resolve("runtime").resolve("tick").resolve("WorldTickScheduler.java");
        assertTrue(Files.isRegularFile(scheduler), "调度器源码必须可见：" + scheduler);
        String text = Files.readString(scheduler);

        // The criterion reads imports, which are the compile-time dependencies, rather than the whole text,
        // because a class comment may mention that it called the action execution port before the migration,
        // which is history and must not count as overreach. Only an import can create a dependency.
        assertTrue(text.contains("import com.holzyn.actor.shared.port.world.WorldActionDispatchPort;"),
                "调度器必须 import 世界侧派发入口（P5 / P167）");
        assertFalse(text.contains("import com.holzyn.actor.shared.port.agent.ActionExecutionPort;"),
                "调度器不得 import 角色引擎的行动执行端口（B-05）");
        assertFalse(text.contains("import com.holzyn.actor.shared.port.agent.ActionPlanPort;"),
                "调度器不得 import 角色引擎的计划端口（B-05）");
        assertFalse(text.contains("import com.holzyn.actor.shared.port.agent.ActionAdjudicationPort;"),
                "裁决执行也已收进世界侧派发服务，调度器不再需要该端口");
        assertFalse(text.contains("import com.holzyn.actor.shared.port.decision.DecisionActivationPort;"),
                "调度器不得 import 角色引擎的激活端口（B-05）");
        assertFalse(text.contains("import com.holzyn.actor.shared.port.CharacterQueryPort;"),
                "调度器不得 import 角色读取端口（B-05：角色→项目解析已迁走）");
    }

    @Test
    @DisplayName("实现唯一：WorldActionDispatchPort 只有世界侧一个实现")
    void dispatchPortHasSingleWorldImplementation() throws IOException {
        List<String> impls = filesMentioning(allMainSources(), "implements WorldActionDispatchPort");
        assertEquals(1, impls.size(), "WorldActionDispatchPort 只允许一个实现，实际：" + impls);
        assertTrue(impls.get(0).startsWith("actor-module-world"),
                "实现必须住在 world（端口 owner），实际：" + impls.get(0));
        assertTrue(impls.get(0).endsWith("WorldActionDispatchPortAdapter.java"),
                "实现必须是 world 的端口适配器，实际：" + impls.get(0));
        assertTrue(WorldActionDispatchPort.class.isInterface(), "P167 必须是接口");
    }

    @Test
    @DisplayName("扫描器自检：世界侧能扫到派发实现，容器侧一条 CE 端口都没有")
    void scannerIsNotDegenerate() throws IOException {
        List<Path> world = mainSourcesOf("actor-module-world");
        assertFalse(world.isEmpty(), "扫描面不能为空");
        assertFalse(filesMentioning(world, "implements WorldActionDispatchPort").isEmpty(),
                "world 里必须能扫到派发端口实现");

        List<Path> runtime = mainSourcesOf("actor-runtime");
        assertTrue(filesMentioning(runtime, "WorldActionDispatchPort").size() >= 1,
                "容器里必须能扫到「经世界入口」这条线索（否则 scanner 已退化）");
        assertTrue(filesMentioning(runtime, "import com.holzyn.actor.shared.port.agent.ActionExecutionPort;").isEmpty(),
                "容器里不得能扫到 CE 执行端口");
    }

    // ==================== helpers ====================

    private static Path backendRoot() {
        return BackendPaths.backendRoot();
    }

    private static List<Path> mainSourcesOf(String module) throws IOException {
        Path root = backendRoot().resolve(module).resolve("src").resolve("main").resolve("java");
        List<Path> files = new ArrayList<>();
        if (!Files.isDirectory(root)) {
            return files;
        }
        try (Stream<Path> walk = Files.walk(root)) {
            walk.filter(p -> p.toString().endsWith(".java")).forEach(files::add);
        }
        return files;
    }

    private static List<Path> allMainSources() throws IOException {
        Path backend = backendRoot();
        List<Path> files = new ArrayList<>();
        try (Stream<Path> dirs = Files.list(backend)) {
            for (Path dir : dirs.filter(Files::isDirectory).toList()) {
                Path main = dir.resolve("src").resolve("main").resolve("java");
                if (!Files.isDirectory(main)) {
                    continue;
                }
                try (Stream<Path> walk = Files.walk(main)) {
                    walk.filter(p -> p.toString().endsWith(".java")).forEach(files::add);
                }
            }
        }
        return files;
    }

    private static List<String> filesMentioning(List<Path> sources, String needle) throws IOException {
        Path backend = backendRoot();
        List<String> hits = new ArrayList<>();
        for (Path file : sources) {
            if (Files.readString(file).contains(needle)) {
                hits.add(backend.relativize(file).toString());
            }
        }
        return hits;
    }
}
