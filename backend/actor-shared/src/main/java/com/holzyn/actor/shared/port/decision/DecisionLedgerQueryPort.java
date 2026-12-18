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

import com.holzyn.actor.shared.dto.decision.DecisionLogView;

import java.util.List;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 决策账本查询契约（P142）。
 *
 * <p><b>消费者</b>：时间轴审计（ops 的 {@code TemporalAuditService}）——它要按游戏日窗口
 * 把账本整段拉出来做因果链、行为分布、记忆衰减三类度量。审计的判据是<b>「账本里写下的动作」</b>，
 * 不是「解析出来的目标」，所以它必须拿到原始行而不是聚合结果。</p>
 *
 * <p><b>为什么按游戏日区间而不是按任意条件</b>：账本表按 {@code game_day} 建索引，
 * 审计的每一次度量都以「最近 N 天」为单位；开成通用过滤（角色 + 时间 + 来源）会让
 * 调用方每次都要自己拼三个条件，而这些条件在账本里只有一种正确用法。</p>
 *
 * <p><b>为什么返回投影而不是实体</b>：见 {@link DecisionLogView}——审计是只读的，
 * 实体带 JPA 生命周期，交出去就有被 {@code save} 的可能。</p>
 */
@FrozenApi(since = "1.3.0", owner = "agent", status = FrozenApi.Status.DRAFT,
        note = "P142；ops 时间轴审计按游戏日窗口读决策账本（只读投影）")
public interface DecisionLedgerQueryPort {

    /**
     * 按游戏日区间取账本行（含两端；按 {@code id} 升序＝写入顺序）。
     *
     * <p><b>为什么区间含两端</b>：审计窗口是「最近 N 个完整游戏日」，
     * 端点写错一天会让「今天」与「昨天」的样本错位，而这类错位在结果里看不出来。</p>
     *
     * @param projectId 项目 ID
     *
     * @param fromGameDay 起始游戏日（含；自纪元起的天数）
     *
     * @param toGameDay   结束游戏日（含）
     *
     * @return 账本行列表（可能为空，永不 {@code null}；区间反序时返回空）
     */
    List<DecisionLogView> logsBetweenGameDays(long projectId, long fromGameDay, long toGameDay);
}
