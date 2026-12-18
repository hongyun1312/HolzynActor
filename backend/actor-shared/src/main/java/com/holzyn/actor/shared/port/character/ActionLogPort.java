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

import com.holzyn.actor.shared.dto.character.ActionLogView;

import java.time.LocalDateTime;
import java.util.List;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 行动日志只读契约（P06）。
 *
 * <p><b>为什么单独一个端口</b>：{@code actor_action_log} 是「已经发生」的流水，
 * {@code actor_action_plan} 是「打算发生」的排程。时间线两个都要，但两者的写入口、
 * 生命周期、保留策略完全不同——合成一个端口只会让「谁往日志里写」变得含糊。</p>
 *
 * <p><b>为什么不提供按单个计划查</b>：现有调用方（时间线）按角色批量取，
 * 「按计划查日志」还没有真实消费者。契约按调用方开，不按可能的需要开。</p>
 */
@FrozenApi(since = "1.2.0", owner = "npc", status = FrozenApi.Status.DRAFT,
        note = "第 141 次；世界时间线需要行动流水（actor_action_log）；"
                + "第 150 次补单角色/单计划查询与 recordActionLog（agent 侧执行器收口）")
public interface ActionLogPort {

    /**
     * 一批角色的行动日志（按发生时刻倒序）。
     *
     * @param characterIds 角色 ID 列表（空集合返回空列表）
     *
     * @return 日志视图列表（永不 {@code null}）
     */
    List<ActionLogView> logsOfCharacters(List<Long> characterIds);

    /**
     * 某角色的行动流水（按发生时刻倒序）。
     *
     * @param characterId 角色 ID
     *
     * @return 日志视图列表（永不 {@code null}）
     */
    List<ActionLogView> logsOfCharacter(long characterId);

    /**
     * 某角色某计划的行动流水（按发生时刻倒序）。
     *
     * <p>一个计划可能落多条日志（执行过程分期记录），所以是按计划「过滤」而非「取一条」。</p>
     *
     * @param characterId 角色 ID
     *
     * @param planId 计划 ID
     *
     * @return 日志视图列表（永不 {@code null}）
     */
    List<ActionLogView> logsOfCharacterAndPlan(long characterId, long planId);

    /**
     * 追加一条行动流水，返回主键。
     *
     * <p><b>为什么执行器不自己写这张表</b>：{@code actor_action_log} 归目标计划域所有，
     * 日志行的 {@code log_time} 缺省、{@code created_at} 兜底、{@code decision_source} 的合法集合
     * 都在提供方一侧；让每个执行器各自 {@code new} 一遍，迟早出现两套缺省值。</p>
     *
     * @param characterId 角色 ID
     *
     * @param planId 所属计划 ID（可空）
     *
     * @param summary 摘要
     *
     * @param detail 详情（可空）
     *
     * @param decisionSource 决策来源（可空）
     *
     * @param logTime 发生时刻（可空=由提供方取当前时刻）
     *
     * @return 日志 ID
     */
    Long recordActionLog(long characterId, Long planId, String summary, String detail,
                         String decisionSource, LocalDateTime logTime);
}
