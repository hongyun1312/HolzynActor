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

package com.holzyn.actor.domain.platform.plugin;

import com.holzyn.actor.domain.settings.service.ModelApiService;
import com.holzyn.actor.shared.dto.ai.AiProviderConfig;
import com.holzyn.actor.shared.port.platform.AiProviderPort;

/**
 * {@link AiProviderPort} 的过渡实现：1:1 转发到 legacy 的 {@code ModelApiService}。
 *
 * <p>为什么参数/返回值一一对应、不做任何归一化：这一层的职责是「让模块看不见设置域」，
 * 不是「顺手改设置语义」。{@code resolveProviderConfig} 里已经有默认供应商回落、项目级覆盖、
 * 解密与可用性校验，任何一处在此重写都会造出第二套口径。</p>
 *
 * <p> 本体起 {@code ModelApiService} 直接返回契约记录 {@link AiProviderConfig}
 * （legacy 的 {@code ai.ProviderConfig} 已删除，两份同型 record 没有并存理由），
 * 因此本类不再做字段搬运，只剩「端口 → 服务」的转调用。</p>
 */
public class AiProviderPortAdapter implements AiProviderPort {

    private final ModelApiService modelApiService;

    /**
     * 构造。
     *
     * @param modelApiService 设置域的模型 API 服务
     */
    public AiProviderPortAdapter(ModelApiService modelApiService) {
        this.modelApiService = modelApiService;
    }

    @Override
    public AiProviderConfig provider(Long userId, Long projectId, Long providerId) {
        return modelApiService.resolveProviderConfig(userId, projectId, providerId);
    }

    @Override
    public AiProviderConfig textProvider(Long userId, Long projectId, Long providerId) {
        return modelApiService.resolveProviderConfig(userId, projectId, providerId, ModelApiService.ROLE_TEXT);
    }

    @Override
    public AiProviderConfig decisionProvider(Long userId, Long projectId, Long providerId) {
        return modelApiService.resolveProviderConfig(userId, projectId, providerId, ModelApiService.ROLE_DECISION);
    }

    @Override
    public AiProviderConfig decisionEndpointProvider(Long userId, Long projectId) {
        return modelApiService.decisionEndpointProvider(userId, projectId);
    }

    @Override
    public AiProviderConfig embeddingProvider(Long userId, Long projectId) {
        return modelApiService.resolveEmbeddingProvider(userId, projectId);
    }

    @Override
    public boolean aiReady(Long userId) {
        return modelApiService.isAiReady(userId);
    }
}
