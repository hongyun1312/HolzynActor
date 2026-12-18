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

import com.holzyn.actor.domain.agent.runtime.AiIntensityGate;
import com.holzyn.actor.shared.port.ai.AiIntensityPort;

/**
 * {@link AiIntensityPort} 的过渡实现：转发到 legacy 的 {@code AiIntensityGate}。
 *
 * <p>闸门读的是项目级运行时配置（四档），本身没有缓存，转发即可；不在这里加缓存，
 * 因为「档位改了什么时候生效」属于 agent 域的策略，适配器擅自缓存会让设置页看起来失灵。</p>
 */
public class AiIntensityPortAdapter implements AiIntensityPort {

    private final AiIntensityGate aiIntensityGate;

    /**
     * 构造。
     *
     * @param aiIntensityGate 强度闸门（可空=未装配时一律允许 AI，与 legacy 的 {@code gate == null} 口径一致）
     */
    public AiIntensityPortAdapter(AiIntensityGate aiIntensityGate) {
        this.aiIntensityGate = aiIntensityGate;
    }

    @Override
    public boolean allowsAi(Long projectId) {
        return aiIntensityGate == null || aiIntensityGate.allowsAi(projectId);
    }

    @Override
    public boolean isLight(Long projectId) {
        return aiIntensityGate != null && aiIntensityGate.isLight(projectId);
    }

    @Override
    public String intensityOf(Long projectId) {
        return aiIntensityGate == null ? FULL : aiIntensityGate.intensityOf(projectId);
    }

    @Override
    public boolean isMax(Long projectId) {
        return aiIntensityGate != null && aiIntensityGate.isMax(projectId);
    }

    @Override
    public int effectiveCap(Long projectId, int baseCap) {
        return aiIntensityGate == null ? baseCap : aiIntensityGate.effectiveCap(projectId, baseCap);
    }

    /**
     * 切换项目档位（新增写口）。
     *
     * <p><b>闸门缺失时的语义</b>：读方法的兜底是「一律允许 AI」，但写方法没有等价的兜底——
     * 悄悄忽略会「点了没反应」且不留痕。所以这里直接抛运行时异常，让评估台拿到 5xx
     * 而不是假装成功（与读方法的「缺失即放行」不是同一个判断，故不对齐）。</p>
     */
    @Override
    public void setIntensity(Long projectId, String level) {
        if (aiIntensityGate == null) {
            throw new IllegalStateException("AI 强度闸门未装配，无法切换档位");
        }
        aiIntensityGate.setIntensity(projectId, level);
    }
}
