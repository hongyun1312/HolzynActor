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

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * P3 守卫：世界视图只有一个消费方、一个实现方，且角色引擎不直读世界持久层。
 *
 * <p><b>为什么需要源码扫描</b>：「单一入口」不是一次搬迁就永久成立的结论——只要
 * {@code WorldViewPort} 还能被第二个类注入，下一个人就会在感知旁边再开一条「顺手读一下世界」的路，
 * 而 P3 的核心判据（同一 tick 同视图 / 跨 tick 不泄漏）会在无人察觉时失效。与
 * {@code TraceContextGuardTest} 同口径：扫源码、区分 {@code src/main} 与 {@code src/test}，
 * 并对「扫到 0 个文件」这类扫描器退化直接报错。</p>
 *
 * <p><b>为什么还要单列「不直读世界仓储/实体」</b>：构件边界（{@code ModuleBoundaryTest}）已经保证
 * CE 构件编译不到 world 的类，但那条守卫读的是 POM 依赖图；本条读的是源码本身——它同时是 P3 验收
 * 表里「无直读世界 Repository」这一行的证据，且不依赖任何人重跑依赖图。</p>
 */
class WorldViewEntryTest {

    /** 世界视图契约的全限定名（import 与 FQN 用法都命中）。 */
    private static final String WORLD_VIEW_CONTRACT = "com.holzyn.actor.shared.port.WorldViewPort";

    /** 视图实现声明（实现方唯一性判据）。 */
    private static final String WORLD_VIEW_IMPLEMENTS = "implements WorldViewPort";

    /** 视图快照构造点（组装方唯一性判据）。 */
    private static final String WORLD_VIEW_CONSTRUCTION = "new WorldViewSnapshot(";

    /** 允许引用世界视图契约的两个文件：感知（读内容）与决策 trace（只读版本）。 */
    private static final List<String> ALLOWED_CONSUMERS = List.of(
            "PerceptionService.java", "DecisionService.java");

    /** 视图内容字段的读法（只允许感知读；决策 trace 只读版本，不许顺手拿内容）。 */
    private static final List<String> CONTENT_READERS = List.of(
            ".environmentSegment()", ".macroSegment()", ".livelihoodSegment()");

    /** 角色引擎的五个业务构件（CE）。 */
    private static final List<String> CHARACTER_MODULES = List.of(
            "actor-module-agent", "actor-module-npc", "actor-module-growth",
            "actor-module-memory", "actor-module-dialogue");

    /** 世界引擎的构件（WE）。 */
    private static final String WORLD_MODULE = "actor-module-world";

    /** 世界持久层（仓储/实体）——CE 源码不得出现。 */
    private static final List<String> WORLD_PERSISTENCE_PACKAGES = List.of(
            "import com.holzyn.actor.domain.world.repository.",
            "import com.holzyn.actor.domain.world.entity.");

    @Test
    @DisplayName("消费方受限：CE 主源码只有感知（读内容）与决策 trace（只读版本）引用 WorldViewPort")
    void worldViewHasOnlyDecisionPathConsumers() throws IOException {
        List<Path> sources = mainSourcesOf(CHARACTER_MODULES);
        assertTrue(sources.size() > 400, "扫描器必须真的看到 CE 主源码（实际 " + sources.size() + " 个文件）");

        List<String> consumers = filesMentioning(sources, WORLD_VIEW_CONTRACT);

        assertEquals(ALLOWED_CONSUMERS.size(), consumers.size(),
                "世界视图只允许感知与决策 trace 两个引用点，实际：" + consumers);
        for (String consumer : consumers) {
            assertTrue(ALLOWED_CONSUMERS.stream().anyMatch(consumer::endsWith),
                    "出现未登记的消费方（世界视图不得被第三个类顺手注入）：" + consumer);
        }
    }

    @Test
    @DisplayName("内容消费方唯一：视图的环境/宏观/生计三段只允许感知读取")
    void worldViewContentHasSingleReader() throws IOException {
        List<Path> sources = mainSourcesOf(CHARACTER_MODULES);
        for (String reader : CONTENT_READERS) {
            List<String> hits = filesMentioning(sources, reader);
            assertEquals(1, hits.size(), "视图内容只允许感知读取（" + reader + "），实际：" + hits);
            assertTrue(hits.get(0).endsWith("PerceptionService.java"),
                    "视图内容的唯一读者必须是感知服务，实际：" + hits.get(0));
        }
    }

    @Test
    @DisplayName("实现方唯一：world 只有一个 WorldViewPort 实现、全局只有一个快照构造点")
    void worldViewHasExactlyOneProducer() throws IOException {
        List<Path> worldSources = mainSourcesOf(List.of(WORLD_MODULE));
        List<String> implementations = filesMentioning(worldSources, WORLD_VIEW_IMPLEMENTS);
        assertEquals(1, implementations.size(), "WorldViewPort 只允许一个实现，实际：" + implementations);
        assertTrue(implementations.get(0).endsWith("WorldViewPortAdapter.java"),
                "实现必须是 world 的端口适配器，实际：" + implementations.get(0));

        List<String> constructors = filesMentioning(allMainSources(), WORLD_VIEW_CONSTRUCTION);
        assertEquals(1, constructors.size(), "世界视图只允许一个组装点，实际：" + constructors);
        assertTrue(constructors.get(0).endsWith("WorldViewService.java"),
                "组装点必须是 world 的视图服务，实际：" + constructors.get(0));
    }

    @Test
    @DisplayName("无直读世界持久层：CE 主源码 0 处 import world 仓储/实体")
    void characterEnginesDoNotReadWorldPersistence() throws IOException {
        List<String> violations = new ArrayList<>();
        for (Path file : mainSourcesOf(CHARACTER_MODULES)) {
            String text = Files.readString(file);
            for (String pkg : WORLD_PERSISTENCE_PACKAGES) {
                if (text.contains(pkg)) {
                    violations.add(file.getFileName() + " → " + pkg);
                }
            }
        }
        assertTrue(violations.isEmpty(), "角色引擎不得直读世界持久层（P3 验收项）：" + violations);
    }

    @Test
    @DisplayName("扫描器自检：命中的是源码里的契约名，扫描面不是空的")
    void scannerIsNotDegenerate() throws IOException {
        List<Path> sources = mainSourcesOf(List.of("actor-module-agent"));
        assertFalse(sources.isEmpty(), "扫描面不能为空");

        Map<String, List<String>> hits = Map.of(
                "契约名", filesMentioning(sources, WORLD_VIEW_CONTRACT),
                "实现声明", filesMentioning(sources, WORLD_VIEW_IMPLEMENTS));

        assertEquals(2, hits.get("契约名").size(), "agent 里必须能扫到感知与决策 trace 两处引用");
        assertTrue(hits.get("实现声明").isEmpty(), "agent 侧不得出现 WorldViewPort 的实现声明");
    }

    /**
     * 收集若干构件的主源码文件。
     *
     * @param modules 构件目录名
     *
     * @return 源码文件列表（目录不存在则跳过）
     *
     * @throws IOException 遍历失败
     */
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

    /**
     * 收集 backend 下全部构件的主源码（含 legacy 的 {@code src/main/java}）。
     *
     * @return 源码文件列表
     *
     * @throws IOException 遍历失败
     */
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

    /**
     * 找出提到某段源码片段的文件（只看 {@code src/main}）。
     *
     * @param sources 源码文件
     *
     * @param needle 片段
     *
     * @return 命中的文件路径（相对 backend）
     *
     * @throws IOException 读文件失败
     */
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
