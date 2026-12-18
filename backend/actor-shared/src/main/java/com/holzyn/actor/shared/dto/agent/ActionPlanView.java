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

package com.holzyn.actor.shared.dto.agent;

import java.time.LocalDateTime;

/**
 * 行动计划视图（{@code actor_action_plan} 的只读投影）。
 *
 * <p><b>为什么世界侧需要它</b>：裁决与效果结算过去直接拿 {@code ActorActionPlan} 实体——
 * 于是「计划状态机」在世界侧也能被改（{@code plan.setStatus}），而计划表属于 npc。
 * 视图只给读，写入统一走 {@code ActionPlanCommandPort} / npc 自己的执行服务。</p>
 *
 * <p><b>为什么带 {@code actionJson} 原文而不是解析后的结构</b>：{@code action_json} 的 schema
 * 正在演进（{@code actionType}/{@code type}/{@code params} 多形态并存），裁决层必须按「词表 + 解包」
 * 自己去认。固化一个结构就等于在其中一种形态上钉死。</p>
 *
 * <p><b>为什么同时有 {@code plannedTime} 与 {@code createdAt}</b>：时间线要把计划排到「它打算发生的时刻」，
 * 而排程时刻可能为空（旧形态计划），此时展示创建时间——两个字段都在契约里，由消费方决定回退。</p>
 *
 * @param planId 计划 ID
 *
 * @param characterId 角色 ID（可空：历史脏行）
 *
 * @param actionJson 决策 JSON 原文（可空）
 *
 * @param triggerType 触发类型（{@code manual}/{@code initiative}/{@code scheduled}…）
 *
 * @param status 计划状态（{@code planned}/{@code executing}/{@code done}/{@code cancelled}…）
 *
 * @param plannedTime 计划执行时刻（可空）
 *
 * @param eventId 来源事件 ID（可空；效果写入时要挂到该事件下）
 *
 * @param createdAt 创建时刻
 *
 * @param conversationId 触发会话 ID（可空；对话触发时指向 {@code actor_conversation}）
 *
 * @param plannedGameSecond 计划执行游戏时刻（可空；等待类计划的到点依据，与 {@code plannedTime} 并存）
 *
 * @param executedAt 实际开始执行时刻（可空=尚未执行）
 *
 * @param verdict 裁决结论（{@code success}/{@code partial}/{@code fail}；可空=未裁决）
 *
 * @param reasonCode 裁决原因码（可空；如 {@code ACTION_TEXT_EMPTY}/{@code ROUTE_BLOCKED}）
 */
public record ActionPlanView(
        Long planId,
        Long characterId,
        String actionJson,
        String triggerType,
        String status,
        LocalDateTime plannedTime,
        Long eventId,
        LocalDateTime createdAt,
        Long conversationId,
        Long plannedGameSecond,
        LocalDateTime executedAt,
        String verdict,
        String reasonCode
) {

    /**
 * 兼容构造：8 列形态（本记录最初提交时的形状）。
     *
     * <p>保留它是为了让既有构造点（world 侧时间线/裁决）零改动编译——它们要的列没变，
     * 只是契约在同一张投影上补了 5 列。不带默认值的 record 一旦加列，所有构造点都会红，
     * 而其中大部分只是想搬「原有那 8 列」。</p>
     *
     * @param planId 计划 ID
     *
     * @param characterId 角色 ID
     *
     * @param actionJson 决策 JSON 原文
     *
     * @param triggerType 触发类型
     *
     * @param status 计划状态
     *
     * @param plannedTime 计划执行时刻
     *
     * @param eventId 来源事件 ID
     *
     * @param createdAt 创建时刻
     */
    public ActionPlanView(Long planId, Long characterId, String actionJson, String triggerType,
                          String status, LocalDateTime plannedTime, Long eventId, LocalDateTime createdAt) {
        this(planId, characterId, actionJson, triggerType, status, plannedTime, eventId, createdAt,
                null, null, null, null, null);
    }
}
