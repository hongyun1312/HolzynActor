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
import com.holzyn.actor.shared.port.agent.SpaceDecisionPort;


/**
 * 「此刻可发生空间」的维护与渲染契约（P121）。
 *
 * <p><b>它是什么</b>：角色的空间文档（{@code actor_growth_space}）有三件事与「怎么选」无关——
 * 保证存在（{@link #ensureSpace}）、渲染成提示词段（{@link #spaceSegment}）、以及世界侧的
 * 定期维护（{@link #periodicRecompute} / {@link #triggerRegenerate}）。再加一件记账：
 * 「这条决策落在空间内还是空间外」（{@link #recordDecisionInSpace}）。</p>
 *
 * <p><b>为什么与 {@link SpaceDecisionPort} 分开</b>：选哪件事（一次语义判定）与「空间存在/何时重算/
 * 怎么渲染」是两个变化速率不同的关注点——前者每加一个场景就动一次，后者跟世界时钟走。
 * 合成一个端口，任何一侧加宽都会逼另一侧的调用方重新编译（agent 侧有四个类只用维护面）。</p>
 *
 * <p><b>零阻断</b>：所有方法都不抛异常。空间是「让行动有场景」的增强项，它挂了不该让决策/推进停摆。</p>
 */
@FrozenApi(since = "1.2.0", owner = "growth", status = FrozenApi.Status.DRAFT,
        note = "P121；B8 收尾替代 agent 直接持有 GrowthSpaceService（4 个调用类）")
public interface GrowthSpacePort {

    /** 重算触发器：LOD 升档（认知焦点扩大 → 空间重算）。 */
    String TRIGGER_LOD_PROMOTE = "LOD_PROMOTE";

    /**
     * 保证该角色的空间存在且有效（缺失/TTL 过期 → 按 LOD 生成；有效则零成本复用）。
     *
     * @param projectId 项目 ID
     *
     * @param npcRef 角色引用（{@code npc:{id}}）
     *
     * @param gameSecond 当前游戏秒（可空=按实现口径兜底）
     */
    void ensureSpace(long projectId, String npcRef, Long gameSecond);

    /**
     * 渲染「此刻可发生空间」提示词段。
     *
     * @param projectId 项目 ID
     *
     * @param npcRef 角色引用（{@code npc:{id}}）
     *
     * @param gameSecond 当前游戏秒（可空）
     *
     * @return 段文本（无空间/失败返回空串，永不 {@code null}）
     */
    String spaceSegment(long projectId, String npcRef, Long gameSecond);

    /**
     * 记账：这条决策落在空间内（行动文本与空间文档的 possible_actions 对得上）还是空间外。
     *
     * @param projectId 项目 ID
     *
     * @param npcRef 角色引用（{@code npc:{id}}）
     *
     * @param actionDetail 行动描述
     *
     * @return true=落在空间内
     */
    boolean recordDecisionInSpace(long projectId, String npcRef, String actionDetail);

    /**
     * 按触发器重算空间（如 LOD 升档）。
     *
     * @param projectId 项目 ID
     *
     * @param npcRef 角色引用（{@code npc:{id}}）
     *
     * @param trigger 触发器码（{@link #TRIGGER_LOD_PROMOTE} 等；未知码按实现的最保守口径处理）
     *
     * @param gameSecond 当前游戏秒（可空）
     */
    void triggerRegenerate(long projectId, String npcRef, String trigger, Long gameSecond);

    /**
     * 世界侧定期兜底重算（TTL 过期/缺失批量重建；幂等，可异步调用）。
     *
     * @param projectId 项目 ID
     *
     * @param gameSecond 当前游戏秒（可空）
     */
    void periodicRecompute(long projectId, Long gameSecond);
}
