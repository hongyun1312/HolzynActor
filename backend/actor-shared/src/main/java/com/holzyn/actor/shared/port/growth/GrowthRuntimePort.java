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

package com.holzyn.actor.shared.port.growth;

import com.holzyn.actor.shared.contract.FrozenApi;


/**
 * 成长域运行期开关投影（P97）。
 *
 * <p><b>为什么配置要以端口的形式出现</b>：{@code GrowthProperties} 是
 * {@code @ConfigurationProperties} + Spring Bean，{@code shared} 装不下（契约层零框架依赖）。
 * 而 npc 的人群调度确实要读两项：成长域开没开、人群是否全员按小时推进。直接把配置类
 * import 进 npc，等于把「Spring 配置落在哪个包」变成架构约束。</p>
 *
 * <p><b>为什么不做成通用 {@code ConfigPort}</b>：一旦有了「随便读配置」的端口，各模块就会把
 * 对方的配置键当成公共 API，配置项改名会变成跨模块破坏性变更。只放<b>已被真实调用方读到</b>
 * 的两项，多一项都要有第二个读者。</p>
 */
@FrozenApi(since = "1.2.0", owner = "growth", status = FrozenApi.Status.DRAFT,
        note = "P97；B7 替代 npc 直接 import GrowthProperties")
public interface GrowthRuntimePort {

    /**
     * 成长域是否启用（{@code holzyn.actor.growth.enabled}）。
     *
     * @return true=成长域生效
     */
    boolean growthEnabled();

    /**
     * 人群调度是否「全员按小时推进」（{@code growth.dispatch.all-npc-hourly}）。
     *
     * @return true=全员逐小时推进
     */
    boolean allNpcHourly();

    /**
 * 阶段门控的打磨概率——普通 NPC（补：agent 的策略切换要按它掷点）。
     *
     * <p><b>为什么回比例而不是布尔</b>：调用方要按这个概率决定「这次要不要调模型打磨」，
     * 收成布尔就得在提供方先掷点，而掷点用的随机源属于调用方的判定上下文——
     * 把随机性留在调用方，测试才可复现。</p>
     *
     * @return 概率（0~1）；配置缺席时返回 0（=不打磨，安全方向）
     */
    double stagePolishRateCommon();

    /**
     * 阶段门控的打磨概率——特殊 NPC（主角/重要角色）。
     *
     * @return 概率（0~1）；配置缺席时返回 0
     */
    double stagePolishRateSpecial();

    /**
     * 注意力定检周期（游戏 tick 数；{@code growth.attention.period-ticks}）。
     *
     * @return 周期；配置缺席时返回 0（调用方按「不定检」处理）
     */
    int attentionPeriodTicks();
}
