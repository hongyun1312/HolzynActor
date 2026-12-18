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

/**
 * 打断记录视图（{@code actor_interrupt_record} 的逐列投影）。
 *
 * <p><b>为什么被打断的任务要存文本而不是 planId</b>：恢复对话要回答的是「你刚才在干什么」，
 * 而计划行往往在执行完那一刻就被置成 {@code done}——拿 planId 回查计划表，恢复时读到的
 * 是一条已经结束的计划，语义早就丢了。所以活动/地点是<b>快照文本</b>，
 * {@code planId} 只是「如果有对应计划就带上」的弱关联。</p>
 *
 * <p><b>为什么带过期时刻</b>：「三天前被打断的事」不该在今天被当成待办弹出来。
 * 过期判定必须在提供方（它写 {@code expire_at_game_second}），消费方只比较数值。</p>
 *
 * @param recordId 记录 ID
 *
 * @param projectId 项目 ID
 *
 * @param npcType 智能体类型（{@code special}/{@code ordinary}；可空=历史行）
 *
 * @param npcRef 角色引用（{@code npc:{id}}）
 *
 * @param planId 被打断的计划 ID（可空；通常是 {@code NULL}，见类注释）
 *
 * @param interruptedActivity 被打断的活动文本（可空）
 *
 * @param interruptedLocation 被打断时的地点（可空）
 *
 * @param interruptedAtGameSecond 被打断的游戏时刻（可空）
 *
 * @param expireAtGameSecond 过期游戏时刻（可空=不过期）
 *
 * @param status 状态（{@code active}/{@code restored}/{@code adjusted}/{@code discarded}）
 *
 * @param consumedAtGameSecond 结算游戏时刻（可空=尚未结算）
 */
public record InterruptRecordView(
        Long recordId,
        Long projectId,
        String npcType,
        String npcRef,
        Long planId,
        String interruptedActivity,
        String interruptedLocation,
        Long interruptedAtGameSecond,
        Long expireAtGameSecond,
        String status,
        Long consumedAtGameSecond
) {

    /**
     * 是否已过期（{@code expireAt == null} 视为不过期；{@code now == null} 视为未过期）。
     *
     * @param nowSecond 当前游戏时刻
     *
     * @return true 表示已过期
     */
    public boolean expiredAt(Long nowSecond) {
        if (expireAtGameSecond == null || nowSecond == null) {
            return false;
        }
        return nowSecond >= expireAtGameSecond;
    }
}
