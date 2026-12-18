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
 * 旧对话消息投影（P125）。
 *
 * <p><b>与 P54 {@link DialogueTurnView} 的区别</b>：那个投影刻意抹平「新对谈 / 旧对话」两代
 * 消息表的差异，只服务「谁说了什么」这类展示与抽取；本投影是旧表的<b>原样读写面</b>——
 * 带 {@code type}（text/action/event）与 {@code role} 位，供 agent 的比赛编排判断
 * 「这条是角色发言还是世界事件情境」，也供 ops 的调试台按 {@code type=event} 筛时间线。</p>
 *
 * <p><b>为什么没有 {@code characterRef}/{@code characterName}</b>：旧表的成员身份就是
 * {@code characterId}；名字由 {@code CharacterQueryPort.nameOf} 解析（已统一口径），
 * 在本投影里再放一份会立刻出现两个「谁说了什么」的版本。</p>
 *
 * @param id 消息 ID
 *
 * @param conversationId 会话 ID
 *
 * @param characterId 说话角色 ID（{@code null}=玩家或系统）
 *
 * @param role 角色位（{@code user} / {@code assistant} / {@code system}）
 *
 * @param type 消息类型（{@code text} / {@code action} / {@code event}）
 *
 * @param content 正文
 *
 * @param rawStream SSE 流式原始增量（{@code few-shot} 抽取要从中取动作/情绪标注；仅旧表有，可空）
 *
 * @param status SSE 状态（{@code streaming} / {@code done} / {@code failed} / {@code stopped}；
 *               {@code stopped}=玩家主动停止，正文是已生成的片段，不是错误）
 *
 * @param createdAt 写入时刻
 */
public record ConversationTurnView(
        Long id,
        Long conversationId,
        Long characterId,
        String role,
        String type,
        String content,
        String rawStream,
        String status,
        LocalDateTime createdAt
) {

    /** Prefix put in front of a world event when it enters the AI context (same value as the entity constant). */
    public static final String EVENT_CONTEXT_PREFIX = "【World event】";

    /**
     * 是否为「世界事件情境」行（{@code type=event}）。
     *
     * @return true=事件行
     */
    public boolean isEvent() {
        return "event".equalsIgnoreCase(type);
    }
}
