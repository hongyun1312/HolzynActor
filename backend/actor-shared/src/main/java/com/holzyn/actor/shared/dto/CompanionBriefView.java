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

package com.holzyn.actor.shared.dto;

/**
 * 陪伴角色列表项：够画一屏「会话列表」，不含整份人设与提示词。
 *
 * @param companionId 角色 ID
 *
 * @param projectId 所属项目；{@code null} 表示陪伴空间
 *
 * @param name 她的名字
 *
 * @param avatarUrl 头像地址（可空）
 *
 * @param lastMessagePreview 最后一条消息的预览（一段话的首段，过长截断）；从未对话时为空
 *
 * @param lastMessageAtEpochMilli 最后一条消息的时刻（Unix 毫秒）；从未对话时为 0
 *
 * @param lastMessageProactive 最后一条消息是否由她主动发出（列表上用不同角标区分"她来找你"）
 *
 * @param unreadCount 用户未读的她发来的消息条数
 *
 * @param phaseToken 当前作息相位的落库取值（见 {@link com.holzyn.actor.shared.util.CompanionPhase}）；
 *        列表上用它决定"正在输入"/"睡着了"的状态点
 */
public record CompanionBriefView(
        long companionId,
        Long projectId,
        String name,
        String avatarUrl,
        String lastMessagePreview,
        long lastMessageAtEpochMilli,
        boolean lastMessageProactive,
        int unreadCount,
        String phaseToken
) {
}
