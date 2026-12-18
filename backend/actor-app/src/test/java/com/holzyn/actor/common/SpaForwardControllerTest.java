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

package com.holzyn.actor.app.common;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Test of the deep link forwarding allow list of the single page application.
 *
 * It pins the top level front-end routes that the forward controller must register.
 *
 * The test earns its place because the Vite history fallback hides the problem during development, and only the
 * production form inside the jar exposes it, where a direct visit to a route such as the tutorial page returns a
 * 404 JSON response; the layout refactor really hit this once. Reading the annotation by reflection pins the
 * agreement without starting a Spring context.
 */
class SpaForwardControllerTest {

    /** Reads the path list of the mapping annotation on the forward method. */
    private String[] portalPaths() throws Exception {
        Method m = SpaForwardController.class.getMethod("forwardPortal");
        return m.getAnnotation(org.springframework.web.bind.annotation.GetMapping.class).value();
    }

    /** Every existing top level front-end route must be on the allow list, since a missing one returns 404 on refresh. */
    @Test
    void portalWhitelistCoversTopLevelRoutes() throws Exception {
        String[] paths = portalPaths();
        for (String required : new String[]{
                "/login", "/register", "/worlds", "/worlds/**", "/world", "/world/**", "/admin", "/admin/**",
                "/settings", "/settings/**", "/account", "/onboarding", "/tutorial"}) {
            assertTrue(contains(paths, required), "SPA 白名单缺少顶层路由：" + required);
        }
    }

    /** After the rename the old project routes must be gone entirely, since keeping them only leads users to an empty page. */
    @Test
    void legacyProjectRoutesAreGone() throws Exception {
        String[] paths = portalPaths();
        for (String legacy : new String[]{"/project", "/project/**", "/projects", "/projects/**"}) {
            assertTrue(!contains(paths, legacy), "SPA 白名单仍保留旧路由：" + legacy);
        }
    }

    /** The returned view must be a forward to the index page, since a wrong prefix renders a literal string or returns 404. */
    @Test
    void portalForwardsToIndex() throws Exception {
        SpaForwardController controller = new SpaForwardController();
        assertEquals("forward:/index.html", controller.forwardPortal());
        assertEquals("forward:/debug/index.html", controller.forwardDebug());
        assertEquals("forward:/index.html", controller.forwardHome());
    }

    /** Both variants of the debug console entry must be registered, with and without the trailing slash. */
    @Test
    void debugEntryHasBothVariants() throws Exception {
        Method m = SpaForwardController.class.getMethod("forwardDebug");
        String[] paths = m.getAnnotation(org.springframework.web.bind.annotation.GetMapping.class).value();
        assertArrayEquals(new String[]{"/debug", "/debug/"}, paths);
    }

    /** Array containment check. */
    private boolean contains(String[] arr, String v) {
        for (String s : arr) {
            if (s.equals(v)) {
                return true;
            }
        }
        return false;
    }
}
