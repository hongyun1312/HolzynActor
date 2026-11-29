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

package com.holzyn.actor.runtime.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 容器配置（R4a；施工图 §6.7 配置键总表）。
 *
 * <p><b>为什么键名是 {@code holzyn.actor.runtime.*} 而不是复用 {@code holzyn.actor.scheduler.*}</b>：
 * 既有调度键一个字都不能改（设计文档 §2.1「配置键即契约」，桌面端与运维脚本都按它写），
 * 容器的新开关只能新增命名空间。改键名的代价是「升级后旧配置静默失效」——这是本仓已经踩过的坑
 * （{@code HOLZYN_ACTOR_AI_DECISION_ENABLED} 漏设导致判定层 fail-closed 静默）。</p>
 *
 * <p><b>为什么 {@code strict-bindings} 默认 true</b>：端口冲突（≥2 实现且无唯一 {@code @Primary}）
 * 在运行期表现为「注入到了一个不想要的那个实现」，症状是行为漂移而不是异常——这种故障最难查。
 * 默认 fail-fast，把它挡在启动阶段；只有在「临时演练/排障」时才应该设 false 并接受降级。</p>
 */
@Component
@ConfigurationProperties(prefix = "holzyn.actor.runtime")
public class RuntimeProperties {

    /** 容器总开关：false 时跳过模块登记（端点仍可访问，状态 DISABLED）。 */
    private boolean enabled = true;

    /** 端口冲突是否 fail-fast：true 时装配失败直接让启动失败。 */
    private boolean strictBindings = true;

    /** {@code /actuator/modules} 是否允许非回环地址访问（默认只允许本机）。 */
    private boolean endpointAllowRemote = false;

    /**
     * 容器总开关。
     *
     * @return true 表示登记模块
     */
    public boolean isEnabled() {
        return enabled;
    }

    /**
     * 设置容器总开关。
     *
     * @param enabled true 表示登记模块
     */
    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    /**
     * 端口冲突是否 fail-fast。
     *
     * @return true 表示冲突即启动失败
     */
    public boolean isStrictBindings() {
        return strictBindings;
    }

    /**
     * 设置端口冲突策略。
     *
     * @param strictBindings true 表示冲突即启动失败
     */
    public void setStrictBindings(boolean strictBindings) {
        this.strictBindings = strictBindings;
    }

    /**
     * 模块端点是否允许远程访问。
     *
     * @return true 表示放开回环限制
     */
    public boolean isEndpointAllowRemote() {
        return endpointAllowRemote;
    }

    /**
     * 设置模块端点的远程访问开关。
     *
     * @param endpointAllowRemote true 表示放开回环限制
     */
    public void setEndpointAllowRemote(boolean endpointAllowRemote) {
        this.endpointAllowRemote = endpointAllowRemote;
    }
}
