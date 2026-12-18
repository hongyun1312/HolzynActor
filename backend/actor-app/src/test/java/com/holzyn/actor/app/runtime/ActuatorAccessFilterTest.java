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
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Unit test of the loopback restriction on actuator endpoints, which now also covers the engines endpoint.
 *
 * Testing engines is mandatory because the access restriction is the first thing forgotten when the exposure
 * configuration changes. The fact that the modules endpoint is already protected by the loopback rule does not
 * mean a newly added engines endpoint inherits that protection, and one missing entry in the protected path set
 * opens the internal structure to the local network.
 */
class ActuatorAccessFilterTest {

    @Test
    @DisplayName("受保护路径：modules / engines 命中，health 与业务 API 不命中")
    void protectsDiagnosticEndpointsOnly() {
        assertTrue(ActuatorAccessFilter.isProtected(request("/actuator/modules")));
        assertTrue(ActuatorAccessFilter.isProtected(request("/actuator/engines")));
        assertTrue(ActuatorAccessFilter.isProtected(request("/actuator/engines/")));
        MockHttpServletRequest withQuery = request("/actuator/engines");
        withQuery.setQueryString("x=1");
        assertTrue(ActuatorAccessFilter.isProtected(withQuery));
        assertFalse(ActuatorAccessFilter.isProtected(request("/actuator/health")));
        assertFalse(ActuatorAccessFilter.isProtected(request("/api/projects")));
        assertFalse(ActuatorAccessFilter.isProtected(request("/actuator/engines-x")));
    }

    @Test
    @DisplayName("非回环访问 /actuator/engines：返回 404，且不进入后续链")
    void nonLoopbackEnginesIsRejected() throws Exception {
        ActuatorAccessFilter filter = filter(false);
        MockHttpServletRequest request = request("/actuator/engines");
        request.setRemoteAddr("10.1.2.3");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean chained = new AtomicBoolean(false);

        filter.doFilter(request, response, (req, res) -> chained.set(true));

        assertEquals(404, response.getStatus(), "拒绝时返回 404（不确认端点存在）");
        assertFalse(chained.get(), "被拒绝的请求不得进入后续链");
    }

    @Test
    @DisplayName("回环访问 /actuator/engines：放行")
    void loopbackEnginesPasses() throws Exception {
        ActuatorAccessFilter filter = filter(false);
        MockHttpServletRequest request = request("/actuator/engines");
        request.setRemoteAddr("127.0.0.1");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean chained = new AtomicBoolean(false);

        filter.doFilter(request, response, (req, res) -> chained.set(true));

        assertTrue(chained.get(), "回环请求应进入后续链");
    }

    @Test
    @DisplayName("endpoint-allow-remote=true：非回环也放行")
    void allowRemotePasses() throws Exception {
        ActuatorAccessFilter filter = filter(true);
        MockHttpServletRequest request = request("/actuator/engines");
        request.setRemoteAddr("10.1.2.3");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean chained = new AtomicBoolean(false);

        filter.doFilter(request, response, (req, res) -> chained.set(true));

        assertTrue(chained.get(), "显式放开远程访问时应放行");
    }

    private static ActuatorAccessFilter filter(boolean allowRemote) {
        RuntimeProperties properties = mock(RuntimeProperties.class);
        when(properties.isEndpointAllowRemote()).thenReturn(allowRemote);
        return new ActuatorAccessFilter(properties);
    }

    private static MockHttpServletRequest request(String uri) {
        return new MockHttpServletRequest("GET", uri);
    }
}
