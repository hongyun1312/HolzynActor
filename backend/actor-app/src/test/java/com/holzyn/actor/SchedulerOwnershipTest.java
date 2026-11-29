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

import com.holzyn.actor.shared.port.WorldActionDispatchPort;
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
 * 调度所有权守卫（P5，路线图 B-05）：<b>容器只决定节拍，不调角色引擎的端口</b>。
 *
 * <p><b>为什么需要结构性断言</b>：这类越界不是一行写错，而是「谁都能调用」——容器拿到
 * `ActionExecutionPort` 也能跑通、拿到 `DecisionActivationPort` 也能判，所以任何一条单测都不会红。
 * 代价要很久以后才显形：容器与角色引擎的发布节奏绑在一起，收窄一次契约就可能让「暂停的世界
 * 里角色还在动」这种事故复活，而现场看起来完全正常。因此这里按四条结构性口径守：</p>
 * <ol>
 *   <li><b>容器零 CE 端口</b>：{@code actor-runtime} 主源码不 import 计划/执行/激活/角色读取四个
 *       角色引擎端口，也不 import 五个 CE 构件的包；</li>
 *   <li><b>只经世界入口</b>：{@code WorldTickScheduler} 源码出现 {@code WorldActionDispatchPort}、
 *       不再出现 {@code ActionExecutionPort} / {@code ActionPlanPort}；</li>
 *   <li><b>实现唯一且住在 world</b>：{@code WorldActionDispatchPort} 全仓只有 1 个实现类；</li>
 *   <li><b>扫描器自检</b>：positive/negative 两侧都能命中，防「路径写错 → 断言恒真」。</li>
 * </ol>
 *
 * <p>与 {@code ActionBoundaryTest} / {@code WorldViewEntryTest} 同口径：扫源码、只看
 * {@code src/main}。</p>
 */
class SchedulerOwnershipTest {

    /** 角色引擎所有、且曾被容器直接调用的四个端口（P5 前）。 */
    private static final List<String> CHARACTER_OWNED_PORTS = List.of(
            "import com.holzyn.actor.shared.port.ActionPlanPort;",
            "import com.holzyn.actor.shared.port.ActionPlanCommandPort;",
            "import com.holzyn.actor.shared.port.ActionExecutionPort;",
            "import com.holzyn.actor.shared.port.DecisionActivationPort;",
            "import com.holzyn.actor.shared.port.CharacterQueryPort;");

    /** 五个角色引擎构件的包前缀（容器不得认识业务类）。 */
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

        // 判据看 import（编译期依赖）而不是全文：类注释里会提到「迁移前它调过 ActionExecutionPort」，
        // 那是历史说明，不该被当成越界；能产生依赖的只有 import。
        assertTrue(text.contains("import com.holzyn.actor.shared.port.WorldActionDispatchPort;"),
                "调度器必须 import 世界侧派发入口（P5 / P167）");
        assertFalse(text.contains("import com.holzyn.actor.shared.port.ActionExecutionPort;"),
                "调度器不得 import 角色引擎的行动执行端口（B-05）");
        assertFalse(text.contains("import com.holzyn.actor.shared.port.ActionPlanPort;"),
                "调度器不得 import 角色引擎的计划端口（B-05）");
        assertFalse(text.contains("import com.holzyn.actor.shared.port.ActionAdjudicationPort;"),
                "裁决执行也已收进世界侧派发服务，调度器不再需要该端口");
        assertFalse(text.contains("import com.holzyn.actor.shared.port.DecisionActivationPort;"),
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
        assertTrue(filesMentioning(runtime, "import com.holzyn.actor.shared.port.ActionExecutionPort;").isEmpty(),
                "容器里不得能扫到 CE 执行端口");
    }

    // ==================== 辅助 ====================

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
