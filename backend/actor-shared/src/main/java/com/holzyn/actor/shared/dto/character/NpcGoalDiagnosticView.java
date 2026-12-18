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
 * 角色目标的诊断投影（入边批次；P108 的载荷）。
 *
 * <p><b>谁提供</b>：{@code npc} 插件（{@code actor_character_goal} 一行）。
 * <b>谁消费</b>：{@code ops} 的两处——开发者模式「全息详情」的目标块（要 {@code title/description}
 * 全文），以及漂移指标的目标一致率（只要 {@code status} 分布）。</p>
 *
 * <p><b>为什么不复用 {@link CharacterGoalView}</b>：那个视图只有
 * {@code title/status/priority} 三列，是 memory 与 world 判断「这个人现在想干什么」用的；
 * 目标块的调试页面要看见 {@code description} 原文、完成时刻与创建时刻（「为什么这条没被标 done」
 * 只能从时间与描述里看出来）。加宽那个视图会打断它自己的构造点与消费者，按读者裁剪。</p>
 *
 * @param goalId 目标 ID
 *
 * @param title 目标标题
 *
 * @param description 目标描述（可空）
 *
 * @param status 状态（{@code active}/{@code done}/{@code abandoned}；历史行可空，按 {@code active} 读）
 *
 * @param priority 优先级（可空）
 *
 * @param finishedAt 完成时刻（可空）
 *
 * @param createdAt 创建时刻（可空）
 */
public record NpcGoalDiagnosticView(
        Long goalId,
        String title,
        String description,
        String status,
        Integer priority,
        LocalDateTime finishedAt,
        LocalDateTime createdAt
) {
}
