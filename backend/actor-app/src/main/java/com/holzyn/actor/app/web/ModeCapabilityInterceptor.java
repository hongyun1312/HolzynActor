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
import com.holzyn.actor.shared.util.ModeCapabilityState;
import com.holzyn.actor.shared.util.OperatingMode;
import com.holzyn.actor.support.web.RequiresModeCapability;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;

import java.util.List;
import java.util.Map;

/**
 * Guard for the capabilities of the current operating mode, which decides through
 * RequiresModeCapability whether an endpoint may be used right now according to the capability matrix.
 *
 * A backend check is required because the frontend route guard covers entry points only and cannot stop
 * handcrafted requests, stale deep links, scripts, or a page that has not been reloaded. A frozen world
 * is a runtime contract rather than an interface effect: if any path can still advance the world, the
 * contract does not hold. The frontend is responsible for not leading the user there and for offering
 * the switch guidance, and the backend is responsible for refusing the request when it arrives anyway.
 *
 * A rejection uses 409 rather than 403, because this is not a permission problem, since the same user
 * can use the endpoint after switching modes, but a conflict between the current state and the request.
 * 403 sends people looking for a missing login or grant, whereas 409 together with the explanation says
 * clearly that the world is frozen at the moment.
 *
 * Fail-open boundary: a request passes when the project id cannot be resolved, when the handler carries
 * no annotation, or when the capability matrix has no entry for the project because it is not mounted or
 * not migrated. Treating "cannot determine" as "not allowed" would turn one database hiccup into failed
 * writes across the whole site, and the worst case of passing is that the request reaches the business
 * layer, where the engine gate still applies; the mode gate sits on the single entry point of world
 * advancement, not on the controllers.
 *
 * Owning module: app, the assembly layer for cross-cutting web rules.
 */
@Slf4j
public class ModeCapabilityInterceptor implements HandlerInterceptor {

    /**
     * Names that carry the project id in path variables.
     *
     * Both spellings coexist in this project, {projectId} and {id}, and the raw strings are read from
     * HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE rather than through reflection on the parameter
     * annotations, because the latter would have to handle the explicit naming of @PathVariable("x")
     * while the former already holds the resolved result.
     */
    private static final List<String> PROJECT_ID_VARIABLES = List.of("projectId", "id");

    /** Single source of the three-state capability decision. */
    private final OperatingModePort operatingModePort;

    /**
     * Creates the guard with the operating mode port, the only source of capability decisions.
     */
    public ModeCapabilityInterceptor(OperatingModePort operatingModePort) {
        this.operatingModePort = operatingModePort;
    }

    /**
     * Decides the capability before the request reaches the controller.
     *
     * The method always returns true, and a rejection is thrown as an exception handled by the global
     * exception handler, so that the response body keeps the same shape as every other endpoint. The
     * exception carries status 409 when the current mode does not allow the capability.
     */
    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!(handler instanceof HandlerMethod handlerMethod)) {
            return true;
        }
        RequiresModeCapability required = declaredOn(handlerMethod);
        if (required == null) {
            return true;
        }
        Long projectId = projectIdOf(request);
        if (projectId == null) {
            log.debug("[模式守卫] 解析不到项目 ID，放行：{} {}", request.getMethod(), request.getRequestURI());
            return true;
        }
        if (stateOf(projectId, required.value()) == ModeCapabilityState.AVAILABLE) {
            return true;
        }
        throw new BizException(409, denyMessage(projectId, required));
    }

    /**
     * Returns the capability requirement declared on the handler, preferring the method over the
     * declaring class, or null when nothing is declared.
     */
    static RequiresModeCapability declaredOn(HandlerMethod handlerMethod) {
        RequiresModeCapability onMethod = handlerMethod.getMethodAnnotation(RequiresModeCapability.class);
        return onMethod != null ? onMethod : handlerMethod.getBeanType().getAnnotation(RequiresModeCapability.class);
    }

    /**
     * Reads the project id from the path variables, returning null when it is absent or not numeric.
     */
    static Long projectIdOf(HttpServletRequest request) {
        Object attribute = request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
        if (!(attribute instanceof Map<?, ?> variables)) {
            return null;
        }
        for (String name : PROJECT_ID_VARIABLES) {
            Object raw = variables.get(name);
            if (raw == null) {
                continue;
            }
            try {
                return Long.valueOf(String.valueOf(raw).trim());
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return null;
    }

    /**
     * Reads the three-state capability.
     *
     * A misspelled capability makes OperatingModePort.capabilityOf throw IllegalArgumentException,
     * which is a development-time error and must be louder than an unavailable capability: it becomes
     * a 500 that names the capability in the log, so that the caller does not conclude that it lacks
     * permission.
     */
    private ModeCapabilityState stateOf(Long projectId, String capability) {
        try {
            return operatingModePort.capabilityOf(projectId, capability);
        } catch (IllegalArgumentException e) {
            log.error("[模式守卫] 注解上的能力词未登记：{}", capability, e);
            throw new BizException(500, "守卫能力词未登记：" + capability + "（见 ModeCapabilities）");
        }
    }

    /**
     * Builds the rejection message from the reason carried by the annotation plus the current mode, so
     * that the user can tell which mode to switch to.
     */
    private String denyMessage(Long projectId, RequiresModeCapability required) {
        String reason = required.reason() == null || required.reason().isBlank()
                ? "当前运行模式不允许该操作"
                : required.reason();
        String mode = "";
        try {
            OperatingMode current = operatingModePort.modeOf(projectId);
            mode = current == null ? "" : current.token();
        } catch (Exception e) {
            log.debug("[模式守卫] 读取当前模式失败（说明文字省略模式）: {}", e.getMessage());
        }
        return mode.isBlank() ? reason : reason + "（当前运行模式：" + mode + "）";
    }
}
