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

import com.holzyn.actor.domain.agent.prompt.PromptMetricsService;
import com.holzyn.actor.domain.agent.prompt.PromptSpecRegistry;
import com.holzyn.actor.shared.port.platform.PromptMetricsPort;

/**
 * {@link PromptMetricsPort} 的过渡实现：转发到 legacy 的 {@code PromptMetricsService}。
 *
 * <p>指标服务允许为 null（网关的轻量构造器与部分单测里就没有它），历史语义是「静默跳过」，
 * 这里折叠成无操作实现，让网关里的 4 处 null 判断退化成一次构造期判定。</p>
 */
public class PromptMetricsPortAdapter implements PromptMetricsPort {

    private final PromptMetricsService service;

    /**
     * 构造。
     *
     * @param service 指标服务（可空）
     */
    public PromptMetricsPortAdapter(PromptMetricsService service) {
        this.service = service;
    }

    @Override
    public void recordCall(String scene, int promptTokens, int completionTokens, int cacheHit, int cacheMiss) {
        if (service != null) {
            service.recordCall(scene, promptTokens, completionTokens, cacheHit, cacheMiss);
        }
    }

    @Override
    public void recordJsonOk(String scene) {
        if (service != null) {
            service.recordJsonOk(scene);
        }
    }

    @Override
    public void recordJsonFail(String scene, String reason) {
        if (service != null) {
            service.recordJsonFail(scene, reason);
        }
    }

    @Override
    public void recordBlank(String scene) {
        if (service != null) {
            service.recordBlank(scene);
        }
    }

    @Override
    public void recordVersion(String scene, int version) {
        if (service != null) {
            service.recordVersion(scene, version);
        }
    }

    @Override
    public int versionOf(String scene) {
        return PromptSpecRegistry.versionOf(scene);
    }
}
