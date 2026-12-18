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

package com.holzyn.actor.shared.port.world;

import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 世界引擎跨日事件编排钩子（P2b；agent 提供实现）。
 *
 * <p>跨日世界事件由 world 生成并发布；「润色、注入会话、事件后重排」依赖
 * agent 的对话/规划编排，因此收成一个端口。发布本身走
 * {@link WorldEventPublishPort}，不在这里重复。</p>
 */
@FrozenApi(since = "1.3.0", owner = "agent", status = FrozenApi.Status.DRAFT,
        note = "P2b；替代 WorldEngine 直连 WorldEventService / EventRoutingService")
public interface WorldEngineEventPort {

    /**
     * AI 润色跨日事件草稿。
     *
     * @param userId 用户 ID
     *
     * @param projectId 项目 ID
     *
     * @param draft 机制草稿
     *
     * @param context 时间上下文
     *
     * @return 润色文本（可空=回退草稿）
     */
    String polishEventByAi(long userId, long projectId, String draft, String context);

    /**
     * 把事件注入指定会话。
     *
     * @param conversationId 会话 ID
     *
     * @param userId 用户 ID
     *
     * @param text 事件文本
     */
    void injectExternal(long conversationId, long userId, String text);

    /**
     * 事件后重排在场角色当日计划。
     *
     * @param projectId 项目 ID
     *
     * @param userId 用户 ID
     *
     * @param conversationId 会话 ID
     *
     * @param gameHour 事件游戏小时
     *
     * @param eventText 事件文本
     */
    void replanForEvent(long projectId, long userId, long conversationId, long gameHour, String eventText);

    /**
     * 按地点找「在场/相关」会话。
     *
     * @param projectId 项目 ID
     *
     * @param userId 用户 ID
     *
     * @param locationId 地点 ID（可空）
     *
     * @param locationName 地点名（可空）
     *
     * @return 目标会话 ID（可空=无匹配）
     */
    Long findEventTarget(long projectId, long userId, Long locationId, String locationName);
}
