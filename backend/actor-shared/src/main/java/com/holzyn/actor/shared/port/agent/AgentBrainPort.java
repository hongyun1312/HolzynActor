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

package com.holzyn.actor.shared.port.agent;

import com.holzyn.actor.shared.dto.character.CrowdActionView;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 决策策略链契约（P100）。
 *
 * <p><b>它是什么</b>：agent 的 {@code BrainStrategyRouter} 是一条可插拔策略链
 * （危险强制 → 快选择 → 概率化），链式责任首中即胜。npc 的普通居民与人群调度是它最主要的
 * 调用方之一：拿不到结论就回退自己的程序化候选集。</p>
 *
 * <p><b>为什么入参只有 {@code projectId + characterId + 时刻 + 环境文本}</b>：{@code DecisionContext}
 * 里还有「当前状态行、在场者、上次计划」等十几个字段，但它们全部可由前两项推导。把推导结果
 * 传进来，等于让 npc 替 agent 决定「策略链看什么」——策略一改就两边改。</p>
 *
 * <p><b>为什么返回 {@code null} 表示「链空」而不是抛异常</b>：链空是正常装配状态（裁剪部署/单测），
 * 调用方的兜底分支必须照常走；异常则意味着策略执行失败，两者的日志级别不同。</p>
 */
@FrozenApi(since = "1.2.0", owner = "agent", status = FrozenApi.Status.DRAFT,
        note = "P100；B7 替代 npc 直接注入 BrainStrategyRouter / DecisionContext / CrowdActionCodec")
public interface AgentBrainPort {

    /**
     * 策略链是否可用（有至少一条策略装配）。
     *
     * @return true=可调用 {@link #decideCrowdAction}
     */
    boolean available();

    /**
     * 由策略链给出一个行动决策。
     *
     * @param projectId 项目 ID
     *
     * @param characterId 角色 ID
     *
     * @param gameSecond 决策时刻（可空=按世界时钟）
     *
     * @param environmentText 环境变化文本（可空）
     *
     * @return 行动决策；链空/未命中返回 {@code null}
     */
    CrowdActionView decideCrowdAction(long projectId, long characterId, Long gameSecond, String environmentText);

    /**
     * 确保角色的脑力档位档案存在（普通型/特殊型）。
     *
     * @param kind 档位（{@code special} / {@code common} / {@code ordinary} …，见提供方常量）
     *
     * @param characterId 角色 ID
     */
    void ensureProfile(String kind, long characterId);
}
