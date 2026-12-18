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
 * 会话的最小投影（P13 {@code DialoguePort} 的只读扩展）。
 *
 * <p><b>谁提供</b>：{@code dialogue} 插件。<b>谁消费</b>：map 的沙盘干预（「跟这个 NPC 说句话」要先
 * 找到或建立单聊，再把会话 ID 交给发言端口）。</p>
 *
 * <p><b>为什么不是 {@code ConversationVO}</b>：那个 VO 带成员列表、消息计数、时间戳等 10+ 字段，
 * 干预链路只用两个——会话 ID（下一步的入参）与模式（回包里的 {@code mode}）。
 * 把 VO 搬进契约，等于把会话的展示形状变成公共 API。</p>
 *
 * @param sessionId 会话 ID
 *
 * @param mode 会话模式（{@code single}/{@code group}）
 */
public record DialogueSessionBrief(
        long sessionId,
        String mode
) {
}
