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
 * P3 guard: the world view has exactly one consumer and one implementation, and the character engine never
 * reads the world persistence layer directly.
 *
 * Source scanning is needed because a single entry point is not a conclusion that survives a one-off move.
 * As long as WorldViewPort can still be injected into a second class, the next change will open another
 * path that casually reads the world beside perception, and the core criteria of P3, the same view within a
 * tick and no leakage across ticks, will fail unnoticed. The approach matches TraceContextGuardTest: scan
 * the sources, distinguish src/main from src/test, and fail outright when the scanner degenerates to
 * finding zero files.
 *
 * The no-direct-read of the world repository and entities is listed separately because the module boundary
 * guard already proves that character engine artifacts cannot compile against world classes, but that guard
 * reads the POM dependency graph while this one reads the sources themselves. It is also the evidence for
 * the no direct world repository access row of the P3 acceptance table, and it does not depend on anyone
 * regenerating the dependency graph.
 */
class WorldViewEntryTest {

    /** Fully qualified name of the world view contract, matched in both imports and fully qualified usage. */
    private static final String WORLD_VIEW_CONTRACT = "com.holzyn.actor.shared.port.world.WorldViewPort";

    /** View implementation declaration, the criterion for implementation uniqueness. */
    private static final String WORLD_VIEW_IMPLEMENTS = "implements WorldViewPort";

    /** View snapshot construction site, the criterion for assembly uniqueness. */
    private static final String WORLD_VIEW_CONSTRUCTION = "new WorldViewSnapshot(";

    /** The two files allowed to reference the world view contract: perception reads content, decision trace reads the version only. */
    private static final List<String> ALLOWED_CONSUMERS = List.of(
            "PerceptionService.java", "DecisionService.java");

    /** Ways of reading the content fields of the view: only perception may read them, while the decision trace reads the version and never the content. */
    private static final List<String> CONTENT_READERS = List.of(
            ".environmentSegment()", ".macroSegment()", ".livelihoodSegment()");

    /** The five business artifacts of the character engine. */
    private static final List<String> CHARACTER_MODULES = List.of(
            "actor-module-agent", "actor-module-npc", "actor-module-growth",
            "actor-module-memory", "actor-module-dialogue");

    /** The artifact of the world engine. */
    private static final String WORLD_MODULE = "actor-module-world";

    /** World persistence packages, repositories and entities, which character engine sources must not reference. */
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
     * Collects the main sources of several artifacts.
     *
     * The argument lists the artifact directory names, and the result lists the source files, skipping a
     * directory that does not exist. An IOException is thrown when the traversal fails.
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
     * Collects the main sources of every artifact under backend, including the legacy src/main/java tree.
     *
     * The result is the list of source files. An IOException is thrown when the traversal fails.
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
     * Finds the files that mention a source fragment, looking only at src/main.
     *
     * The arguments are the source files and the fragment to look for, and the result is the matching file
     * paths relative to backend. An IOException is thrown when a file cannot be read.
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
