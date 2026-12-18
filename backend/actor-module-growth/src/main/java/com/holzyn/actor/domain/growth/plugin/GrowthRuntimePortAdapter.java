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

package com.holzyn.actor.domain.growth.plugin;

import com.holzyn.actor.domain.growth.config.GrowthProperties;
import com.holzyn.actor.shared.port.growth.GrowthRuntimePort;
import org.springframework.beans.factory.ObjectProvider;

/**
 * 成长域运行期开关的过渡实现（随 growth 构件收口）。
 *
 * <p><b>为什么缺省返回 {@code false}/"未全员"} 而不是抛异常</b>：这两个开关只影响人群调度
 * 的<b>频率</b>（是否逐人按小时 AI 推进），不是业务正确性的前提。配置 Bean 缺席（裁剪装配）
 * 时按「未启用」处理，与 legacy 里 {@code growthProperties == null} 的三元表达式同口径。</p>
 */
public class GrowthRuntimePortAdapter implements GrowthRuntimePort {

    private final ObjectProvider<GrowthProperties> propertiesProvider;

    /**
     * 构造器。
     *
     * @param propertiesProvider 成长域配置（可能不存在）
     */
    public GrowthRuntimePortAdapter(ObjectProvider<GrowthProperties> propertiesProvider) {
        this.propertiesProvider = propertiesProvider;
    }

    @Override
    public boolean growthEnabled() {
        GrowthProperties properties = propertiesProvider.getIfAvailable();
        return properties != null && properties.isEnabled();
    }

    @Override
    public boolean allNpcHourly() {
        GrowthProperties properties = propertiesProvider.getIfAvailable();
        return properties != null && properties.isEnabled()
                && properties.getDispatch() != null && properties.getDispatch().isAllNpcHourly();
    }

    @Override
    public double stagePolishRateCommon() {
        GrowthProperties properties = propertiesProvider.getIfAvailable();
        if (properties == null || properties.getStageGating() == null) {
            return 0D;
        }
        return properties.getStageGating().getPolishRateCommon();
    }

    @Override
    public double stagePolishRateSpecial() {
        GrowthProperties properties = propertiesProvider.getIfAvailable();
        if (properties == null || properties.getStageGating() == null) {
            return 0D;
        }
        return properties.getStageGating().getPolishRateSpecial();
    }

    @Override
    public int attentionPeriodTicks() {
        GrowthProperties properties = propertiesProvider.getIfAvailable();
        if (properties == null || properties.getAttention() == null) {
            return 0;
        }
        return properties.getAttention().getPeriodTicks();
    }
}
