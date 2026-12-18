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

package com.holzyn.actor.app.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Rename guard: the backend must no longer contain the old API prefix or the old front-end route prefix.
 *
 * Source scanning is needed rather than a manual review because the change replaced several hundred occurrences
 * mechanically, and a missed one does not fail the build: it returns 404 on a real request when no mapping exists,
 * or leads the user into an empty page when an old route survives.
 *
 * The allow list is explicit, because pinning it exactly is better than a fuzzy exemption. Three directive-like
 * phrases of the AI log and memory layers use a slash separated form that is not a route at all, and the legacy SQL
 * and documentation trees are exempt because the design documents must quote the old paths to explain what
 * changed.
 *
 * The equivalent scan of the front-end sources is part of this class as well: the old API prefix and the old route
 * prefix both have zero hits there, and only the module directory name is allowed, since the design keeps the Java
 * package names and the front-end directory names unchanged.
 *
 * The class belongs to the cross-module governance guards of the config test module.
 */
class ProjectRenameSweepTest {

    /** The old API prefix, which must have zero occurrences. */
    private static final String LEGACY_API_PREFIX = "/api/projects";

    /** The old front-end route prefix, which must have zero occurrences apart from the slash separated phrases. */
    private static final String LEGACY_ROUTE_PREFIX = "/project/";

    /** Allow list of slash separated phrases, which are log wording rather than routes. */
    private static final Pattern WORD_SLASH_WHITELIST =
            Pattern.compile("(scene|char|working|core|model)/project/");

    /**
     * Allow list of front-end module paths, since the feature directory name is a directory rather than a route.
     *
     * Only the external vocabulary changed, meaning the HTTP paths and the front-end routes, while the Java package
     * names and the front-end directory names keep their old names by design. An import of a component inside the
     * old module directory is therefore correct and must not be required to rename.
     */
    private static final Pattern MODULE_PATH_WHITELIST =
            Pattern.compile("features/project/");

    /** Allow list of the front-end route scan, covering both the log phrases and the module directory names, since neither is a route. */
    private static final Pattern FRONTEND_ROUTE_WHITELIST =
            Pattern.compile("(scene|char|working|core|model)/project/|features/project/");

    /** Root directory of the front-end sources; the surefire working directory is the backend artifact, so a relative path is used. */
    private static final Path FRONTEND_SRC = Path.of("../frontend/src");

    /**
     * File allow list for the two tests that deliberately contain the old prefix.
     *
     * This class has to define what the old prefix is in order to scan for it, and the forward controller test has
     * to assert that the old routes are gone, which is impossible without writing them down. The route allow list
     * test does the same, asserting that the old routes are absent from the forwarding list.
     *
     * No other exemption is granted, because a generous allow list degrades the scan into one that finds nothing.
     */
    private static final java.util.Set<String> SELF_WHITELIST =
            java.util.Set.of("ProjectRenameSweepTest.java", "SpaForwardControllerTest.java",
                    "SpaRouteWhitelistTest.java");

    @Test
    @DisplayName("后端源码里不得再出现 /api/projects（旧前缀已无映射，漏一处就是 404）")
    void backendHasNoLegacyApiPrefix() throws IOException {
        Map<String, List<String>> hits = scan(new Path[]{Path.of("src/main"), Path.of("src/test")},
                LEGACY_API_PREFIX, null);
        assertTrue(hits.isEmpty(), "以下文件仍在用旧 API 前缀 " + LEGACY_API_PREFIX + "：\n" + render(hits));
    }

    @Test
    @DisplayName("后端不得再出现旧前端路由 /project/（用户可见链接改指 /world/）")
    void backendHasNoLegacyFrontendRoute() throws IOException {
        Map<String, List<String>> hits = scan(new Path[]{Path.of("src/main"), Path.of("src/test")},
                LEGACY_ROUTE_PREFIX, WORD_SLASH_WHITELIST);
        assertTrue(hits.isEmpty(), "以下文件仍在指向旧前端路由 " + LEGACY_ROUTE_PREFIX + "：\n" + render(hits));
    }

    @Test
    @DisplayName("前端源码里不得再出现 /api/projects（旧前缀已无映射，漏一处就是 404）")
    void frontendHasNoLegacyApiPrefix() throws IOException {
        assertTrue(Files.isDirectory(FRONTEND_SRC), "前端源码目录不存在（工作目录应为 backend）：" + FRONTEND_SRC.toAbsolutePath());
        Map<String, List<String>> hits = scan(new Path[]{FRONTEND_SRC}, LEGACY_API_PREFIX, null);
        assertTrue(hits.isEmpty(), "以下前端文件仍在用旧 API 前缀 " + LEGACY_API_PREFIX + "：\n" + render(hits));
    }

    @Test
    @DisplayName("前端不得再出现旧路由 /project/（features/project/ 是模块目录名，不是路由）")
    void frontendHasNoLegacyFrontendRoute() throws IOException {
        assertTrue(Files.isDirectory(FRONTEND_SRC), "前端源码目录不存在（工作目录应为 backend）：" + FRONTEND_SRC.toAbsolutePath());
        Map<String, List<String>> hits = scan(new Path[]{FRONTEND_SRC}, LEGACY_ROUTE_PREFIX, FRONTEND_ROUTE_WHITELIST);
        assertTrue(hits.isEmpty(), "以下前端文件仍在指向旧路由 " + LEGACY_ROUTE_PREFIX + "：\n" + render(hits));
    }

    @Test
    @DisplayName("模块目录名白名单有效：features/project/ 放行，存盘页路由仍被抓")
    void modulePathWhitelistIsTight() {
        assertTrue(MODULE_PATH_WHITELIST.matcher("import('@/features/project/ProjectLayout.vue')").find(),
                "模块目录名必须被放行（Java 包名/前端目录名保留旧名，见设计 §3.13）");
        assertTrue(!MODULE_PATH_WHITELIST.matcher("router.push('/project/5/sandbox')").find(),
                "模块目录名白名单不许放过真正的旧路由");
    }

    @Test
    @DisplayName("扫描器自身有效：白名单词组不会被误报，真路由会被抓到")
    void scannerSanity() {        Matcher whitelisted = WORD_SLASH_WHITELIST.matcher("scene/project/model 与 working/project/summary");
        assertTrue(whitelisted.find(), "白名单正则必须能匹配日志词组");
        assertTrue(!WORD_SLASH_WHITELIST.matcher("/project/5/characters").find(),
                "白名单不许放过真正的旧路由 /project/5/characters");
    }

    /**
     * Scans the text files under several directories.
     *
     * The arguments are the directories, which are skipped when missing, the literal to look for, and an optional
     * pattern that exempts a matching hit line. The result maps a file to its matching lines.
     */
    private static Map<String, List<String>> scan(Path[] roots, String needle, Pattern whitelist) throws IOException {
        Map<String, List<String>> hits = new LinkedHashMap<>();
        for (Path root : roots) {
            if (!Files.isDirectory(root)) {
                continue;
            }
            try (Stream<Path> files = Files.walk(root)) {
                for (Path p : files.filter(ProjectRenameSweepTest::isTextSource).toList()) {
                    if (SELF_WHITELIST.contains(p.getFileName().toString())) {
                        continue;
                    }
                    String text = Files.readString(p, StandardCharsets.UTF_8);
                    if (!text.contains(needle)) {
                        continue;
                    }
                    List<String> lines = new ArrayList<>();
                    String[] all = text.split("\n", -1);
                    for (int i = 0; i < all.length; i++) {
                        String line = all[i];
                        if (!line.contains(needle)) {
                            continue;
                        }
                        if (whitelist != null && whitelist.matcher(line).find()) {
                            continue;
                        }
                        lines.add((i + 1) + ": " + line.trim());
                    }
                    if (!lines.isEmpty()) {
                        hits.put(p.toString(), lines);
                    }
                }
            }
        }
        return hits;
    }

    /** Scans only sources and configuration, skipping binaries and build output. */
    private static boolean isTextSource(Path p) {
        String s = p.toString().replace('\\', '/');
        if (s.contains("/target/") || s.contains("/node_modules/") || s.contains("/dist/") || s.contains("/static/")) {
            return false;
        }
        return s.endsWith(".java") || s.endsWith(".yml") || s.endsWith(".yaml") || s.endsWith(".js")
                || s.endsWith(".vue") || s.endsWith(".ts") || s.endsWith(".json");
    }

    /** Renders a hit as file, line number, and content, so that a failure message points straight at the location. */
    private static String render(Map<String, List<String>> hits) {
        StringBuilder sb = new StringBuilder();
        hits.forEach((file, lines) -> {
            sb.append("  ").append(file).append('\n');
            for (String line : lines) {
                sb.append("    ").append(line).append('\n');
            }
        });
        return sb.toString();
    }
}
