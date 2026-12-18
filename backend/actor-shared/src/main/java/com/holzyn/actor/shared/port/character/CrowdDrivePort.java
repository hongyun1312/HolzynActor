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

package com.holzyn.actor.shared.port.character;

import com.holzyn.actor.shared.dto.character.CrowdActionView;
import com.holzyn.actor.shared.contract.FrozenApi;
import com.holzyn.actor.shared.port.agent.AgentBrainPort;

/**
 * 人群/普通居民「驱动式决策」契约（agent 入边批次；P113）。
 *
 * <p><b>谁提供</b>：{@code npc} 插件（{@code NpcStateService} 的四条 drive 与人群 AI 门控）。
 * <b>谁消费</b>：{@code agent} 的判定策略链（{@code CrowdChoiceStrategy} /
 * {@code ProbabilisticStrategy} / {@code PhysioDangerStrategy}）与环境刺激处理。</p>
 *
 * <p><b>为什么这些判定留在 npc 而不是搬进 agent</b>：四条 drive 的输入全是<b>运行态</b>
 * （需求值、紧迫度、当前活动、所在地点），输出是「现在该去做什么」。规则本身属于
 * 「居民怎么过日子」，与 npc 的状态推进/衰减共享同一套阈值；把它们搬进 agent，会让
 * 同一批阈值出现两处实现—— 的「水位判定两处写」就是这么坏掉的。</p>
 *
 * <p><b>为什么入参是 characterId 而不是角色视图</b>：四条 drive 都要先读状态行再决策，
 * 视图能给的列状态行都有；把视图传进来只会让调用方多查一次（同 {@link PhysioPort} 的裁定）。</p>
 *
 * <p><b>为什么返回 {@code CrowdActionView} 而不是 {@code CrowdDecisionParse.CrowdAction}</b>：
 * 后者是 npc 的解析中间类型（带 reason 等内部字段），契约只交出决策的四个面
 * （动作文本/动作类型/目标/理由），与 {@link AgentBrainPort} 同形——两个方向上的
 * 「一次决策」必须是同一种形状，否则回退链路上会多一层手工搬运。</p>
 *
 * <p><b>为什么 {@code probabilisticDrive} 不带 {@code Random}</b>：随机源是提供方的实现细节
 * （它要按项目做可复现播种）；让调用方传 {@code Random} 等于把「随机怎么种」泄漏到跨模块面上。</p>
 */
@FrozenApi(since = "1.2.0", owner = "npc", status = FrozenApi.Status.DRAFT,
        note = "P113；agent 策略链读取 npc 的四条驱动判定（不自带阈值）")
public interface CrowdDrivePort {

    /**
     * 该角色是否具备「人群轻量 AI 反应」资格（普通型 + 开关 + 预算门控）。
     *
     * @param projectId 项目 ID
     *
     * @param npcRef 角色引用
     *
     * @return true=可以走 AI 反应
     */
    boolean crowdAiEligible(long projectId, String npcRef);

    /**
     * 概率化驱动是否开启（配置开关）。
     *
     * @return true=开启
     */
    boolean probabilisticDriveEnabled();

    /**
     * 人群轻量 AI 反应决策（带环境文本）。
     *
     * @param projectId 项目 ID
     *
     * @param characterId 角色 ID
     *
     * @param gameSecond 决策时刻（可空=按世界时钟）
     *
     * @param environmentText 环境变化文本（可空）
     *
     * @return 决策；不适用返回 {@code null}
     */
    CrowdActionView decideCrowdAction(long projectId, long characterId, Long gameSecond, String environmentText);

    /**
     * 快选择驱动（人群策略：就近、随手可做的事）。
     *
     * @param projectId 项目 ID
     *
     * @param characterId 角色 ID
     *
     * @param gameSecond 决策时刻（可空）
     *
     * @param environmentText 环境变化文本（可空）
     *
     * @return 决策；不适用返回 {@code null}
     */
    CrowdActionView crowdChoiceDrive(long projectId, long characterId, Long gameSecond, String environmentText);

    /**
     * 生理危险驱动（需求跌破危险区时强制行动）。
     *
     * @param projectId 项目 ID
     *
     * @param characterId 角色 ID
     *
     * @param gameSecond 决策时刻（可空）
     *
     * @return 决策；不危险返回 {@code null}
     */
    CrowdActionView dangerDrive(long projectId, long characterId, Long gameSecond);

    /**
     * 概率化驱动（按权重抽一条候选行动）。
     *
     * @param projectId 项目 ID
     *
     * @param characterId 角色 ID
     *
     * @param gameSecond 决策时刻（可空）
     *
     * @return 决策；开关关闭/无候选返回 {@code null}
     */
    CrowdActionView probabilisticDrive(long projectId, long characterId, Long gameSecond);

    /**
     * 落库一条人群行动（写状态 + 事件 + 记忆）。
     *
     * @param projectId 项目 ID
     *
     * @param characterId 角色 ID
     *
     * @param action 决策
     *
     * @param gameSecond 决策时刻（可空）
     */
    void applyCrowdAction(long projectId, long characterId, CrowdActionView action, Long gameSecond);
}
