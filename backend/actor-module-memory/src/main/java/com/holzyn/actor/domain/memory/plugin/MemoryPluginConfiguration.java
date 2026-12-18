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

package com.holzyn.actor.domain.memory.plugin;

import com.holzyn.actor.shared.port.memory.MemoryPort;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 记忆插件的装配：{@link MemoryPort} 的<b>可替换实现</b>在这里注册。
 *
 * <p><b>插件自己装配自己</b>（设计文档 §4.6 装配点思路）：本类不 import 任何 app/legacy 类型，
 * 由 app 的组件扫描顺带发现。这就是「插件只依赖契约」的可执行含义——
 * 拿掉 {@code actor-module-memory} 这个 jar，应用照样能起（记忆退化为 legacy 桥接）。</p>
 *
 * <p><b>切换方式</b>：{@code holzyn.actor.plugins.memory.implementation}
 * = {@code legacy}（默认，落库）｜{@code ephemeral}（进程内演练，不落库）。
 * 非法值由 {@code MemoryImplementationGuard} 在启动时直接拒绝，
 * 不允许出现「配置写错 → 两个实现都没装 → 记忆静默丢失」。</p>
 */
@Configuration(proxyBeanMethods = false)
public class MemoryPluginConfiguration {

    /** 与 {@code com.holzyn.actor.app.plugin.memory.MemoryAdapterConfiguration.IMPL_PROPERTY} 同值。 */
    public static final String IMPL_PROPERTY = "holzyn.actor.plugins.memory.implementation";

    /** 进程内演练实现的取值。 */
    public static final String IMPL_EPHEMERAL = "ephemeral";

    /**
     * 进程内记忆实现（不落库、不调 AI、结果确定）。
     *
     * <p>只有显式配置才会生效：它是「证明契约可替换」的工具，不是备用生产实现。</p>
     *
     * @return MemoryPort 的进程内实现
     */
    @Bean
    @ConditionalOnProperty(name = IMPL_PROPERTY, havingValue = IMPL_EPHEMERAL)
    public MemoryPort ephemeralMemoryPort() {
        return new EphemeralMemoryPort();
    }
}
