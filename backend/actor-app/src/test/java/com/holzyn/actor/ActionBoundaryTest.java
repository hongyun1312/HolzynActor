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

import com.holzyn.actor.shared.port.ActionExecutionPort;
import com.holzyn.actor.shared.port.ActionPlanCommandPort;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 行为裁决的边界守卫（P4）：结论只能有一个写者、失败路径只能有一个出口、角色侧不能再写世界结论。
 *
 * <p><b>为什么需要它</b>：P4 修的 B-08 不是「一行写错了」，而是<b>两种装配下各有一条写路径</b>
 * （装效果服务时世界写、没装时角色写）。这种问题用行为测试守不住——两条路径各自的用例都绿，
 * 坏的是它们同时存在。所以这里改用三条结构性断言：</p>
 * <ol>
 *   <li><b>写点唯一</b>：{@code .recordVerdict(} 在整个 backend 的主源码里只出现在
 *       {@code ActionResolutionService}；{@code new ActionResolved(} 也只在它里面；</li>
 *   <li><b>形状收窄</b>：{@code ActionExecutionPort} 不再有 {@code executeWithVerdictById} /
 *       {@code markEffectFailed}，{@code ActionPlanCommandPort} 不再有 {@code recordEffects}，
 *       {@code ActionVerdictView} 已删除——「裁决结论以 JSON 跨边界」这条路在设计上被拆掉；</li>
 *   <li><b>方向正确</b>：失败事件（{@code source=adjudication}）只由世界侧发布；CE 主源码零
 *       {@code domain.world.adjudicate/effect} import；两个新端口各只有一个实现，且住在 owner 引擎。</li>
 * </ol>
 *
 * <p>与 {@code WorldViewEntryTest} / {@code TraceContextGuardTest} 同口径：扫源码、只看
 * {@code src/main}、并对「扫描器退化」自检。</p>
 */
class ActionBoundaryTest {

    /** 结论三列的唯一写点（调用形态：{@code xxx.recordVerdict(}）。 */
    private static final String VERDICT_WRITE = ".recordVerdict(";

    /** 结论对象的构造点。 */
    private static final String RESOLVED_CONSTRUCTION = "new ActionResolved(";

    /** 「未成」事件的发布形状（世界侧失败出口）。 */
    private static final String FAILURE_EVENT = "new WorldEventCommand(\"action\", \"adjudication\"";

    /** 角色引擎的五个业务构件（CE）。 */
    private static final List<String> CHARACTER_MODULES = List.of(
            "actor-module-agent", "actor-module-npc", "actor-module-growth",
            "actor-module-memory", "actor-module-dialogue");

    /** 世界侧裁决/效果包——CE 主源码不得 import（裁决是世界的判定）。 */
    private static final List<String> WORLD_DECISION_PACKAGES = List.of(
            "import com.holzyn.actor.domain.world.adjudicate.",
            "import com.holzyn.actor.domain.world.effect.");

    @Test
    @DisplayName("写点唯一：结论三列与结论对象只出现在世界的 ActionResolutionService")
    void conclusionIsWrittenInExactlyOnePlace() throws IOException {
        List<Path> sources = allMainSources();
        assertTrue(sources.size() > 500, "扫描面异常：" + sources.size());

        List<String> writers = filesMentioning(sources, VERDICT_WRITE);
        assertEquals(1, writers.size(), "裁决结论只允许一个写者，实际：" + writers);
        assertTrue(writers.get(0).endsWith("ActionResolutionService.java"),
                "结论写者必须是世界的 ActionResolutionService，实际：" + writers.get(0));

        List<String> builders = filesMentioning(sources, RESOLVED_CONSTRUCTION);
        assertEquals(1, builders.size(), "ActionResolved 只允许一个构造点，实际：" + builders);
        assertTrue(builders.get(0).endsWith("ActionResolutionService.java"),
                "结论对象必须由世界的结论出口构造，实际：" + builders.get(0));
    }

    @Test
    @DisplayName("失败出口唯一：「未成」事件只在世界侧发布")
    void failureEventIsPublishedFromWorldOnly() throws IOException {
        List<String> publishers = filesMentioning(allMainSources(), FAILURE_EVENT);
        assertEquals(1, publishers.size(), "「未成」事件只允许一个发布点，实际：" + publishers);
        assertTrue(publishers.get(0).endsWith("ActionResolutionService.java"),
                "「未成」事件必须由世界的结论出口发布，实际：" + publishers.get(0));
    }

    @Test
    @DisplayName("形状收窄：执行端口/计划写端口不再承载裁决结论，ActionVerdictView 已删除")
    void contractsNoLongerCarryVerdictJson() {
        List<String> executionMethods = methodNames(ActionExecutionPort.class);
        assertFalse(executionMethods.contains("executeWithVerdictById"),
                "ActionExecutionPort 不得再承载裁决结论（P4 收窄），实际：" + executionMethods);
        assertFalse(executionMethods.contains("markEffectFailed"),
                "ActionExecutionPort 不得再替世界写 EFFECT_FAILED（P4 收窄），实际：" + executionMethods);
        assertTrue(executionMethods.contains("executeById"), "执行本体入口必须还在");

        List<String> planMethods = methodNames(ActionPlanCommandPort.class);
        assertFalse(planMethods.contains("recordEffects"),
                "effects_json 必须随 recordVerdict 一次写（否则会出现两个效果写动词），实际：" + planMethods);
        assertTrue(planMethods.contains("recordVerdict"), "结论三列入口必须还在");

        assertThrows(ClassNotFoundException.class,
                () -> Class.forName("com.holzyn.actor.shared.dto.ActionVerdictView"),
                "ActionVerdictView（裁决 JSON 过边界）必须已删除");
    }

    @Test
    @DisplayName("角色侧不再写结论：AgentActionService 无 executeWithVerdict* 方法")
    void agentActionServiceDoesNotWriteConclusions() throws Exception {
        Class<?> service = Class.forName("com.holzyn.actor.domain.agent.action.service.AgentActionService");
        List<String> methods = Arrays.stream(service.getMethods()).map(Method::getName).toList();
        assertFalse(methods.stream().anyMatch(name -> name.startsWith("executeWithVerdict")),
                "角色侧不得再有携带结论的执行入口（P4 归位到世界），实际：" + methods);
        assertFalse(methods.contains("markEffectFailed"),
                "角色侧不得再替世界收口效果失败，实际：" + methods);
    }

    @Test
    @DisplayName("新端口各只有一个实现，且住在 owner 引擎（P165=agent / P166=item）")
    void newPortsHaveSingleImplementationsInOwningEngines() throws IOException {
        Path backend = BackendPaths.backendRoot();

        List<String> resolutionImpls = filesMentioning(
                mainSourcesOf(List.of("actor-module-agent")), "implements ActionResolutionPort");
        assertEquals(1, resolutionImpls.size(), "ActionResolutionPort 只允许一个实现，实际：" + resolutionImpls);
        assertTrue(resolutionImpls.get(0).endsWith("ActionResolutionPortAdapter.java"),
                "实现必须是 agent 的端口适配器，实际：" + resolutionImpls.get(0));

        List<String> ledgerImpls = filesMentioning(
                mainSourcesOf(List.of("actor-module-item")), "implements ResourceLedgerPort");
        assertEquals(1, ledgerImpls.size(), "ResourceLedgerPort 只允许一个实现，实际：" + ledgerImpls);
        assertTrue(ledgerImpls.get(0).endsWith("ResourceLedgerPortAdapter.java"),
                "实现必须是 item 的端口适配器，实际：" + ledgerImpls.get(0));
        assertTrue(Files.isDirectory(backend), "backend 根目录必须可见");
    }

    @Test
    @DisplayName("方向正确：CE 主源码 0 处 import 世界的裁决/效果包")
    void characterEnginesDoNotImportWorldAdjudication() throws IOException {
        List<String> violations = new ArrayList<>();
        for (Path file : mainSourcesOf(CHARACTER_MODULES)) {
            String text = Files.readString(file);
            for (String pkg : WORLD_DECISION_PACKAGES) {
                if (text.contains(pkg)) {
                    violations.add(file.getFileName() + " → " + pkg);
                }
            }
        }
        assertTrue(violations.isEmpty(), "角色引擎不得 import 世界的裁决/效果实现（只经 shared.port）：" + violations);
    }

    @Test
    @DisplayName("扫描器自检：三条写点线索都能在 world 里命中，CE 侧一条都没有")
    void scannerIsNotDegenerate() throws IOException {
        List<Path> world = mainSourcesOf(List.of("actor-module-world"));
        assertFalse(world.isEmpty(), "扫描面不能为空");
        assertFalse(filesMentioning(world, VERDICT_WRITE).isEmpty(), "world 里必须能扫到结论写点");
        assertFalse(filesMentioning(world, RESOLVED_CONSTRUCTION).isEmpty(), "world 里必须能扫到结论构造点");

        List<Path> character = mainSourcesOf(CHARACTER_MODULES);
        assertFalse(character.isEmpty(), "扫描面不能为空");
        assertTrue(filesMentioning(character, VERDICT_WRITE).isEmpty(), "CE 侧不得出现结论写点");
        assertTrue(filesMentioning(character, FAILURE_EVENT).isEmpty(), "CE 侧不得出现「未成」事件发布点");
    }

    // ==================== 辅助 ====================

    private static List<String> methodNames(Class<?> type) {
        return Arrays.stream(type.getMethods()).map(Method::getName).toList();
    }

    private static List<Path> mainSourcesOf(List<String> modules) throws IOException {
        Path backend = BackendPaths.backendRoot();
        List<Path> files = new ArrayList<>();
        for (String module : modules) {
            Path root = backend.resolve(module).resolve("src").resolve("main").resolve("java");
            if (!Files.isDirectory(root)) {
                continue;
            }
            try (Stream<Path> walk = Files.walk(root)) {
                walk.filter(p -> p.toString().endsWith(".java")).forEach(files::add);
            }
        }
        return files;
    }

    private static List<Path> allMainSources() throws IOException {
        Path backend = BackendPaths.backendRoot();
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
        Path backend = BackendPaths.backendRoot();
        List<String> hits = new ArrayList<>();
        for (Path file : sources) {
            if (Files.readString(file).contains(needle)) {
                hits.add(backend.relativize(file).toString());
            }
        }
        return hits;
    }
}
