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
import com.holzyn.actor.shared.port.OperatingModePort;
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
 * 运行模式能力守卫：按 {@link RequiresModeCapability} 把「这个接口现在能不能用」交给能力矩阵。
 *
 * <p><b>为什么要在后端拦一次</b>：前端路由守卫拦的是「入口」，拦不住手写的请求、旧的深链、
 * 脚本与还没刷新的页面。冻结世界是运行契约而不是界面效果——任何一条路径都能把世界推起来，
 * 这个契约就不成立。所以前端负责「不把用户带到那里并给出切换引导」，后端负责「到了也拒绝」。</p>
 *
 * <p><b>为什么拒绝用 409 而不是 403</b>：这不是权限问题（同一用户切个模式就能用），而是
 * 「当前状态与请求冲突」。403 会让人去找「是不是没登录/没授权」，409 配合说明文字才说得清
 * 「世界此刻被冻着」。</p>
 *
 * <p><b>fail-open 的边界</b>：解析不出项目 ID、处理器没有注解、能力矩阵没有该项目（未挂载/未迁移）时
 * 一律放行。把「查不到」当成「不允许」会让一次数据库抖动变成全站写操作失败；而放行的最坏结果是
 * 请求落到业务层，那里仍有引擎闸门兜底——模式闸门在世界推进的唯一入口上，不在控制器上。</p>
 *
 * <p>所属模块：app（装配层，横切 Web 规则）</p>
 */
@Slf4j
public class ModeCapabilityInterceptor implements HandlerInterceptor {

    /**
     * 路径变量里承载项目 ID 的名字。
     *
     * <p>本项目两种写法并存（{@code {projectId}} 与 {@code {id}}），从
     * {@link HandlerMapping#URI_TEMPLATE_VARIABLES_ATTRIBUTE} 取原始字符串而不是反射参数注解：
     * 后者要处理 {@code @PathVariable("x")} 的显式命名，前者已经是解析后的结果。</p>
     */
    private static final List<String> PROJECT_ID_VARIABLES = List.of("projectId", "id");

    /** 三态判定源（唯一） */
    private final OperatingModePort operatingModePort;

    /**
     * 创建守卫。
     *
     * @param operatingModePort 运行模式端口（能力判定的唯一来源）
     */
    public ModeCapabilityInterceptor(OperatingModePort operatingModePort) {
        this.operatingModePort = operatingModePort;
    }

    /**
     * 请求进入控制器前判定能力。
     *
     * @param request  请求
     * @param response 响应
     * @param handler  处理器
     *
     * @return 恒为 true（拒绝通过抛异常交给全局异常处理器，保证响应体与其它接口同构）
     *
     * @throws BizException 当前模式不允许该能力（409）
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
     * 处理器上声明的能力要求（方法优先，其次类）。
     *
     * @param handlerMethod 处理器方法
     *
     * @return 注解；未声明返回 {@code null}
     */
    static RequiresModeCapability declaredOn(HandlerMethod handlerMethod) {
        RequiresModeCapability onMethod = handlerMethod.getMethodAnnotation(RequiresModeCapability.class);
        return onMethod != null ? onMethod : handlerMethod.getBeanType().getAnnotation(RequiresModeCapability.class);
    }

    /**
     * 从路径变量里取项目 ID。
     *
     * @param request 请求
     *
     * @return 项目 ID；取不到或不是数字返回 {@code null}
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
     * 读能力三态。
     *
     * <p>能力词写错时 {@link OperatingModePort#capabilityOf} 抛 {@link IllegalArgumentException}——
     * 那是开发期错误，必须响得比「不可用」清楚：转成 500 并在日志里点名，而不是让调用方以为
     * 自己权限不够。</p>
     *
     * @param projectId  项目 ID
     * @param capability 能力标识
     *
     * @return 三态（非空）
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
     * 拒绝说明：注解自带的理由 + 当前模式（便于用户知道该切到哪边）。
     *
     * @param projectId 项目 ID
     * @param required  能力要求
     *
     * @return 说明文字（非空）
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
