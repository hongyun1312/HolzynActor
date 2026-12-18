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

package com.holzyn.actor.shared.port.world;

import com.holzyn.actor.shared.contract.FrozenApi;
import com.holzyn.actor.shared.dto.world.WorldEngineTickStatView;

import java.util.List;

/**
 * 世界引擎 tick 预算统计契约（P2b；表 {@code actor_world_engine_tick_stat} 归 world）。
 *
 * <p><b>谁提供</b>：world。<b>谁消费</b>：agent 的决策台账服务（它负责把各来源决策数
 * 算好后交给本契约落库/查询）。</p>
 *
 * <p>为什么统计写入不留在 agent：这张表记录的是「世界这一轮花了多少 AI 预算」，
 * 属于世界事实；agent 只提供「决策来源计数」，不拥有表。</p>
 */
@FrozenApi(since = "1.3.0", owner = "world", status = FrozenApi.Status.DRAFT,
        note = "P2b；替代 agent 直接注入 ActorWorldEngineTickStatRepository")
public interface WorldEngineTickStatPort {

    /**
     * 落一条 tick 统计。
     *
     * <p><b>口径（D37）</b>：这里的 {@code aiDecisions} 数的是<b>决策</b>（{@code ops.decision_log}
     * 里 source=AI/AI_RETRY 的行），不是<b>行动</b>（{@code act.action_log}）。一次决策可能产出
     * 0 条行动（被规则/门控拦下）或 1 条行动，而一个行动也可能来自非决策路径（骨架、等待计划
     * 到期直执行）。两者数量本来就不该相等——拿 tick 统计去对行动流水会得到莫名的倍差。</p>
     *
     * @param projectId 项目 ID
     *
     * @param gameSecond 本轮推进到的游戏秒
     *
     * @param budgetTotal 本轮预算总量
     *
     * @param budgetUsed 本轮实际消耗
     *
     * @param exhaustedDecisions 预算耗尽降级决策数
     *
     * @param aiDecisions AI 决策数
     *
     * @param fallbackDecisions 程序化兜底决策数
     *
     * @param missingDecisions 决策缺失数
     */
    void record(long projectId, long gameSecond, int budgetTotal, int budgetUsed,
                int exhaustedDecisions, int aiDecisions, int fallbackDecisions, int missingDecisions);

    /**
     * 最近 N 轮统计（最新在前）。
     *
     * @param projectId 项目 ID
     *
     * @param limit 条数上限
     *
     * @return 统计列表（永不为 {@code null}）
     */
    List<WorldEngineTickStatView> recent(long projectId, int limit);
}
