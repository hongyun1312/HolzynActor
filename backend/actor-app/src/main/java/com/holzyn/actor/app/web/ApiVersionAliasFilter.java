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
 * 对外 API 版本别名：{@code /api/v1/**} → 内部 {@code /api/**}（R6-A2，施工图 §4.2）。
 *
 * <p><b>为什么不改 70 个 Controller 的 {@code @RequestMapping}</b>：改路径会同时破坏
 * 「{@code /actuator/mappings} 快照 diff 为空」这条验收（L3-2），并且要同步前端所有调用点。
 * 别名方案对外提供 {@code /api/v1}、对内零改动，回退只需删掉这个 Bean。</p>
 *
 * <p><b>为什么用请求包装而不是 {@code forward}</b>：{@code forward} 会改
 * {@code DispatcherServlet} 的 ERROR/ASYNC 语义，并在 SSE 场景多一层缓冲风险。
 * 包装器只是让 Spring MVC 的 {@code HandlerMapping} 读到另一个 URI——匹配逻辑与直接
 * 访问 {@code /api/**} 完全一致，映射表一个字节都不变。</p>
 *
 * <p><b>SSE 为什么不会被它破坏</b>：本过滤器只在 REQUEST 派发时执行一次
 * （{@link OncePerRequestFilter} 的默认语义），ASYNC 回派不重复过滤；{@code AsyncContext}
 * 里保存的就是这个包装器，路径信息仍然可用。过滤器不对响应做任何包装之外的读/写。</p>
 *
 * <p><b>边界</b>：只匹配 {@code contextPath + /api/v1}；{@code /api/**}、{@code /actuator/**}、
 * {@code /uploads/**} 与静态资源一律放行。响应侧只改写 {@code Location} 头（重定向/创建资源场景），
 * 不新增任何自定义响应头，避免污染既有前端解包与契约快照。</p>
 */
@Component
public class ApiVersionAliasFilter extends OncePerRequestFilter {

    /** 对外版本前缀（不带尾斜杠）。 */
    public static final String VERSION_PREFIX = "/api/v1";

    /** 内部真实前缀。 */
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
     * 是否命中版本前缀。
     *
     * @param path 应用内路径（不含 contextPath）
     * @return true 表示需要别名
     */
    public static boolean isVersionedPath(String path) {
        return path != null && (VERSION_PREFIX.equals(path) || path.startsWith(VERSION_PREFIX + "/"));
    }

    /**
     * 把 {@code /api/v1/x} 还原为 {@code /api/x}。
     *
     * @param versionedPath 版本化路径
     * @return 内部路径
     */
    public static String toInternalPath(String versionedPath) {
        return INTERNAL_PREFIX + versionedPath.substring(VERSION_PREFIX.length());
    }

    /**
     * 取应用内路径（去掉 contextPath）。
     *
     * @param request 请求
     * @return 应用内路径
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
     * 把内部 {@code Location} 改写成对外版本化形式。
     *
     * <p>只处理以 {@code /api/} 开头的相对地址；绝对地址（{@code http://...}）不动——
     * 那通常指向外部服务，改写反而制造错误。</p>
     *
     * @param location 原始 Location
     * @return 改写后的 Location
     */
    public static String toVersionedLocation(String location) {
        if (location != null && location.startsWith(INTERNAL_PREFIX + "/")) {
            return VERSION_PREFIX + location.substring(INTERNAL_PREFIX.length());
        }
        return location;
    }

    /** 只改路径读口的请求包装器。 */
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

    /** 只改写 {@code Location} 的响应包装器。 */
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
