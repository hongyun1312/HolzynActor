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
 * 旧对话成员投影（P125）。
 *
 * <p><b>为什么 {@code memberType} 必带</b>： 起成员分成 {@code special}（有角色卡的 NPC）
 * 与 {@code common}/{@code crowd}（普通居民，只有名称快照）。群聊编排要按类型决定
 * 「渲染角色卡」还是「只渲染名字」，缺了这个字段消费方只能回去查角色档案——而普通居民
 * 在角色表里根本没有行，查出来是空，判定就静默错了。</p>
 *
 * @param id 成员行 ID
 *
 * @param conversationId 会话 ID
 *
 * @param characterId 成员对象 ID（{@code special}→角色 ID；{@code common}→居民 ID）
 *
 * @param memberType 成员类型（{@code special} / {@code common}；历史值 {@code crowd} 由实现归一）
 *
 * @param memberName 名称快照（可空：{@code special} 由角色表解析）
 *
 * @param joinTime 加入时刻
 */
public record ConversationMemberView(
        Long id,
        Long conversationId,
        Long characterId,
        String memberType,
        String memberName,
        LocalDateTime joinTime
) {
}
