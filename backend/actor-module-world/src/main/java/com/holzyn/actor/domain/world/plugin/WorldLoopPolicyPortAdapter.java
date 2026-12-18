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

package com.holzyn.actor.domain.world.plugin;

import com.holzyn.actor.domain.world.config.WorldLoopProperties;
import com.holzyn.actor.shared.dto.agent.InitiativePolicy;
import com.holzyn.actor.shared.port.world.WorldLoopPolicyPort;

/**
 * {@link WorldLoopPolicyPort} 的世界域实现（剩余次批）。
 *
 * <p><b>为什么在这里补齐 {@code Math.max(1, ...)}</b>：配置允许写 0/负数（用户手改 yml 很容易写错），
 * 而「每小时最多 0 次」等于关掉主动性调度却不报错——这是最难查的静默失效。
 * 下限归一收在提供方，消费方拿到的永远是可用值。</p>
 *
 * <p><b>为什么缺席时返回 {@link InitiativePolicy#disabled()}</b>：配置类不在装配里说明世界循环
 * 根本没启用；此时让主动性调度「按默认值跑」会在一台没有世界循环的机器上凭空发起行动。</p>
 */
public class WorldLoopPolicyPortAdapter implements WorldLoopPolicyPort {

    /** 世界循环配置（可空） */
    private final WorldLoopProperties properties;

    /**
     * 构造。
     *
     * @param properties 世界循环配置（可空）
     */
    public WorldLoopPolicyPortAdapter(WorldLoopProperties properties) {
        this.properties = properties;
    }

    @Override
    public InitiativePolicy initiativePolicy() {
        if (properties == null) {
            return InitiativePolicy.disabled();
        }
        var initiative = properties.getInitiative();
        if (initiative == null) {
            return InitiativePolicy.disabled();
        }
        return new InitiativePolicy(
                properties.isEnabled(),
                initiative.isEnabled(),
                Math.max(1, initiative.getMinUrgency()),
                Math.max(1, initiative.getMaxPerHour()),
                Math.max(1, initiative.getAbsenceDays()),
                initiative.isVisitNotify());
    }
}
