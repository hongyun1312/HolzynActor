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

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.io.InputStream;
import java.util.regex.Pattern;

/**
 * Cache policy for the built frontend assets: the shell page is never cached and never answered
 * with 304, while hashed assets are cached for good.
 *
 * This has to be handled explicitly. The default Spring Boot static mapping
 * (classpath:/static/) writes no Cache-Control for index.html or for /assets/*.js, so browsers
 * fall back to heuristic caching on their own, typically reusing an entry for ten percent of
 * the time elapsed since Last-Modified, and they keep that decision alive with
 * If-Modified-Since and a 304. The consequence is that after an upgrade the Electron client or
 * the browser keeps running the old index.html and the old chunks from disk while the server
 * already serves new code. A measured case: after installing 1.1.3, which introduced
 * AI-suggested names from settings, the client cache still held index-B3Q7AWoa.js and
 * NewProjectView-D8gl_L1A.js from the previous version, so creative generation still produced
 * concatenated names and the frontend never called /api/worlds/meta-suggest.
 *
 * Two rules apply. Files under /assets/** and /debug/assets/** carry a build hash in the file
 * name, so a content change changes the URL, and they are served with max-age=31536000,
 * immutable. The shell, namely /, /index.html, /debug, /debug/, and every extension-less SPA
 * deep link such as /world/1/sandbox, is written directly from static/index.html by this filter
 * with no-store and never reaches ResourceHttpRequestHandler, which would answer 304; a 304
 * carries no body, and that is exactly how an installed upgrade kept showing the old interface.
 *
 * Paths left alone: /api/** including SSE streams, which set their own Cache-Control;
 * /uploads/** because users may replace a model or texture under the same name and those must
 * not be immutable; long-lived connections such as /ws; and static files with an extension,
 * because a missing file must return 404 rather than be swallowed by the shell page.
 *
 * Note that this filter only stops stale shell pages from being stored from now on. Entries
 * already sitting in a user's disk cache are purged by the version-change logic in
 * desktop/main.js (purgeStaleHttpCache).
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class StaticAssetCacheFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(StaticAssetCacheFilter.class);

    /** Hashed assets: immutable for one year. */
    private static final String IMMUTABLE = "public, max-age=31536000, immutable";

    /** Shell page: never stored, so the first load after an upgrade fetches the new shell. */
    private static final String NO_STORE = "no-store, no-cache, must-revalidate, max-age=0";

    /** Hashed static assets: /assets for the main frontend and /debug/assets for the debug frontend. */
    private static final Pattern HASHED_ASSET = Pattern.compile(
            "^/(?:debug/)?assets/[^/]+\\.(?:js|mjs|css|woff2?|ttf|eot|otf|png|jpe?g|gif|svg|webp|avif|ico|map|json|txt)$",
            Pattern.CASE_INSENSITIVE);

    /** Path prefixes excluded from this policy: APIs, uploaded assets, WebSocket, and monitoring. */
    private static final String[] SKIP_PREFIXES = {"/api/", "/uploads/", "/ws", "/actuator"};

    /** Main and debug shell pages; both ship inside the jar and change with every build. */
    private static final Resource MAIN_SHELL = new ClassPathResource("static/index.html");
    private static final Resource DEBUG_SHELL = new ClassPathResource("static/debug/index.html");

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String method = request.getMethod();
        boolean readable = "GET".equals(method) || "HEAD".equals(method);
        if (!readable) {
            chain.doFilter(request, response);
            return;
        }
        String path = pathOf(request);
        if (path == null || isSkipped(path)) {
            chain.doFilter(request, response);
            return;
        }
        if (HASHED_ASSET.matcher(path).matches()) {
            response.setHeader("Cache-Control", IMMUTABLE);
            chain.doFilter(request, response);
            return;
        }
        // An ordinary static file with an extension, such as favicon.png, goes to the default
        // handler: a missing file must return 404 and must not be swallowed by the shell page.
        if (!isShellPath(path)) {
            chain.doFilter(request, response);
            return;
        }
        if (writeShell(path, "HEAD".equalsIgnoreCase(method), response)) {
            return;
        }
        chain.doFilter(request, response);
    }

    /**
     * Writes the shell page directly and sets the no-store headers.
     *
     * headOnly skips the body for HEAD requests. Returns true when the response has been
     * written and the caller must stop, or false when the shell resource is absent and default
     * handling should resume.
     */
    private boolean writeShell(String path, boolean headOnly, HttpServletResponse response) throws IOException {
        Resource shell = path.startsWith("/debug") ? DEBUG_SHELL : MAIN_SHELL;
        if (!shell.exists()) {
            log.warn("[静态缓存] 壳页资源缺失，退回默认处理器：{}", shell);
            return false;
        }
        byte[] body;
        try (InputStream in = shell.getInputStream()) {
            body = in.readAllBytes();
        }
        response.setStatus(HttpServletResponse.SC_OK);
        response.setContentType("text/html;charset=UTF-8");
        response.setHeader("Cache-Control", NO_STORE);
        response.setHeader("Pragma", "no-cache");
        response.setHeader("Expires", "0");
        response.setContentLength(body.length);
        if (!headOnly) {
            response.getOutputStream().write(body);
        }
        response.flushBuffer();
        if (log.isDebugEnabled()) {
            log.debug("[静态缓存] 壳页直出 no-store: {} ({} 字节)", path, body.length);
        }
        return true;
    }

    /** Returns the request path without the context path. */
    private String pathOf(HttpServletRequest request) {
        String uri = request.getRequestURI();
        if (uri == null || uri.isEmpty()) {
            return null;
        }
        String ctx = request.getContextPath();
        if (ctx != null && !ctx.isEmpty() && uri.startsWith(ctx)) {
            uri = uri.substring(ctx.length());
        }
        return uri.isEmpty() ? "/" : uri;
    }

    /** /api/**, /uploads/**, and similar decide their own cache semantics, so this filter stays out of them. */
    private boolean isSkipped(String path) {
        for (String prefix : SKIP_PREFIXES) {
            if (path.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Reports whether the path addresses the shell: /, /index.html, /debug, /debug/,
     * /debug/index.html, or any extension-less path, which covers SPA history deep links such as
     * /world/1/sandbox and /new-project.
     */
    private boolean isShellPath(String path) {
        if ("/".equals(path) || "/index.html".equals(path)
                || "/debug".equals(path) || "/debug/".equals(path) || "/debug/index.html".equals(path)) {
            return true;
        }
        String last = path.substring(path.lastIndexOf('/') + 1);
        return !last.contains(".");
    }
}
