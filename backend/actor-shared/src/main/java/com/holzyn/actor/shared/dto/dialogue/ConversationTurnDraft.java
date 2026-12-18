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

/**
 * 追加一条旧对话消息的入参（P125）。
 *
 * <p><b>为什么 {@code type} 可空</b>：绝大多数消息是 {@code text}，只有世界事件注入写
 * {@code event}、行动叙述写 {@code action}。让每个调用方都显式传 `"text"` 只会制造
 * 拼写错误的机会——空值由实现按表默认 {@code text} 归一。</p>
 *
 * @param conversationId 会话 ID
 *
 * @param characterId 说话角色 ID（{@code null}=玩家或系统）
 *
 * @param role 角色位（{@code user} / {@code assistant} / {@code system}）
 *
 * @param type 消息类型（可空=text）
 *
 * @param content 正文
 */
public record ConversationTurnDraft(
        Long conversationId,
        Long characterId,
        String role,
        String type,
        String content
) {
}
