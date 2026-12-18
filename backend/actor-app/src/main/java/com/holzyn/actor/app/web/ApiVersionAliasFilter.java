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

package com.holzyn.actor.app.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpServletResponseWrapper;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Public API version alias mapping /api/v1/** to the internal /api/** (blueprint section 4.2).
 *
 * The @RequestMapping annotations of the seventy controllers are left untouched, because changing
 * paths would break the acceptance criterion that the /actuator/mappings snapshot diff stays empty
 * (L3-2) and would require updating every frontend call site. The alias exposes /api/v1 externally
 * with no internal change, and a rollback only has to delete this bean.
 *
 * A request wrapper is used instead of a forward, because forward changes the ERROR and ASYNC
 * semantics of DispatcherServlet and adds a layer of buffering risk for SSE. The wrapper only makes
 * the Spring MVC HandlerMapping read a different URI, so matching behaves exactly as a direct call to
 * /api/** and the mapping table does not change by a single byte.
 *
 * SSE is unaffected because the filter runs once per REQUEST dispatch, the default semantics of
 * OncePerRequestFilter, and an ASYNC redispatch is not filtered again. The AsyncContext holds this
 * wrapper and its path information stays available. The filter neither reads nor writes the response
 * beyond that wrapping.
 *
 * Scope: only contextPath + /api/v1 matches; /api/**, /actuator/**, /uploads/**, and static resources
 * pass through. On the response side only the Location header is rewritten, for redirect and
 * resource-creation responses, and no custom header is added, so the existing frontend unwrapping and
 * contract snapshots are not polluted.
 */
@Component
public class ApiVersionAliasFilter extends OncePerRequestFilter {

    /** Public version prefix without a trailing slash. */
    public static final String VERSION_PREFIX = "/api/v1";

    /** Internal real prefix. */
    static final String INTERNAL_PREFIX = "/api";

    private static final String LOCATION_HEADER = "Location";

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !isVersionedPath(pathWithinApplication(request));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String internalPath = toInternalPath(pathWithinApplication(request));
        filterChain.doFilter(new VersionedRequest(request, internalPath), new VersionedResponse(response));
    }

    /**
     * Reports whether the path carries the version prefix.
     */
    public static boolean isVersionedPath(String path) {
        return path != null && (VERSION_PREFIX.equals(path) || path.startsWith(VERSION_PREFIX + "/"));
    }

    /**
     * Rewrites /api/v1/x back to /api/x.
     */
    public static String toInternalPath(String versionedPath) {
        return INTERNAL_PREFIX + versionedPath.substring(VERSION_PREFIX.length());
    }

    /**
     * Returns the path within the application, with the context path removed.
     */
    static String pathWithinApplication(HttpServletRequest request) {
        String uri = request.getRequestURI();
        if (uri == null) {
            return "";
        }
        String contextPath = request.getContextPath();
        if (contextPath != null && !contextPath.isEmpty() && uri.startsWith(contextPath)) {
            return uri.substring(contextPath.length());
        }
        return uri;
    }

    /**
     * Rewrites an internal Location header into the public versioned form.
     *
     * Only relative targets starting with /api/ are handled. Absolute targets such as http://... are
     * left alone, because they usually point at an external service and rewriting them would
     * introduce errors.
     */
    public static String toVersionedLocation(String location) {
        if (location != null && location.startsWith(INTERNAL_PREFIX + "/")) {
            return VERSION_PREFIX + location.substring(INTERNAL_PREFIX.length());
        }
        return location;
    }

    /** Request wrapper that changes only the path accessors. */
    private static final class VersionedRequest extends HttpServletRequestWrapper {

        private final String internalPath;

        private final String contextPath;

        VersionedRequest(HttpServletRequest request, String internalPath) {
            super(request);
            this.internalPath = internalPath;
            this.contextPath = request.getContextPath() == null ? "" : request.getContextPath();
        }

        @Override
        public String getRequestURI() {
            return contextPath + internalPath;
        }

        @Override
        public String getServletPath() {
            return internalPath;
        }

        @Override
        public String getPathInfo() {
            return null;
        }

        @Override
        public StringBuffer getRequestURL() {
            StringBuffer url = new StringBuffer();
            url.append(getScheme()).append("://").append(getServerName());
            int port = getServerPort();
            boolean defaultPort = ("http".equals(getScheme()) && port == 80)
                    || ("https".equals(getScheme()) && port == 443);
            if (!defaultPort) {
                url.append(':').append(port);
            }
            url.append(getRequestURI());
            return url;
        }
    }

    /** Response wrapper that rewrites only the Location header. */
    private static final class VersionedResponse extends HttpServletResponseWrapper {

        VersionedResponse(HttpServletResponse response) {
            super(response);
        }

        @Override
        public void sendRedirect(String location) throws IOException {
            super.sendRedirect(toVersionedLocation(location));
        }

        @Override
        public void setHeader(String name, String value) {
            super.setHeader(name, LOCATION_HEADER.equalsIgnoreCase(name) ? toVersionedLocation(value) : value);
        }

        @Override
        public void addHeader(String name, String value) {
            super.addHeader(name, LOCATION_HEADER.equalsIgnoreCase(name) ? toVersionedLocation(value) : value);
        }
    }
}
