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

package com.holzyn.actor.arch;

import com.holzyn.actor.runtime.engine.EngineCatalog;
import com.holzyn.actor.runtime.engine.EngineId;
import com.holzyn.actor.shared.contract.FrozenApi;
import com.holzyn.actor.shared.contract.MultiProvider;
import com.holzyn.actor.shared.spi.ActorModule;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * 引擎边界守卫（P1）：把「模块属于哪个引擎」「端口实现是否住在 owner 引擎」变成构建事实。
 *
 * <p><b>为什么现有 {@link ModuleBoundaryTest} 看不见问题</b>：它证明的是「构件之间零编译期
 * 依赖」，而 R3–R8 之后这条已经是 0 条。真正的问题是<b>行为所有权</b>：{@code WorldEngine}
 * 住在 {@code actor-module-agent}，但它只依赖 {@code shared} 契约，编译期完全合法——
 * import 守卫永远抓不到。本测试换一把尺子：从「端口 owner 引擎」与「实现类所在模块引擎」
 * 两侧比对，把倒置显性化。</p>
 *
 * <p><b>三类判定</b>：</p>
 * <ol>
 *   <li><b>覆盖</b>：所有 {@code @ActorModule} 必须在 {@link EngineCatalog} 中登记，且表里没有
 *       不存在的模块；</li>
 *   <li><b>硬规则</b>：端口 owner 必须是已知词（{@code EngineCatalog.engineOfOwner} 非空）、
 *       不同引擎的模块之间不得有编译期边；</li>
 *   <li><b>基线规则</b>：端口实现模块的引擎必须等于端口 owner 引擎；不一致的进
 *       {@code engine-boundary-baseline.txt}，只减不增。</li>
 * </ol>
 *
 * <p><b>为什么跳过 {@code com.holzyn.actor.app..}</b>：{@code app} 是唯一装配点，里面的
 * {@code *PortAdapter} 是过渡适配器（R7/R8 之后仍有 8 个白名单），它们本来就要跨构件接线；
 * 把它们算成引擎倒置会让基线永远清不干净。装配层由 {@link ModuleBoundaryTest} 的白名单管。</p>
 *
 * <p><b>为什么跳过 {@link MultiProvider}</b>：{@code WorldEventListener}/{@code FactDecayHook}
 * 按设计就是「N 个实现是常态」，实现方天然分布在各引擎；它们不是「服务提供方」，不能用
 * 单提供方规则量。</p>
 *
 * <p><b>重记基线</b>（只在评审通过的批次用；必须走 {@code -DargLine} 中转）：</p>
 * <pre>
 * mvn -o -f backend/pom.xml -pl actor-app -am test -Dtest=EngineBoundaryTest \
 *   -Dsurefire.failIfNoSpecifiedTests=false "-DargLine=-Darch.engine.record=true"
 * </pre>
 */
public class EngineBoundaryTest {

    /** 端口接口所在包。 */
    private static final String PORT_PREFIX = "com.holzyn.actor.shared.port.";

    /** 装配层前缀：过渡适配器不参与引擎归属判定。 */
    private static final String APP_PREFIX = "com.holzyn.actor.app.";

    /** 基线文件（相对 backend/ 工作目录）。 */
    private static final Path BASELINE = Paths.get("architecture", "engine-boundary-baseline.txt");

    /** 软违规缓存：只算一次（19 个 Universe 的导入成本不低）。 */
    private static volatile Set<String> softViolationsCache;

    @Test
    @DisplayName("覆盖：16 个 @ActorModule 全部登记，且归属表没有多余模块")
    void everyModuleIsRegisteredExactlyOnce() {
        Set<String> declared = new TreeSet<>();
        for (JavaClasses classes : ModuleBoundaryTest.Model.UNIVERSES.values()) {
            for (JavaClass javaClass : classes) {
                Optional<ActorModule> annotation = javaClass.tryGetAnnotationOfType(ActorModule.class);
                annotation.ifPresent(module -> declared.add(module.id()));
            }
        }
        assertEquals(16, declared.size(), "应扫描到 16 个 @ActorModule；实际 " + declared);
        assertEquals(EngineCatalog.moduleEngines().keySet(), declared,
                "EngineCatalog 的模块集合必须与 @ActorModule 声明完全一致（新增模块先登记）");
        for (String id : declared) {
            assertNotNull(EngineCatalog.engineOfModule(id), "模块未登记引擎归属：" + id);
        }
    }

    @Test
    @DisplayName("硬规则：所有 shared.port 的 owner 都是 EngineCatalog 已知词")
    void everyPortOwnerIsKnown() {
        JavaClasses shared = ModuleBoundaryTest.Model.UNIVERSES.get("shared");
        assertNotNull(shared, "缺少 shared 构件的 classpath 模型");
        List<String> unknown = new ArrayList<>();
        int ports = 0;
        for (JavaClass javaClass : shared) {
            if (!javaClass.getName().startsWith(PORT_PREFIX) || !javaClass.isInterface()) {
                continue;
            }
            ports++;
            FrozenApi frozen = javaClass.tryGetAnnotationOfType(FrozenApi.class).orElse(null);
            if (frozen == null) {
                unknown.add(javaClass.getSimpleName() + " 缺 @FrozenApi");
                continue;
            }
            if (EngineCatalog.engineOfOwner(frozen.owner()) == null) {
                unknown.add(javaClass.getSimpleName() + " owner=" + frozen.owner());
            }
        }
        assertTrue(ports > 100, "shared.port 接口数量异常：" + ports);
        assertTrue(unknown.isEmpty(), "存在未登记的端口 owner（先补 EngineCatalog.OWNER_ENGINES）：\n  "
                + String.join("\n  ", unknown));
    }

    @Test
    @DisplayName("硬规则：不同引擎的模块之间不得有编译期边")
    void moduleEdgesNeverCrossEngines() {
        List<String> violations = new ArrayList<>();
        for (ModuleBoundaryAnalyzer.Edge edge : ModuleBoundaryTest.Model.EDGES) {
            EngineId from = EngineCatalog.engineOfModule(edge.from());
            EngineId to = EngineCatalog.engineOfModule(edge.to());
            if (from != null && to != null && from != to) {
                violations.add(edge.key() + "（" + from + " → " + to + "）");
            }
        }
        assertTrue(violations.isEmpty(),
                "出现跨引擎编译期边（应只经 shared.port 调用）：\n  " + String.join("\n  ", violations));
    }

    @Test
    @DisplayName("基线：端口实现必须住在 owner 引擎；例外只减不增")
    void portImplementationsStayInOwningEngine() {
        Set<String> violations = softViolations();
        if (Boolean.getBoolean("arch.engine.record")) {
            writeBaseline(violations);
            return;
        }
        Set<String> baseline = readBaseline();
        assertEquals(baseline, violations,
                "引擎边界违规与基线不一致。\n"
                        + "新增违规必须修代码；确认为合法回调的，写进基线并说明理由。\n"
                        + "若本次确实清零/迁移，按类注释里的命令重记基线。\n"
                        + "当前违规：\n  " + String.join("\n  ", violations)
                        + "\n基线：\n  " + String.join("\n  ", baseline));
    }

    @Test
    @DisplayName("P2b：WorldEngine 不依赖任何 agent 实现（只经 shared.port）")
    void worldEngineDoesNotDependOnCeImplementations() {
        JavaClasses world = ModuleBoundaryTest.Model.UNIVERSES.get("world");
        assertNotNull(world, "缺少 world 构件的 classpath 模型");
        JavaClass worldEngine = world.get("com.holzyn.actor.domain.world.engine.WorldEngine");
        Set<String> ceTypes = Set.of("AgentRuntime", "PerceptionService", "BudgetGuard",
                "DecisionLedgerService", "DecisionRetryService");
        List<String> hits = new ArrayList<>();
        for (com.tngtech.archunit.core.domain.Dependency dependency
                : worldEngine.getDirectDependenciesFromSelf()) {
            String targetName = dependency.getTargetClass().getName();
            if (targetName.startsWith("com.holzyn.actor.domain.agent.")) {
                hits.add(dependency.getDescription());
            }
            if (ceTypes.contains(dependency.getTargetClass().getSimpleName())) {
                hits.add(dependency.getDescription());
            }
        }
        assertTrue(hits.isEmpty(),
                "WorldEngine 仍直连 agent 实现类（P2b 要求只经 shared.port）：\n  "
                        + String.join("\n  ", hits));
    }

    /**
     * 计算软违规：端口 owner 引擎 ≠ 实现类所在模块引擎。
     *
     * @return 排序后的违规集合
     */
    private static Set<String> softViolations() {
        Set<String> cached = softViolationsCache;
        if (cached != null) {
            return cached;
        }
        synchronized (EngineBoundaryTest.class) {
            if (softViolationsCache != null) {
                return softViolationsCache;
            }
            Set<String> violations = new TreeSet<>();
            for (JavaClasses classes : ModuleBoundaryTest.Model.UNIVERSES.values()) {
                for (JavaClass javaClass : classes) {
                    if (javaClass.isInterface() || javaClass.getName().startsWith(APP_PREFIX)) {
                        continue;
                    }
                    String artifact = ModuleBoundaryTest.Model.CLASS_INDEX.get(javaClass.getName());
                    if (artifact == null) {
                        continue;
                    }
                    EngineId implEngine = EngineCatalog.engineOfModule(artifact);
                    if (implEngine == null) {
                        // shared / support / runtime / app 等共享内核构件不是 @ActorModule，不参与
                        continue;
                    }
                    for (JavaClass iface : javaClass.getAllRawInterfaces()) {
                        if (!iface.getName().startsWith(PORT_PREFIX)) {
                            continue;
                        }
                        if (iface.tryGetAnnotationOfType(MultiProvider.class).isPresent()) {
                            continue;
                        }
                        FrozenApi frozen = iface.tryGetAnnotationOfType(FrozenApi.class).orElse(null);
                        if (frozen == null) {
                            continue;
                        }
                        EngineId ownerEngine = EngineCatalog.engineOfOwner(frozen.owner());
                        if (ownerEngine == null || ownerEngine == implEngine) {
                            continue;
                        }
                        String implName = javaClass.getSimpleName();
                        if (implName == null || implName.isBlank()) {
                            // 匿名实现（如 new CrowdProgressListener(){...}）没有 simpleName，用全名保证可定位
                            implName = javaClass.getName();
                        }
                        violations.add(iface.getSimpleName()
                                + " | owner=" + frozen.owner() + "(" + ownerEngine + ")"
                                + " | impl=" + implName
                                + "(" + artifact + "/" + implEngine + ")");
                    }
                }
            }
            softViolationsCache = Collections.unmodifiableSet(new TreeSet<>(violations));
            return softViolationsCache;
        }
    }

    /**
     * 读基线：忽略空行、整行注释与行尾 {@code # 理由}。
     *
     * @return 基线集合；文件不存在返回空集
     */
    private static Set<String> readBaseline() {
        if (!Files.exists(BASELINE)) {
            return Set.of();
        }
        try {
            Set<String> lines = new TreeSet<>();
            for (String line : Files.readAllLines(BASELINE, StandardCharsets.UTF_8)) {
                String trimmed = line.trim();
                if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                    continue;
                }
                int reasonAt = trimmed.indexOf(" # ");
                if (reasonAt > 0) {
                    trimmed = trimmed.substring(0, reasonAt).trim();
                }
                if (!trimmed.isEmpty()) {
                    lines.add(trimmed);
                }
            }
            return Set.copyOf(lines);
        } catch (IOException error) {
            throw new IllegalStateException("读取引擎边界基线失败：" + BASELINE, error);
        }
    }

    /**
     * 重记基线（只允许 {@code -Darch.engine.record=true} 触发）。
     *
     * <p>每条违规后面写一句理由：真实倒置与合法回调必须能一眼分开，否则基线会退化成
     * 「把所有红都记成绿」的垃圾桶。</p>
     *
     * @param violations 当前软违规
     */
    private static void writeBaseline(Set<String> violations) {
        try {
            if (BASELINE.getParent() != null) {
                Files.createDirectories(BASELINE.getParent());
            }
            List<String> lines = new ArrayList<>();
            lines.add("# 引擎边界已知例外（P1 建立；只减不增）");
            lines.add("# 口径：端口实现模块的引擎必须等于 @FrozenApi.owner 的引擎；例外必须写理由。");
            lines.add("# 格式：<port> | owner=<owner>(<engine>) | impl=<class>(<artifact>/<engine>) # <理由>");
            lines.add("# 重记：mvn -o -f backend/pom.xml -pl actor-app -am test -Dtest=EngineBoundaryTest \\");
            lines.add("#   -Dsurefire.failIfNoSpecifiedTests=false \"-DargLine=-Darch.engine.record=true\"");
            lines.add("# 说明：真实倒置应在对应阶段清零；合法回调/消费方端口保留并注明。");
            lines.add("");
            for (String violation : violations) {
                lines.add(violation + " # " + reasonOf(violation));
            }
            Files.writeString(BASELINE, String.join(System.lineSeparator(), lines) + System.lineSeparator(),
                    StandardCharsets.UTF_8);
        } catch (IOException error) {
            fail("写入引擎边界基线失败：" + BASELINE + "：" + error);
        }
    }

    /**
     * 给已知例外写理由（按端口名匹配；新增例外必须在这里补一条，否则写“待复核”）。
     *
     * @param violation 违规行
     *
     * @return 理由
     */
    private static String reasonOf(String violation) {
        if (violation.startsWith("WorldAdvancePort ")) {
            return "真实倒置：owner 已改 world，实现仍在 agent 的 WorldAdvancePortAdapter；P2 迁移";
        }
        if (violation.startsWith("CrowdProgressListener ")) {
            return "合法回调：project 在世界初始化中实现，npc 的居民生成流程调用";
        }
        if (violation.startsWith("EvolutionStream ")) {
            return "合法回调：world 的演化播放循环提供 SSE 出口，agent 的扮演流程调用";
        }
        if (violation.startsWith("PromptMetricsPort ")) {
            return "消费方端口：infra-ai 网关定义，agent 的 PromptMetricsService 实现";
        }
        if (violation.startsWith("PromptPrefixPort ")) {
            return "消费方端口：infra-ai 网关定义，agent 的 AiContextInjector 实现";
        }
        if (violation.startsWith("WorkflowProgress ")) {
            return "合法回调：worldgen 流水线传入日志转发器，project 的世界初始化调用";
        }
        return "待复核：新增例外必须在这里补理由";
    }
}
