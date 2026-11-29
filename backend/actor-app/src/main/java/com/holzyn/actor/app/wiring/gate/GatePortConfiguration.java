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

package com.holzyn.actor.app.wiring.gate;

import com.holzyn.actor.domain.agent.plugin.DecisionActivationPortAdapter;
import com.holzyn.actor.ai.decision.plugin.DecisionGatePortAdapter;
import com.holzyn.actor.domain.project.plugin.WorldGatePortAdapter;

import com.holzyn.actor.ai.decision.gate.DecisionGate;
import com.holzyn.actor.domain.agent.runtime.RealtimeDecisionActivationService;
import com.holzyn.actor.domain.worldstore.WorldGate;
import com.holzyn.actor.shared.port.DecisionActivationPort;
import com.holzyn.actor.shared.port.DecisionGatePort;
import com.holzyn.actor.shared.port.WorldGatePort;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 两道闸门的过渡装配（切片 3）。
 *
 * <p>为什么两个 {@code @Bean} 放在同一个类：它们是同一件事的两个阶段——「世界数据源挂上了吗」与
 * 「这个项目在跑吗」。放在一起是为了让「两道闸门都很容易@ConditionalOnMissingBean 被插件自己的实现取代」
 * 这件事在代码里一眼可见；它们并不是同一条业务链。</p>
 */
@Configuration
public class GatePortConfiguration {

    /**
     * 世界挂载闸门端口。
     *
     * @param worldGate 遗留闸门实现
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(WorldGatePort.class)
    public WorldGatePort worldGatePort(WorldGate worldGate) {
        return new WorldGatePortAdapter(worldGate);
    }

    /**
     * 世界运行时激活端口。
     *
     * @param activationService 遗留激活判定
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(DecisionActivationPort.class)
    public DecisionActivationPort decisionActivationPort(
            RealtimeDecisionActivationService activationService) {
        return new DecisionActivationPortAdapter(activationService);
    }

    /**
     * 判定层 choice 端口（npc 的人群行动单选题）。
     *
     * <p>判定闸走 {@link ObjectProvider}：判定层在缺少模型配置时 fail-closed，端口仍要存在
     * （{@code enabled()} 返回 false、{@code choice()} 返回未采纳），否则 npc 的状态链路起不来。</p>
     *
     * @param gateProvider 判定闸（可能不存在）
     *
     * @param willingnessProvider 社交意愿门控（可能不存在）
     *
     * @param negotiateProvider 冲突仲裁判定（可能不存在）
     *
     * @param deterministicRandom 确定性随机源（R4b-B2：采样流唯一来源）
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(DecisionGatePort.class)
    public DecisionGatePort decisionGatePort(ObjectProvider<DecisionGate> gateProvider,
                                             ObjectProvider<com.holzyn.actor.ai.decision.social.SocialWillingnessGate>
                                                     willingnessProvider,
                                             ObjectProvider<com.holzyn.actor.ai.decision.gate.NegotiateJudge>
                                                     negotiateProvider,
                                             com.holzyn.actor.shared.kernel.DeterministicRandom
                                                     deterministicRandom) {
        return new DecisionGatePortAdapter(gateProvider, willingnessProvider, negotiateProvider, deterministicRandom);
    }
}
