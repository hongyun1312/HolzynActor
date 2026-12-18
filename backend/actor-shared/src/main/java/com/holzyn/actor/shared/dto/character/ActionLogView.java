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

import com.holzyn.actor.shared.dto.agent.ActionPlanView;
import java.time.LocalDateTime;

/**
 * 行动执行日志视图（{@code actor_action_log} 的只读投影）。
 *
 * <p><b>为什么不并进 {@link ActionPlanView}</b>：日志是「已经发生」的流水，
 * 计划是「打算发生」的排程，两张表、两种生命周期。合成一个「行动」视图会让时间线
 * 不得不在同一批数据里猜哪条是承诺、哪条是事实。</p>
 *
 * <p><b>为什么只给 {@code summary}/{@code detail}</b>：时间线对日志要的是一句人话；
 * {@code decisionSource} 之类的实现细节属于诊断面板，不属于世界叙事。</p>
 *
 * @param logId 日志 ID
 *
 * @param characterId 角色 ID（可空：历史脏行）
 *
 * @param logTime 发生时刻
 *
 * @param summary 摘要（可空）
 *
 * @param detail 详情（可空；摘要为空时回退展示）
 *
 * @param planId 所属计划 ID（可空；非计划驱动的行动日志没有它）
 *
 * @param decisionSource 决策来源（可空；{@code ai}/{@code fallback}/{@code rule}…，诊断用）
 *
 * @param createdAt 落库时刻（可空；与 {@code logTime} 不同——后者是「发生」时间）
 */
public record ActionLogView(
        Long logId,
        Long characterId,
        LocalDateTime logTime,
        String summary,
        String detail,
        Long planId,
        String decisionSource,
        LocalDateTime createdAt
) {

    /**
 * 兼容构造：5 列形态。
     *
     * <p>让既有构造点（world 时间线只渲染摘要/详情）零改动，同时给管理端与执行器
     * 补上计划归属与决策来源。</p>
     *
     * @param logId 日志 ID
     *
     * @param characterId 角色 ID
     *
     * @param logTime 发生时刻
     *
     * @param summary 摘要
     *
     * @param detail 详情
     */
    public ActionLogView(Long logId, Long characterId, LocalDateTime logTime,
                         String summary, String detail) {
        this(logId, characterId, logTime, summary, detail, null, null, null);
    }
}
