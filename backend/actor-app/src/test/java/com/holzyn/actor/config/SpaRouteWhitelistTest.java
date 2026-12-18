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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Route allow list guard: every top level route that has a page must be forwarded by the single page application
 * controller.
 *
 * The guard is needed because the history mode of the router is covered by the development server fallback, so any
 * route opens while developing, and only the packaged jar exposes the problem: a direct visit to or a refresh of an
 * unregistered URL returns a 404 JSON response. Such a defect is invisible during development, and adding a route
 * looks entirely unrelated to changing a backend allow list, which makes it exactly the kind of coupling that is
 * forgotten.
 *
 * Coverage is decided by the literal path set of the mapping annotation on the forwarding method: a route counts as
 * covered when the same path exists, or when a wildcard entry for its prefix exists and the path starts with that
 * prefix.
 *
 * Only top level routes that have a component are checked. Pure redirect routes are not registered, since they only
 * return 404 when an old address is visited directly and they are historical convergence items anyway; including them
 * would inflate the allow list with a set of paths that immediately bounce away.
 *
 * The class belongs to the cross-module governance guards of the config test module.
 */
class SpaRouteWhitelistTest {

    /** Definition file of the front-end routes; the surefire working directory is the backend artifact. */
    private static final Path ROUTER_FILE = Path.of("../frontend/src/shared/router/index.js");

    /** Source of the single page application fallback controller. */
    private static final Path SPA_CONTROLLER =
            Path.of("actor-app/src/main/java/com/holzyn/actor/app/common/SpaForwardController.java");

    /** Start of a top level route entry, either a bare opening brace or one that already carries a path. */
    private static final Pattern PATH_LITERAL = Pattern.compile("^ {2,4}(?:\\{\\s*)?path: '([^']+)'");

    /** Path literals of the mapping annotations in the controller, where a forward view name does not start with a slash and is therefore excluded by construction. */
    private static final Pattern MAPPING_LITERAL = Pattern.compile("\"(/[^\"]*)\"");

    /**
     * Entries that may exist in the allow list although the front end has no page route for them, listed explicitly
     * so that a reviewer can see why they are kept.
     *
     * The login and register routes remain forwarded so that historical direct URLs keep working now that
     * authentication is gone. The admin routes belong to a console that this repository does not implement. The
     * world list routes are predecessors of the archive selection screen and stay so that old bookmarks do not
     * return 404. The settings sub-routes are navigated inside the settings page, so the backend only needs the
     * prefix.
     */
    private static final Set<String> ALLOWED_EXTRA_MAPPINGS = Set.of(
            "/login", "/register", "/admin", "/admin/**",
            "/worlds", "/worlds/**", "/settings/**",
            // The debug front end is a separate application with hash routing, and both of its entry paths are
            // forwarded by the controller.
            "/debug", "/debug/");

    @Test
    @DisplayName("每个有页面的顶层前端路由都被 SPA 回退覆盖（否则刷新/收藏夹直达 404）")
    void everyTopLevelPageRouteIsForwarded() throws IOException {
        Set<String> pages = topLevelPageRoutes();
        assertTrue(pages.size() >= 6, "解析到的顶层页面路由过少（解析器可能失效）：" + pages);
        assertTrue(pages.contains("/world/:id") && pages.contains("/world/new"),
                "解析器必须能读到 /world/:id 与 /world/new：实际=" + pages);

        Set<String> mappings = forwardedMappings();
        List<String> missing = new ArrayList<>();
        for (String page : pages) {
            if (!covered(page, mappings)) {
                missing.add(page);
            }
        }
        assertTrue(missing.isEmpty(),
                "以下前端路由未被 SpaForwardController 转发（直连/刷新会 404）：" + missing + "\n现有转发清单：" + mappings);
    }

    @Test
    @DisplayName("旧 /project(s) 不再出现在转发清单里（设计 §3.13：只改对外词汇，旧路径不保留）")
    void legacyProjectMappingsAreGone() throws IOException {
        Set<String> mappings = forwardedMappings();
        assertFalse(mappings.contains("/project") || mappings.contains("/projects")
                        || mappings.stream().anyMatch(m -> m.startsWith("/project/")),
                "SpaForwardController 仍在转发旧路由：" + mappings);
    }

    @Test
    @DisplayName("转发清单里没有来历不明的条目（新增项必须同步登记到白名单说明）")
    void noUnknownExtraMappings() throws IOException {
        Set<String> pages = topLevelPageRoutes();
        List<String> unknown = new ArrayList<>();
        for (String m : forwardedMappings()) {
            if (coveredByPage(m, pages) || ALLOWED_EXTRA_MAPPINGS.contains(m)) {
                continue;
            }
            unknown.add(m);
        }
        assertTrue(unknown.isEmpty(),
                "以下转发条目既不对应前端页面，也不在 ALLOWED_EXTRA_MAPPINGS 里（清理或登记说明）：" + unknown);
    }

    /**
     * Parses the top level routes that own a component from the front-end route file.
     *
     * The result is the set of absolute path literals in declaration order.
     */
    private static Set<String> topLevelPageRoutes() throws IOException {
        assertTrue(Files.isRegularFile(ROUTER_FILE), "找不到前端路由文件：" + ROUTER_FILE.toAbsolutePath());
        String[] lines = Files.readString(ROUTER_FILE, StandardCharsets.UTF_8).split("\n", -1);
        Set<String> out = new LinkedHashSet<>();
        for (int i = 0; i < lines.length; i++) {
            Matcher m = PATH_LITERAL.matcher(lines[i]);
            if (!m.find()) {
                continue;
            }
            String path = m.group(1);
            if (!path.startsWith("/")) {
                continue; // Child routes use relative paths and need no backend forward.
            }
            if (blockHasComponent(lines, i)) {
                out.add(path);
            }
        }
        return out;
    }

    /** A component declared within the next few lines marks the route as owning a page, which is safe because route objects are short and never overlap. */
    private static boolean blockHasComponent(String[] lines, int from) {
        for (int i = from; i < Math.min(lines.length, from + 6); i++) {
            if (lines[i].contains("component:")) {
                return true;
            }
            // Stop at the next top level route entry, which means the current object has ended.
            if (i > from && PATH_LITERAL.matcher(lines[i]).find()) {
                return false;
            }
        }
        return false;
    }

    /** Parses the path literals of the mapping annotations in the forwarding controller. */
    private static Set<String> forwardedMappings() throws IOException {
        assertTrue(Files.isRegularFile(SPA_CONTROLLER), "找不到 SPA 控制器：" + SPA_CONTROLLER.toAbsolutePath());
        String src = Files.readString(SPA_CONTROLLER, StandardCharsets.UTF_8);
        Set<String> out = new LinkedHashSet<>();
        Matcher m = MAPPING_LITERAL.matcher(src);
        while (m.find()) {
            out.add(m.group(1));
        }
        return out;
    }

    /** Whether a page route is covered by the forwarding list. */
    private static boolean covered(String page, Set<String> mappings) {
        if (mappings.contains(page)) {
            return true;
        }
        for (String m : mappings) {
            if (!m.endsWith("/**")) {
                continue;
            }
            String prefix = m.substring(0, m.length() - 3);
            if (page.equals(prefix) || page.startsWith(prefix + "/")) {
                return true;
            }
        }
        return false;
    }

    /** Whether a forwarding entry derives from some page route, either exactly, through a wildcard prefix, or because it is itself the parent segment of a page. */
    private static boolean coveredByPage(String mapping, Set<String> pages) {
        if (pages.contains(mapping)) {
            return true;
        }
        if (mapping.endsWith("/**")) {
            String prefix = mapping.substring(0, mapping.length() - 3);
            return pages.stream().anyMatch(p -> p.equals(prefix) || p.startsWith(prefix + "/"));
        }
        // Parent segment forwarding: the parent path of a parameterised route must be registered separately, because
        // the parameterised entry does not accept the bare parent path.
        String base = mapping.endsWith("/") ? mapping : mapping + "/";
        return pages.stream().anyMatch(p -> p.startsWith(base));
    }
}
