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

package com.holzyn.actor.shared.dto.dialogue;

import java.time.LocalDateTime;

/**
 * 旧对话会话投影（P125 {@code ConversationPort} 的只读面）。
 *
 * <p><b>为什么是「旧对话」</b>：本仓有两代会话表——新对谈 {@code actor_talk_session}（P54
 * {@code DialoguePort}，按 {@code character_ref} 认人）与旧对话 {@code actor_dialogue}
 * （本投影，按 {@code character_id} 认人 + 支持 NPC 内群）。agent 的扮演/记忆/事件路由与
 * ops 的调试台读的仍是旧表；两代表的结构不同、变更节奏也不同，合成一个投影只会让
 * 「新表加了字段」变成旧表调用方的编译错误。</p>
 *
 * <p><b>为什么带 {@code status}/{@code conversationType}</b>：NPC 内群靠这两个字段区分
 * 「常规会话」与「无玩家自发闲聊的承载会话」，并在一轮收尾后置 {@code archived}；
 * 少了它们，消费方就无法判断「这条会话还能不能继续用」，只能再查一次库。</p>
 *
 * @param id 会话 ID
 *
 * @param projectId 归属项目 ID
 *
 * @param userId 归属用户 ID
 *
 * @param mode 模式（{@code single} / {@code group}）
 *
 * @param title 标题
 *
 * @param location 对话所在地文本（空=远程通讯）
 *
 * @param locationId 归一化地点 ID（可空）
 *
 * @param gameTimeText 对话发生时的世界时间快照
 *
 * @param worldEventEnabled 是否启用世界事件注入（0/1，可空）
 *
 * @param conversationType 会话类型（{@code null}=常规；{@code npc_group}=地点 NPC 内群）
 *
 * @param status 会话状态（{@code active} / {@code archived}）
 *
 * @param playerParticipatedAt 玩家参与时刻（可空=纯 NPC 内群）
 *
 * @param lastMessageAt 最后消息时刻（列表排序用，可空）
 *
 * @param createdAt 创建时刻
 *
 * @param updatedAt 更新时刻
 */
public record ConversationView(
        Long id,
        Long projectId,
        Long userId,
        String mode,
        String title,
        String location,
        Long locationId,
        String gameTimeText,
        Integer worldEventEnabled,
        String conversationType,
        String status,
        LocalDateTime playerParticipatedAt,
        LocalDateTime lastMessageAt,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
}
