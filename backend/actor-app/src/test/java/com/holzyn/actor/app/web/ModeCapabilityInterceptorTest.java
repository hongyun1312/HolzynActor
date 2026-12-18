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

import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.shared.port.world.OperatingModePort;
import com.holzyn.actor.shared.util.ModeCapabilities;
import com.holzyn.actor.shared.util.ModeCapabilityState;
import com.holzyn.actor.shared.util.OperatingMode;
import com.holzyn.actor.support.web.RequiresModeCapability;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerMapping;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit test of the interceptor that guards interfaces by operating mode.
 *
 * It asserts three things that are easy to get wrong and that fail silently.
 * First, the boundary of passing through: without an annotation, or when the project identifier cannot be
 * resolved, the request must pass, because a false rejection turns a hiccup into a whole-site write failure.
 * Second, the shape of a rejection: it returns 409 rather than 403 and names the current mode in the message,
 * because the user needs to know which mode to switch to.
 * Third, a mistyped capability name: it returns 500 rather than passing silently, since a typo in the annotation
 * would otherwise switch the guard off with nobody noticing.
 */
class ModeCapabilityInterceptorTest {

    private OperatingModePort port;
    private ModeCapabilityInterceptor interceptor;
    private MockHttpServletResponse response;

    /** Fixture for a world advance interface: a method-level annotation carrying a custom reason. */
    static class WorldAdvanceApi {
        @RequiresModeCapability(value = ModeCapabilities.WORLD_ADVANCE, reason = "聊天模式下世界不推进")
        public void advance() {
        }

        @RequiresModeCapability(ModeCapabilities.WORLD_ADVANCE)
        public void advanceWithoutReason() {
        }

        public void readOnly() {
        }
    }

    /** The whole controller shares one capability, expressed as a class-level annotation. */
    @RequiresModeCapability(value = ModeCapabilities.WORLD_ADVANCE, reason = "整个控制器都要世界模式")
    static class ClassLevelApi {
        public void anything() {
        }
    }

    @BeforeEach
    void setUp() {
        port = mock(OperatingModePort.class);
        interceptor = new ModeCapabilityInterceptor(port);
        response = new MockHttpServletResponse();
    }

    /** Builds a handler method; method names are unique across the fixtures, so parameter types are unnecessary. */
    private HandlerMethod handler(Object bean, String method) throws NoSuchMethodException {
        return new HandlerMethod(bean, bean.getClass().getMethod(method));
    }

    private MockHttpServletRequest requestWithProjectId(long projectId) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        Map<String, String> vars = new HashMap<>();
        vars.put("projectId", String.valueOf(projectId));
        request.setAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE, vars);
        return request;
    }

    @Test
    @DisplayName("没有注解的接口一律放行，且根本不查模式（守住热路径）")
    void unannotatedHandlerPassesThrough() throws Exception {
        HandlerMethod handler = handler(new WorldAdvanceApi(), "readOnly");
        assertTrue(interceptor.preHandle(requestWithProjectId(1L), response, handler));
        verify(port, never()).capabilityOf(anyLong(), anyString());
    }

    @Test
    @DisplayName("能力直接可用时放行")
    void availableCapabilityPassesThrough() throws Exception {
        when(port.capabilityOf(1L, ModeCapabilities.WORLD_ADVANCE)).thenReturn(ModeCapabilityState.AVAILABLE);
        HandlerMethod handler = handler(new WorldAdvanceApi(), "advance");
        assertTrue(interceptor.preHandle(requestWithProjectId(1L), response, handler));
    }

    @Test
    @DisplayName("能力不可用时 409，说明带注解理由与当前模式")
    void blockedCapabilityRejectsWithConflict() throws Exception {
        when(port.capabilityOf(1L, ModeCapabilities.WORLD_ADVANCE))
                .thenReturn(ModeCapabilityState.SWITCH_REQUIRED);
        when(port.modeOf(1L)).thenReturn(OperatingMode.CHAT);
        HandlerMethod handler = handler(new WorldAdvanceApi(), "advance");

        BizException e = assertThrows(BizException.class,
                () -> interceptor.preHandle(requestWithProjectId(1L), response, handler));
        assertEquals(409, e.getCode(), "状态冲突而非权限不足：切个模式就能用");
        assertTrue(e.getMessage().contains("聊天模式下世界不推进"), e.getMessage());
        assertTrue(e.getMessage().contains("当前运行模式：chat"), e.getMessage());
    }

    @Test
    @DisplayName("没写理由时给通用文案，不返回空说明")
    void blockedWithoutReasonStillExplains() throws Exception {
        when(port.capabilityOf(1L, ModeCapabilities.WORLD_ADVANCE))
                .thenReturn(ModeCapabilityState.UNAVAILABLE);
        when(port.modeOf(1L)).thenReturn(OperatingMode.CHAT);
        HandlerMethod handler = handler(new WorldAdvanceApi(), "advanceWithoutReason");

        BizException e = assertThrows(BizException.class,
                () -> interceptor.preHandle(requestWithProjectId(1L), response, handler));
        assertTrue(e.getMessage().startsWith("当前运行模式不允许该操作"), e.getMessage());
        assertTrue(e.getMessage().contains("chat"), e.getMessage());
    }

    @Test
    @DisplayName("类级注解对全部方法生效")
    void classLevelAnnotationApplies() throws Exception {
        when(port.capabilityOf(1L, ModeCapabilities.WORLD_ADVANCE))
                .thenReturn(ModeCapabilityState.UNAVAILABLE);
        when(port.modeOf(1L)).thenReturn(OperatingMode.CHAT);
        HandlerMethod handler = handler(new ClassLevelApi(), "anything");

        BizException e = assertThrows(BizException.class,
                () -> interceptor.preHandle(requestWithProjectId(1L), response, handler));
        assertTrue(e.getMessage().contains("整个控制器都要世界模式"), e.getMessage());
    }

    @Test
    @DisplayName("路径变量用 {id} 的控制器同样能取到项目")
    void projectIdFromIdVariable() throws Exception {
        when(port.capabilityOf(7L, ModeCapabilities.WORLD_ADVANCE)).thenReturn(ModeCapabilityState.AVAILABLE);
        MockHttpServletRequest request = new MockHttpServletRequest();
        Map<String, String> vars = new HashMap<>();
        vars.put("id", "7");
        request.setAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE, vars);
        HandlerMethod handler = handler(new WorldAdvanceApi(), "advance");

        assertTrue(interceptor.preHandle(request, response, handler));
        verify(port).capabilityOf(7L, ModeCapabilities.WORLD_ADVANCE);
    }

    @Test
    @DisplayName("解析不到项目 ID 时放行（把「查不到」当成「不允许」会放大一次抖动）")
    void missingProjectIdPassesThrough() throws Exception {
        HandlerMethod handler = handler(new WorldAdvanceApi(), "advance");
        MockHttpServletRequest request = new MockHttpServletRequest();
        assertDoesNotThrow(() -> interceptor.preHandle(request, response, handler));
        verify(port, never()).capabilityOf(anyLong(), anyString());
    }

    @Test
    @DisplayName("注解上的能力词未登记：500 点名，不静默放行")
    void unknownCapabilityTokenFailsLoudly() throws Exception {
        when(port.capabilityOf(anyLong(), anyString()))
                .thenThrow(new IllegalArgumentException("未知能力标识：world.advanceX"));
        HandlerMethod handler = handler(new UnknownTokenApi(), "advance");

        BizException e = assertThrows(BizException.class,
                () -> interceptor.preHandle(requestWithProjectId(1L), response, handler));
        assertEquals(500, e.getCode());
        assertTrue(e.getMessage().contains("守卫能力词未登记"), e.getMessage());
    }

    /** Fixture whose capability name is misspelled. */
    static class UnknownTokenApi {
        @RequiresModeCapability("world.advanceX")
        public void advance() {
        }
    }
}
