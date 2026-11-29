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

package com.holzyn.actor.shared.view;

/**
 * 一行物品流水（P4 资源账本对账读模型；{@code eco.item_ledger} 的只读投影）。
 *
 * <p><b>为什么连 {@code idempotencyKey} 一起出来</b>：对账的核心不是「量对不对」，而是
 * 「这一笔是谁让它发生的」。效果链路的键是 {@code plan:{planId}:op:{i}}，
 * 它是「一次行动 → 一条账」的唯一线索：有了它才能回答
 * 「这条消耗对应哪条计划的第几条效果」，也才能发现「账上有、计划上没落」的孤行。</p>
 *
 * <p><b>为什么 {@code gameSecond} 可空</b>：账本列本身可空（历史行与腐坏 settle 的早期形态）。
 * 用 {@code Long} 而不是 {@code 0} 兜底，是为了让「不知道什么时候发生的」与「发生在第 0 秒」
 * 在数据上不混为一谈。</p>
 *
 * @param id 账本行 ID
 *
 * @param itemKey 物品键
 *
 * @param qtyDelta 世界层面净增减（产出 +qty、消耗 −qty、转移 0；方向由 from/to 表达）
 *
 * @param fromRef 来源持有者（可空=无来源产出）
 *
 * @param toRef 目标持有者（可空=消耗/销毁）
 *
 * @param reason 原因（{@code trade}/{@code craft}/{@code consume}/{@code decay}/…）
 *
 * @param idempotencyKey 幂等键（可空；{@code plan:{id}:op:{i}} 形态可反查意图）
 *
 * @param eventId 来源事件 ID（可空）
 *
 * @param gameSecond 发生游戏秒（可空）
 */
public record ItemFlowView(
        Long id,
        String itemKey,
        int qtyDelta,
        String fromRef,
        String toRef,
        String reason,
        String idempotencyKey,
        Long eventId,
        Long gameSecond
) {
}
