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
 * 角色长期目标视图（来自 {@code actor_character_goal}）。
 *
 * <p>只带「渲染长期目标一行」要用的三列。排序依据（priority）留在调用方：
 * 不同用途对「目标该按什么排」的回答不同（基线渲染按优先级，计划生成按创建时间），
 * 排序塞进视图就等于把一种用法钉死。</p>
 *
 * @param title 目标标题（可空）
 *
 * @param description 目标描述（可空）
 *
 * @param priority 优先级（可空=3）
 *
 * @param goalId 目标 ID（可空：只做渲染的调用方不关心）
 *
 * @param projectId 项目 ID（可空）
 *
 * @param agentRef 角色引用（可空）
 *
 * @param status 目标状态（{@code active}/{@code done}/{@code blocked}/{@code abandoned}…）
 *
 * @param finishedAt 结束时刻（可空；仅 {@code done}/{@code abandoned} 有值）
 *
 * @param progressGameDay 最近进展的游戏日（可空；生命周期扫描据此判停滞）
 *
 * @param blockedReason 卡住/放弃原因（可空）
 *
 * @param createdAt 创建时刻（可空；摘要排序的次级键）
 */
public record CharacterGoalView(
        String title,
        String description,
        Integer priority,
        Long goalId,
        Long projectId,
        String agentRef,
        String status,
        LocalDateTime finishedAt,
        Long progressGameDay,
        String blockedReason,
        LocalDateTime createdAt
) {

    /**
 * 兼容构造：3 列渲染形态。
     *
     * <p>基线注入/长期目标渲染只要标题/描述/优先级；生命周期扫描与目标 CRUD 要整行。
     * 同一张表的两种投影共用一个 record，是为了不让「目标是什么」在契约层出现两处定义。</p>
     *
     * @param title 目标标题
     *
     * @param description 目标描述
     *
     * @param priority 优先级
     */
    public CharacterGoalView(String title, String description, Integer priority) {
        this(title, description, priority, null, null, null, null, null, null, null, null);
    }
}
