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

package com.holzyn.actor.shared.port.decision;

import com.holzyn.actor.shared.contract.FrozenApi;
import com.holzyn.actor.shared.dto.character.CharacterProfileView;

/**
 * 决策台账契约（P153；P2a 世界推进端口化）。
 *
 * <p><b>为什么与 {@code DecisionLedgerQueryPort} 分开</b>：后者是只读查询端口，消费方是
 * ops 的时间轴审计；本契约两个方法都<b>写</b>（tick 统计 + 决策缺失留痕）。把写面塞进
 * 查询端口，会让一次「看审计」的调用也可能写台账，也让 ops 看见它不该调的方法。</p>
 *
 * <p><b>为什么 {@code recordMissing} 收 {@link CharacterProfileView}</b>：它已经是 shared
 * 契约，且缺失留痕要写角色 id/姓名进编年史；换成裸 id 会让提供方再查一次档案，出现第二份
 * 「角色是谁」的事实。</p>
 *
 * <p><b>异常语义</b>：实现内部按现有服务逻辑吞掉统计/编年史失败（台账是观测旁路，不阻断
 * 推进）；调用方仍保留 try/catch 隔离。端口不声明受检异常。</p>
 */
@FrozenApi(since = "1.2.0", owner = "agent", status = FrozenApi.Status.DRAFT,
        note = "P153；世界 tick 预算统计与决策缺失留痕")
public interface DecisionLedgerPort {

    /**
     * 持久化本轮推进的预算统计。
     *
     * @param projectId 项目 ID
     *
     * @param fromSecond 本轮推进起始游戏秒（含；可空）
     *
     * @param toSecond 本轮推进到的游戏秒（不含，作为窗口上界）
     *
     * @param budgetTotal 本 tick AI 预算总量
     *
     * @param budgetUsed 本 tick 实际 AI 预算消耗数
     */
    void persistTickStat(long projectId, Long fromSecond, Long toSecond,
                         int budgetTotal, int budgetUsed);

    /**
     * 决策缺失留痕（写台账行 + 编年史显式「该时段无决策」，不伪造活动文本）。
     *
     * @param projectId 项目 ID
     *
     * @param character 角色档案视图（非空）
     *
     * @param gameSecond 决策感知时刻（游戏秒）
     *
     * @param reason 缺失原因
     */
    void recordMissing(long projectId, CharacterProfileView character,
                       long gameSecond, String reason);
}
