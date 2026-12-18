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
 * 新建旧对话会话的入参（P125）。
 *
 * <p><b>为什么用 record 而不是让调用方传实体</b>：会话表的 15 个列里，创建时真正由调用方决定的
 * 只有「谁的、哪个项目、什么模式、什么类型、标题与地点」；剩下的（{@code status=active}、
 * {@code lastMessageAt=null}、时间戳）是表的默认语义。让调用方 new 实体，这些默认值就会被
 * 复制到每个创建点，改一处默认值要改遍所有调用方。</p>
 *
 * @param projectId 归属项目 ID
 *
 * @param userId 归属用户 ID
 *
 * @param mode 模式（{@code single} / {@code group}）
 *
 * @param title 标题（可空）
 *
 * @param location 所在地文本（可空=远程通讯）
 *
 * @param locationId 归一化地点 ID（可空）
 *
 * @param gameTimeText 世界时间快照（可空）
 *
 * @param conversationType 会话类型（{@code null}=常规；{@code npc_group}=NPC 内群）
 */
public record ConversationDraft(
        Long projectId,
        Long userId,
        String mode,
        String title,
        String location,
        Long locationId,
        String gameTimeText,
        String conversationType
) {
}
