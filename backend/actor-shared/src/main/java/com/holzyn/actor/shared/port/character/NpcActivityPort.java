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

import com.holzyn.actor.shared.dto.character.ActivitySnapshot;
import com.holzyn.actor.shared.dto.character.ActivityUpdateView;

import java.util.List;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 活动状态语义契约（P76）。
 *
 * <p><b>谁提供</b>：{@code npc} 插件（{@code NpcActivityStateService}）。<b>谁消费</b>：map 的沙盘状态同步
 * （行动文本 → 活动状态 → 移动状态）。</p>
 *
 * <p><b>为什么把「映射表」也放进契约</b>：{@code toActivityState} / {@code toMoveState} 不是工具函数，
 * 而是<b>「走路」这件事在系统里的唯一判定</b>（哪些行动文本算移动、移动状态怎么命名）。
 * 沙盘侧原先直接调静态方法，是因为它必须与 npc 侧用同一张表——两处各写一份，就会出现
 * 「npc 认为他在走、沙盘认为他在站」的分裂。契约暴露的正是这张表的<b>判定入口</b>，不是表本身。</p>
 *
 * <p><b>为什么常量也在端口上</b>：{@code idle}/{@code walk}/{@code walking} 是跨模块比较的字面量
 * （沙盘用它判「是否在走」）。只给方法不给常量，调用方就会写 {@code "walk".equals(...)}，
 * 改一处忘一处就静默失效（的 P28 档位常量同一条裁定）。</p>
 */
@FrozenApi(since = "1.2.0", owner = "npc", status = FrozenApi.Status.DRAFT,
        note = "R3-B6；活动状态唯一判定入口（含默认值与移动状态命名）")
public interface NpcActivityPort {

    /** 默认活动状态（无日程/无行动时）。 */
    String DEFAULT_ACTIVITY = "idle";

    /** 活动状态：走路。 */
    String STATE_WALK = "walk";

    /** 移动状态：在走。 */
    String MOVE_STATE_WALKING = "walking";

    /**
     * 项目内全部角色的活动快照（按角色 ID 升序）。
     *
     * @param projectId 项目 ID
     *
     * @return 快照列表（无数据为空列表，永不 {@code null}）
     */
    List<ActivitySnapshot> activityByRef(long projectId);

    /**
     * 行动文本 → 活动状态。
     *
     * @param activityText 行动文本（可空）
     *
     * @return 活动状态（空输入返回 {@link #DEFAULT_ACTIVITY}）
     */
    String toActivityState(String activityText);

    /**
     * 活动状态 → 移动状态。
     *
     * @param activityState 活动状态（可空）
     *
     * @return 移动状态（空输入返回 {@link #DEFAULT_ACTIVITY}）
     */
    String toMoveState(String activityState);

    /**
     * 单个角色的活动状态（{@code actor_state.activity_state}）。
     *
     * @param projectId 项目 ID
     *
     * @param npcRef 角色引用（{@code npc:{id}}）
     *
     * @return 活动状态（无状态行返回 {@link #DEFAULT_ACTIVITY}）
     */
    String activityStateOf(long projectId, String npcRef);

    /**
     * 单个角色的运行态快照（活动状态 + 最近行动 + 日程 JSON）。
     *
     * <p><b>为什么一次给三列</b>：装配情境段时要同时知道「在干什么」「刚做了什么」
     * 「今天的日程」，分三次取会让同一行被读三遍，而且三次之间可能被别的线程改掉。</p>
     *
     * @param projectId 项目 ID
     *
     * @param npcRef 角色引用
     *
     * @return 快照（无状态行返回 {@code null}）
     */
    ActivityUpdateView activityOf(long projectId, String npcRef);

    /**
     * 写入单个角色的活动状态与最近行动（无状态行时静默跳过）。
     *
     * @param projectId 项目 ID
     *
     * @param npcRef 角色引用
     *
     * @param state 活动状态（{@code null}=不动）
     *
     * @param lastAction 最近行动文本（{@code null}=不动）
     */
    void setActivity(long projectId, String npcRef, String state, String lastAction);

    /**
     * 批量写入活动状态（链式反应一次改一群围观者时用）。
     *
     * @param projectId 项目 ID
     *
     * @param updates 更新项列表（空/null 时静默返回）
     */
    void setActivities(long projectId, java.util.List<ActivityUpdateView> updates);

    /**
     * 写入单个角色的「当日计划」原文（{@code actor_state.daily_plan_json}）。
     *
     * <p><b>为什么这个写口必须存在</b>（D10）：计划层（{@code PlanningService.planDay}）把日计划
     * 写进了记忆流（{@code kind=plan}），而 {@code actor_state.daily_plan_json} 这一列**只有读方**
     * （调试全息图、人格投射「习惯与日常」、普通型状态机），没有任何写方——实测世界 A/B 两轮
     * 15/25 个角色的该列<b>全为 NULL</b>。结果就是「角色有自己的日程计划」这个能力在页面上等于不存在。</p>
     *
     * <p>写入口放在活动端口而不是新开一个「计划端口」：这一列与 {@code state}/{@code last_action}
     * 同属 {@code actor_state} 一行，拆两个端口会让同一行的两半由不同服务写（单一写入口原则的反例）。</p>
     *
     * @param projectId 项目 ID
     *
     * @param npcRef 角色引用（{@code npc:{id}}）
     *
     * @param planJson 计划 JSON 原文（空=清空该列）
     */
    void setDailyPlan(long projectId, String npcRef, String planJson);
}
