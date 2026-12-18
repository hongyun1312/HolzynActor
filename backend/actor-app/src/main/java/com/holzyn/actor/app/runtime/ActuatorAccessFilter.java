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
 * Restricts /actuator/modules and /actuator/engines to loopback access (extended to engines 
 * P1).
 *
 * The filter is needed because the service never configures server.address and therefore listens on
 * every network interface. /actuator/modules exposes port names, bean names, and module packages, and
 * /actuator/engines, although it returns only module ownership and counts, still reveals internal
 * structure that should not be open to the local network. The alternatives are changing the listen
 * address, which would break the desktop client and existing deployments, or restricting the
 * endpoints at their entry point; the latter is used here.
 *
 * This is a servlet filter at the assembly point, actor-app, rather than an EndpointFilter, because
 * the original plan named Spring Boot EndpointFilter.InvocationContext but Boot 4.1 removed the
 * request-level filtering API: org.springframework.boot.actuate.endpoint.EndpointFilter now exposes
 * only match(ExposableEndpoint) at discovery time and cannot reach the HttpServletRequest. Keeping the
 * restriction in the assembly point, whose responsibility is the runtime environment, is cleaner than
 * making the container depend on the whole web stack.
 *
 * Rejections return 404 rather than 403, because 403 confirms that the endpoint exists and only the
 * caller lacks permission, which leaks information, whereas 404 is indistinguishable from a path that
 * does not exist and matches the default posture of not confirming that a sensitive resource exists.
 *
 * X-Forwarded-For is ignored because the header is forgeable. Only getRemoteAddr() reflects a TCP-level
 * fact, and if a reverse proxy is ever introduced the restriction belongs on the proxy side rather than
 * in trust placed on a freely written header.
 */
@Component
public class ActuatorAccessFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(ActuatorAccessFilter.class);

    /** Path prefixes of the protected endpoints; health must stay visible to monitoring and only the diagnostic endpoints are loopback-only. */
    static final Set<String> PROTECTED_PATHS = Set.of("/actuator/modules", "/actuator/engines");

    /** The three canonical loopback spellings: IPv4, compressed IPv6, and expanded IPv6. */
    private static final Set<String> LOOPBACK_ADDRESSES = Set.of("127.0.0.1", "::1", "0:0:0:0:0:0:0:1");

    /** Prefix of the loopback IPv4 range, where all of 127.0.0.0/8 is local. */
    private static final String LOOPBACK_V4_PREFIX = "127.";

    private final RuntimeProperties properties;

    /**
     * Constructor injection, since R03 forbids field injection. The properties supply
     * endpoint-allow-remote.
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
     * Reports whether the path hits a protected endpoint, tolerating a query string and a trailing
     * slash.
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
     * Reports whether the address is a loopback address.
     *
     * The check compares strings and performs no DNS reverse lookup, because InetAddress.getByName
     * triggers resolution, which is slow in a container and can be stalled by a malicious host name.
     */
    static boolean isLoopback(String remoteAddr) {
        if (remoteAddr == null || remoteAddr.isBlank()) {
            return false;
        }
        String address = remoteAddr.trim();
        return LOOPBACK_ADDRESSES.contains(address) || address.startsWith(LOOPBACK_V4_PREFIX);
    }
}
