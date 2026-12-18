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

package com.holzyn.actor.shared.dto.character;

/**
 * 智能体脑力配置视图（{@code actor_profile_brain} 的逐列投影）。
 *
 * <p><b>为什么逐列而不只挑「渲染要用的几列」</b>：这份配置是<b>决策准入</b>的输入——
 * {@code planningEnabled}=0 就不生成目标、{@code reflectionEnabled}=0 就不反思、
 * {@code brainLevel=programmatic} 就完全不花 AI。判准入的代码需要原值，不需要渲染口径。
 * 与 {@code CharacterBrainView}（渲染 + 代理读）的分工是：那个给「这一档脑子大概什么样」，
 * 这个给「这一行的开关到底是几」。</p>
 *
 * <p><b>为什么开关是 {@code Integer} 而不是 {@code boolean}</b>：表里就是 {@code 0/1}
 * 且历史行可能为 {@code NULL}（表示「继承」）。{@code boolean} 会把 {@code NULL} 压成
 * {@code false}，于是「没配过」与「明确关掉」变得不可区分——而这两者对补行逻辑意义相反。</p>
 *
 * @param profileId 配置行 ID
 *
 * @param agentType 智能体类型（{@code special}/{@code ordinary}）
 *
 * @param agentRefId 智能体引用 ID（特殊=角色 id / 普通=普通 NPC id）
 *
 * @param brainLevel 脑力档位（{@code full}/{@code light}/{@code programmatic}）
 *
 * @param modelTier 模型档位（{@code premium}/{@code standard}/{@code auto}）
 *
 * @param decisionFrequency 决策频率（{@code realtime}/{@code per_day}/{@code per_interval}）
 *
 * @param thinkingEnabled 思考开关（{@code 0}/{@code 1}；可空）
 *
 * @param planningEnabled 规划开关（{@code 0}/{@code 1}；可空）
 *
 * @param reflectionEnabled 反思开关（{@code 0}/{@code 1}；可空）
 *
 * @param lastReflectGameDay 最近一次反思的游戏日（可空）
 *
 * @param reflectCountToday 当日已反思次数（可空=0）
 *
 * @param memoryBudget 记忆预算（可空=继承全局/项目）
 *
 * @param aiBudgetPerTick 每 tick AI 预算（可空=继承全局/项目）
 */
public record AgentProfileView(
        Long profileId,
        String agentType,
        Long agentRefId,
        String brainLevel,
        String modelTier,
        String decisionFrequency,
        Integer thinkingEnabled,
        Integer planningEnabled,
        Integer reflectionEnabled,
        Long lastReflectGameDay,
        Integer reflectCountToday,
        Integer memoryBudget,
        Integer aiBudgetPerTick
) {

    /**
     * 规划是否开启（{@code NULL} 视为关：没配过的行不该白花 AI）。
     *
     * @return true 表示允许规划
     */
    public boolean planningOn() {
        return planningEnabled != null && planningEnabled != 0;
    }

    /**
     * 反思是否开启。
     *
     * @return true 表示允许反思
     */
    public boolean reflectionOn() {
        return reflectionEnabled != null && reflectionEnabled != 0;
    }

    /**
     * 是否为纯程序化档位（不花 AI）。
     *
     * @return true 表示 {@code brainLevel=programmatic}
     */
    public boolean programmatic() {
        return "programmatic".equals(brainLevel);
    }
}
