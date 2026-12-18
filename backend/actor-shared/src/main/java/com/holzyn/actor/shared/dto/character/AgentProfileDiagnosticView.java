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

import java.time.LocalDateTime;

/**
 * 角色脑力档案（{@code actor_agent_profile} 一行）的诊断投影（入边批次；P108 的载荷）。
 *
 * <p><b>谁提供</b>：{@code npc} 插件。<b>谁消费</b>：{@code ops} 的调试台
 * 「Agent 总览」——把每个角色的脑力档位、模型档、决策频率、三类开关与预算摊开，
 * 并与近 30 天的实际 AI 调用并排比对（「配的是 realtime，实际 3 天才调一次」只能这样看出来）。</p>
 *
 * <p><b>为什么跨项目返回全量</b>：Agent 总览页有「全部项目」一档，它的既有实现就是
 * 一张无过滤的全表读；把项目过滤交给调用方（它已经从 {@code actor_profile} 拿到
 * {@code agentRefId → projectId} 的映射）比让提供方多开一个可空参数方法更简单，也避免了
 * 「同一个索引建两遍」。</p>
 *
 * <p><b>为什么三个开关是 {@code Integer}</b>：落库就是 0/1，调试页按列显示；
 * 转成布尔会把「历史行 NULL」与「0」合并——而「这行到底有没有配过」正是这类页面要回答的问题。</p>
 *
 * @param agentRefId 角色 ID（对齐 {@code actor_profile.id}）
 *
 * @param agentType Agent 类型（{@code special}/{@code common}，仅展示）
 *
 * @param brainLevel 脑力档（{@code full}/{@code light}…，可空）
 *
 * @param modelTier 模型档位（{@code auto}/具体档，可空）
 *
 * @param decisionFrequency 决策频率（{@code realtime}/{@code periodic}…，可空）
 *
 * @param thinkingEnabled 思考开关：0关/1开（可空）
 *
 * @param planningEnabled 规划开关：0关/1开（可空）
 *
 * @param reflectionEnabled 反思开关：0关/1开（可空）
 *
 * @param memoryBudget 记忆预算（可空）
 *
 * @param aiBudgetPerTick 每 tick AI 预算（可空）
 *
 * @param updatedAt 行更新时间（可空）
 */
public record AgentProfileDiagnosticView(
        Long agentRefId,
        String agentType,
        String brainLevel,
        String modelTier,
        String decisionFrequency,
        Integer thinkingEnabled,
        Integer planningEnabled,
        Integer reflectionEnabled,
        Integer memoryBudget,
        Integer aiBudgetPerTick,
        LocalDateTime updatedAt
) {
}
