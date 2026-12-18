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

import com.holzyn.actor.shared.dto.character.CharacterGoalView;

import java.util.List;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 角色种子目标写入契约（入边批次 · growth 段；P112）。
 *
 * <p><b>谁提供</b>：{@code npc} 插件（{@code actor_character_goal} 表）。
 * <b>谁消费</b>：{@code growth} 的 {@code PersonaService}——人物档案 ⑤ 维（价值观/人生目标/当前目标）
 * 落库后，要把它同步成目标表的行。</p>
 *
 * <p><b>为什么是一个动词而不是 upsert + delete 两个</b>：档案 ⑤ 维是<b>全量声明</b>——
 * 「这个人现在的人生目标和当前目标是这几条」。同步的语义天然是「让目标表与这份声明一致」：
 * 声明里有而表里没有的插入，表里有而声明里没有的（且确属种子行）软删。
 * 拆成两个动词会让调用方负责「哪些该删」的判断，而那正是另一半 bug 的来源
 * （历史事故：只 upsert 不删除 → 档案删掉的目标在表里永远 `deleted=0`，孤儿目标被下游当成真实意图）。</p>
 *
 * <p><b>为什么只有「种子」</b>：目标表里还有运行期目标（AI 规划、用户手动添加），
 * 它们是另一个写入方的事实，档案同步<b>不得</b>碰。判定口径是「priority∈{2,4} 且 description==title」
 * ——档案落库时写的就是这个特征，运行期目标天然不匹配。这条规则必须留在提供方，
 * 否则每个调用方都要重新实现一遍「怎么认出种子行」。</p>
 *
 * <p><b>为什么软删而不是物理删</b>：全库查询口径是 {@code AndDeleted(..., 0)}，
 * 软删既能让目标消失，又保留「这条目标曾经存在过」的痕迹（记忆与审计链会引用它）。</p>
 */
@FrozenApi(since = "1.2.0", owner = "npc", status = FrozenApi.Status.DRAFT,
        note = "P112；growth 的人物档案 ⑤ 维 → 目标表的种子同步；"
                + "第 150 次补读面四个查询与写面六个命名动词（agent 侧规划/反思收口）")
public interface CharacterGoalPort {

    /**
     * 把「档案里的人生目标 / 当前目标」同步到目标表（幂等）。
     *
     * <p>人生目标按 priority=2 落库、当前目标按 priority=4；两者都写 {@code description=title}
     * 作为种子特征。已存在同名目标（任意优先级）时不重复插入。</p>
     *
     * @param projectId 项目 ID
     *
     * @param agentRef 角色引用（{@code npc:{id}}）
     *
     * @param lifeGoals 人生目标标题（可空/可空列表）
     *
     * @param currentGoals 当前目标标题（可空/可空列表）
     */
    void syncSeedGoals(long projectId, String agentRef, List<String> lifeGoals, List<String> currentGoals);

    // ==================== 读面（agent 侧规划/反思收口） ====================

    /**
     * 单条目标（含已软删的：软删行仍在表里，调用方按 {@code status}/{@code deleted} 自行判断）。
     *
     * @param goalId 目标 ID
     *
     * @return 目标视图；不存在返回 {@code null}
     */
    CharacterGoalView goalOf(long goalId);

    /**
     * 某角色的未删目标（按创建时刻倒序）。
     *
     * @param projectId 项目 ID
     *
     * @param agentRef 角色引用（{@code npc:{id}}）
     *
     * @return 目标视图列表（永不 {@code null}）
     */
    List<CharacterGoalView> goalsOfAgent(long projectId, String agentRef);

    /**
     * 某角色指定状态的未删目标（按创建时刻倒序）。
     *
     * <p>状态过滤单独开一个动词而不是让调用方拿到全量再筛：目标生成前要先判「已有 active 就跳过」，
     * 那是一次「存在性」查询，把全量搬到内存去判纯粹是浪费。</p>
     *
     * @param projectId 项目 ID
     *
     * @param agentRef 角色引用
     *
     * @param status 目标状态
     *
     * @return 目标视图列表（永不 {@code null}）
     */
    List<CharacterGoalView> goalsOfAgentInStatus(long projectId, String agentRef, String status);

    /**
     * 某项目全部未删目标（按 id 升序；生命周期扫描用）。
     *
     * @param projectId 项目 ID
     *
     * @return 目标视图列表（永不 {@code null}）
     */
    List<CharacterGoalView> goalsOfProject(long projectId);

    // ==================== 写面（命名动词，一表一入口） ====================

    /**
     * 新建目标（状态 {@code active}）。
     *
     * <p>优先级在提供方钳制到 1~5：调用方（AI 生成、用户手动）都可能给出越界值，
     * 让每个调用方各写一遍 {@code Math.max(1, Math.min(5, ...))} 就会出现「有的地方钳、有的地方不钳」。</p>
     *
     * @param projectId 项目 ID
     *
     * @param agentRef 角色引用
     *
     * @param title 标题（必填；超 200 字符由提供方截断）
     *
     * @param description 描述（可空）
     *
     * @param priority 优先级（可空=3）
     *
     * @param status 初始状态（可空={@code active}）
     *
     * @return 目标 ID
     */
    Long createGoal(long projectId, String agentRef, String title, String description,
                    Integer priority, String status);

    /**
     * 人工改写状态/标题/优先级（{@code null}=该列不动）。
     *
     * <p><b>状态变更的连带列在提供方处理</b>：{@code active} 清 {@code finished_at}/{@code blocked_reason}，
     * {@code blocked} 清 {@code finished_at} 并补缺省原因。这条规则必须只有一份，
     * 否则「手动标回 active 但 finished_at 还在」会让摘要把已完成的目标当进行中注入。</p>
     *
     * @param goalId 目标 ID
     *
     * @param status 新状态（可空=不改）
     *
     * @param title 新标题（可空=不改）
     *
     * @param priority 新优先级（可空=不改）
     */
    void updateGoal(long goalId, String status, String title, Integer priority);

    /**
     * 软删目标（{@code deleted=1}）。
     *
     * @param goalId 目标 ID
     */
    void softDeleteGoal(long goalId);

    /**
     * 记录「有进展」（刷新 {@code progress_game_day}；若此前卡住则一并回到 {@code active} 并清原因）。
     *
     * @param goalId 目标 ID
     *
     * @param progressGameDay 进展游戏日
     */
    void markGoalProgress(long goalId, long progressGameDay);

    /**
     * 标记卡住（{@code → blocked}）。
     *
     * @param goalId 目标 ID
     *
     * @param blockedReason 原因（可空=保留原值/补缺省）
     */
    void markGoalBlocked(long goalId, String blockedReason);

    /**
     * 标记放弃（{@code → abandoned}），同时写原因与结束时刻。
     *
     * @param goalId 目标 ID
     *
     * @param blockedReason 原因
     */
    void markGoalAbandoned(long goalId, String blockedReason);
}
