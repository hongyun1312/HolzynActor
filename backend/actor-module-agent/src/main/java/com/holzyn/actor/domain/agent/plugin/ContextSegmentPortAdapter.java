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
import com.holzyn.actor.shared.port.agent.ContextSegmentPort;

/**
 * {@link ContextSegmentPort} 的过渡实现：转发到 legacy 的 {@code AiContextInjector}。
 *
 * <p>可空注入：装配器与网关之间存在潜在 Bean 环（装配器要读网关配置），部分装配组合里它不存在。
 * 取不到就返回空串——legacy 调用点一直是「未装配 → 原样渲染（fail-open 零阻断）」。</p>
 */
public class ContextSegmentPortAdapter implements ContextSegmentPort {

    private final AiContextInjector aiContextInjector;

    /**
     * 构造。
     *
     * @param aiContextInjector 统一上下文注入器（可空）
     */
    public ContextSegmentPortAdapter(AiContextInjector aiContextInjector) {
        this.aiContextInjector = aiContextInjector;
    }

    @Override
    public String memoryChainContext(Long projectId, String characterRef, Long gameSecond) {
        if (aiContextInjector == null) {
            return "";
        }
        String text = aiContextInjector.memoryChainContext(projectId, characterRef, gameSecond);
        return text == null ? "" : text;
    }
}
