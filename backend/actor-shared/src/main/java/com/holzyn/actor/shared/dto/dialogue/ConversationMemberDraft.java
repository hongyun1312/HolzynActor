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
 * 加入一位旧对话成员的入参（P125）。
 *
 * <p><b>为什么 {@code memberType} 与 {@code memberName} 都在</b>：普通居民（{@code common}）
 * 没有角色行，名称只能靠快照；特殊角色（{@code special}）快照可空、名字由角色表解析。
 * 两个字段一起给，实现才能对两种成员用同一张表、同一段 UPSERT 逻辑。</p>
 *
 * @param conversationId 会话 ID
 *
 * @param characterId 成员对象 ID
 *
 * @param memberType 成员类型（可空=special）
 *
 * @param memberName 名称快照（可空）
 */
public record ConversationMemberDraft(
        Long conversationId,
        Long characterId,
        String memberType,
        String memberName
) {
}
