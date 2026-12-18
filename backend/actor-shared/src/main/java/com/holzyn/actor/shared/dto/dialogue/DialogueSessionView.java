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
 * 新对谈会话投影（P54 {@code DialoguePort#sessionsOfProject} 的只读面）。
 *
 * <p><b>为什么不是 {@link DialogueConversationView}</b>：那个投影只服务「启动期回填缺失地点」
 * 一件事（四列足够）。{@code ops} 的调试全息图要按角色筛会话、按更新时间排序、并展示消息数，
 * 需要的是会话列表的样子，不是回填用的最小列。两个投影服务两种读法，各窄各的。</p>
 *
 * <p><b>为什么把 {@code frozenGameSecond}/{@code frozenTimeText} 也带上</b>：对谈是「世界静止
 * 聊天」，冻结时刻是这轮对话的时间锚点；调试页要能回答「这段对话发生在世界的哪一刻」，
 * 少了它只能再查一次会话表。</p>
 *
 * @param id 会话 ID
 *
 * @param projectId 项目 ID
 *
 * @param title 标题
 *
 * @param type 类型（{@code single} / {@code group}）
 *
 * @param characterRef 单聊角色引用（群聊为 {@code null}）
 *
 * @param characterName 单聊角色名（群聊为 {@code null}）
 *
 * @param locationName 群聊场景地点名（单聊为 {@code null}）
 *
 * @param frozenGameSecond 冻结时刻（世界时间秒，可空）
 *
 * @param frozenTimeText 冻结时刻世界历文本（可空）
 *
 * @param status 状态（{@code active} / {@code closed} / {@code archived}）
 *
 * @param messageCount 消息数（可空）
 *
 * @param createdAt 创建时刻
 *
 * @param updatedAt 更新时刻
 */
public record DialogueSessionView(
        Long id,
        Long projectId,
        String title,
        String type,
        String characterRef,
        String characterName,
        String locationName,
        Long frozenGameSecond,
        String frozenTimeText,
        String status,
        Long messageCount,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
}
