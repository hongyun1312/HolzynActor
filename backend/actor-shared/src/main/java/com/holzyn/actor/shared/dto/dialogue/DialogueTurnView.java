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
 * 一条对话消息投影（P54 的只读投影）。
 *
 * <p><b>谁提供</b>：dialogue（新对谈 {@code actor_talk_message} 与旧对话 {@code actor_dialogue_message}
 * 两套消息表）。<b>谁消费</b>：world（对话抽取读最近 N 轮、时间线把 {@code type=event} 的消息画成
 * 「世界事件」节点）。</p>
 *
 * <p><b>为什么把两套表压成一个形状</b>：新对谈按 {@code character_ref} 认人，旧对话按
 * {@code character_id} 认人；消费方只想「谁说了什么」，不想为「这是哪一代消息表」写两个分支。
 * 差异（ref↔id 互转、角色名解析、{@code type} 过滤）全部在提供方完成。</p>
 *
 * <p><b>为什么带 {@code characterName}</b>：对话抽取要把消息渲染成「张三：……」的文本行。名字解析
 * 对提供方是一次主键查询，对消费方却要跨模块读档案表——把名字放进投影，消费方就不必再为了
 * 拼一行提示词去依赖 npc 的档案仓储。</p>
 *
 * <p><b>为什么 {@code characterId} 与 {@code characterRef} 都给</b>：时间线节点要回填
 * {@code characterId}（前端按 ID 跳档案），抽取链路按 ref 认人；只给一种就会逼消费方反解另一种。</p>
 *
 * @param id 消息 ID
 *
 * @param conversationId 会话 ID（新对谈为 {@code session_id}，旧对话为 {@code conversation_id}）
 *
 * @param characterId 说话角色 ID（{@code null}=玩家或系统）
 *
 * @param characterRef 说话角色引用（{@code null}=玩家或系统）
 *
 * @param characterName 说话角色显示名（{@code null}=玩家或系统；解析不到时为 {@code "角色"}）
 *
 * @param role 角色位（{@code user} / {@code assistant} / {@code group} / {@code system}）
 *
 * @param content 正文
 *
 * @param createdAt 消息写入时间（真实时间）
 */
public record DialogueTurnView(
        Long id,
        Long conversationId,
        Long characterId,
        String characterRef,
        String characterName,
        String role,
        String content,
        LocalDateTime createdAt
) {
}
