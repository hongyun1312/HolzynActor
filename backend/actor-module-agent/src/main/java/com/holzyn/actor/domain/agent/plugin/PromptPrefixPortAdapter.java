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

package com.holzyn.actor.domain.agent.plugin;

import com.holzyn.actor.domain.agent.context.AiContextInjector;
import com.holzyn.actor.shared.port.platform.PromptPrefixPort;
import org.springframework.beans.factory.ObjectProvider;

/**
 * {@link PromptPrefixPort} 的过渡实现：转发到 legacy 的 {@code AiContextInjector#stablePrefix}。
 *
 * <p>为什么用 {@code ObjectProvider} 而不是直接注入：网关曾经用 {@code @Lazy} 字段注入这个注入器，
 * 注释写明「存在潜在 Bean 环（实测环会只在真实启动时炸）」。改成适配器后，
 * 若适配器在构造期就要拿到注入器，环只是从网关挪到了适配器（容器仍然要在造适配器时造注入器）。
 * 取 {@code ObjectProvider} 把依赖推迟到**调用期**，环被彻底断开，网关也不必再挂 {@code @Lazy}。</p>
 *
 * <p>取不到时返回 {@code null}，网关按「本次只有契约段」降级——与历史 null 字段语义一致。</p>
 */
public class PromptPrefixPortAdapter implements PromptPrefixPort {

    private final ObjectProvider<AiContextInjector> injectorProvider;

    /**
     * 构造。
     *
     * @param injectorProvider 常驻前缀装配器（可能不存在）
     */
    public PromptPrefixPortAdapter(ObjectProvider<AiContextInjector> injectorProvider) {
        this.injectorProvider = injectorProvider;
    }

    @Override
    public String stablePrefix(Long projectId) {
        if (projectId == null) {
            return null;
        }
        AiContextInjector injector = injectorProvider.getIfAvailable();
        return injector == null ? null : injector.stablePrefix(projectId);
    }
}
