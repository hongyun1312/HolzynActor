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

import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 通知中心的一条陪伴未读（红点与下拉列表用）。
 *
 * <p><b>为什么带 {@code companionId}</b>：通知点开要能跳到"她那一页"。只给消息 ID 的话，
 * 前端还得再查一次这条消息属于谁，而那时用户已经点开了。</p>
 *
 * @param companionId 陪伴角色 ID
 * @param companionName 她的名字（列表标题）
 * @param text 消息摘要（已截断）
 * @param atEpochMilli 消息时刻（Unix 毫秒）
 * @param messageId 消息 ID（已读回执用）
 */
@FrozenApi(since = "1.3.0", owner = "companion", status = FrozenApi.Status.DRAFT,
        note = "只承载展示所需字段；正文截断在提供方完成")
public record CompanionNotificationView(long companionId, String companionName, String text,
                                        long atEpochMilli, long messageId) {
}
