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

package com.holzyn.actor.app.runtime;

import com.holzyn.actor.runtime.config.RuntimeProperties;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Set;

/**
 * {@code /actuator/modules} 与 {@code /actuator/engines} 的回环访问限制（R4a；P1 扩到 engines）。
 *
 * <p><b>为什么需要这层过滤</b>：本服务从未配置 {@code server.address}，默认监听所有网卡。
 * {@code /actuator/modules} 会把端口名、Bean 名、模块包名摊开；{@code /actuator/engines}
 * 虽然只返回模块归属与计数，但仍属于内部结构——不该对局域网敞开。要么改监听地址
 * （会破坏桌面端与既有部署），要么在端点入口做限制，这里取后者。</p>
 *
 * <p><b>为什么不是 {@code EndpointFilter}</b>：施工图原本写的是 Spring Boot 的
 * {@code EndpointFilter.InvocationContext}，但 <b>Boot 4.1 已移除请求级过滤 API</b>——
 * 现在 {@code org.springframework.boot.actuate.endpoint.EndpointFilter} 只剩发现期
 * {@code match(ExposableEndpoint)}，拿不到 {@code HttpServletRequest}。
 * 因此改用装配点（{@code actor-app}）的 servlet 过滤器：容器不引入 Web 依赖，
 * 限制放在「装配点负责运行环境」的职责里，比让容器依赖整个 web 栈更干净。</p>
 *
 * <p><b>为什么拒绝时返回 404 而不是 403</b>：403 等于确认「这个端点存在，只是你没权限」，
 * 反而暴露了信息面；404 与「路径根本不存在」不可区分，符合「不确认敏感资源存在」的默认姿势。</p>
 *
 * <p><b>为什么不看 {@code X-Forwarded-For}</b>：该头可伪造。只有 {@code getRemoteAddr()}
 * 是 TCP 层事实；将来若真上反向代理，应改由代理侧限制，而不是信任一个能随便写的头。</p>
 */
@Component
public class ActuatorAccessFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(ActuatorAccessFilter.class);

    /** 受保护端点的路径前缀（health 必须保持对监控系统可见；诊断端点只允许回环）。 */
    static final Set<String> PROTECTED_PATHS = Set.of("/actuator/modules", "/actuator/engines");

    /** 回环地址的三种规范写法（IPv4 / IPv6 压缩 / IPv6 全写）。 */
    private static final Set<String> LOOPBACK_ADDRESSES = Set.of("127.0.0.1", "::1", "0:0:0:0:0:0:0:1");

    /** 本地回环的 IPv4 段前缀（127.0.0.0/8 全是本机）。 */
    private static final String LOOPBACK_V4_PREFIX = "127.";

    private final RuntimeProperties properties;

    /**
     * 构造器注入（R03：禁止字段注入）。
     *
     * @param properties 容器配置（读 {@code endpoint-allow-remote}）
     */
    public ActuatorAccessFilter(RuntimeProperties properties) {
        this.properties = properties;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        if (!properties.isEndpointAllowRemote() && isProtected(request) && !isLoopback(request.getRemoteAddr())) {
            log.warn("[actuator] 拒绝非回环访问 {}（remoteAddr={}；如需放开设 "
                    + "holzyn.actor.runtime.endpoint-allow-remote=true）", request.getRequestURI(),
                    request.getRemoteAddr());
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        filterChain.doFilter(request, response);
    }

    /**
     * 路径是否命中受保护端点（允许带查询串与尾斜杠）。
     *
     * @param request 请求
     * @return true 表示需要做回环校验
     */
    static boolean isProtected(HttpServletRequest request) {
        String uri = request.getRequestURI();
        if (uri == null) {
            return false;
        }
        String contextPath = request.getContextPath();
        String path = contextPath == null || contextPath.isEmpty() ? uri : uri.substring(contextPath.length());
        for (String protectedPath : PROTECTED_PATHS) {
            if (path.equals(protectedPath) || path.startsWith(protectedPath + "/")) {
                return true;
            }
        }
        return false;
    }

    /**
     * 是否为回环地址。
     *
     * <p>只做字符串判断、不做 DNS 反解：{@code InetAddress.getByName} 会触发解析，
     * 在容器里既慢又可能被恶意主机名拖住。</p>
     *
     * @param remoteAddr {@code request.getRemoteAddr()} 的原始值
     * @return true 表示来自本机
     */
    static boolean isLoopback(String remoteAddr) {
        if (remoteAddr == null || remoteAddr.isBlank()) {
            return false;
        }
        String address = remoteAddr.trim();
        return LOOPBACK_ADDRESSES.contains(address) || address.startsWith(LOOPBACK_V4_PREFIX);
    }
}
