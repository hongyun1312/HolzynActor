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

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * SPA routing fallback controller.
 *
 * Forwards every frontend Vue Router path that is not an API request to index.html, so that
 * history mode survives a page refresh or a direct URL hit instead of returning 404.
 *
 * Spring Boot maps only the files that exist under static and does not fall unknown paths back
 * to index.html, so this controller intercepts the frontend routes and forwards them
 * explicitly.
 *
 * Nothing else is affected: /api/** is served by its own controllers, and static assets such as
 * JS, CSS, and images are matched first by the default ResourceHandler.
 *
 * Routes of the actor application: /login for the OIDC login entry, /register for the
 * registration page, /worlds for the save list, /world/** for in-world pages, and /admin/** for
 * the admin console.
 */
@Controller
public class SpaForwardController {

    /**
     * Frontend SPA route fallback mapping /login, /register, /worlds, /world, /world/**,
     * /admin, /admin/**, /settings, /settings/**, /account, /onboarding, /tutorial, /dev,
     * and /dev/** to index.html.
     *
     * Since V1.1.2-beta.1 the /project(s) tree was renamed to /world(s), where a world is a
     * save. The old paths are no longer forwarded, because the frontend has no /project route
     * and forwarding them would land a stale bookmark on an empty page without reporting
     * anything.
     *
     * Login and registration were removed together with the loginless mode but keep their
     * forwards for historical direct URLs. /settings hosts the four global settings pages,
     * /tutorial hosts the onboarding tutorial introduced by layout restructuring batch 3 as a
     * global page, and /dev hosts the developer mode console introduced in the first batch as
     * an independent route tree with its own desktop window, so deep links and refreshes must
     * resolve directly.
     *
     * Maintenance note: a new top-level frontend route, such as /tutorial or /dev, must be
     * registered here as well. Otherwise a direct hit on that URL, whether by refresh, by
     * bookmark, or by external link, returns a 404 JSON body. Vite history fallback hides the
     * problem in development, and it surfaces only in the production jar.
     */
    @GetMapping({"/login", "/register", "/worlds", "/worlds/**", "/world", "/world/**", "/admin", "/admin/**",
            "/settings", "/settings/**", "/account", "/onboarding", "/tutorial", "/dev", "/dev/**"})
    public String forwardPortal() {
        return "forward:/index.html";
    }

    /**
     * Debug frontend entry (the standalone debug-frontend application): /debug and /debug/ are
     * forwarded to static/debug/index.html.
     *
     * The debug frontend uses hash routing such as #/overview, so in-page navigation never
     * reaches the backend and only the two entry paths, with and without the trailing slash,
     * need forwarding. Resources such as /debug/assets/... are served directly by the default
     * ResourceHandler and never enter this controller.
     */
    @GetMapping({"/debug", "/debug/"})
    public String forwardDebug() {
        return "forward:/debug/index.html";
    }

    /**
     * Home page and the remaining unknown frontend routes fall back to index.html.
     */
    @GetMapping({"/"})
    public String forwardHome() {
        return "forward:/index.html";
    }
}
