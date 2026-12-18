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

package com.holzyn.actor.domain.agent.plugin;

import com.holzyn.actor.domain.agent.conversation.event.service.WorldEventService;
import com.holzyn.actor.domain.agent.event.EventRoutingService;
import com.holzyn.actor.shared.port.world.WorldEngineEventPort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * {@link WorldEngineEventPort} 的 agent 实现（P2b）：跨日事件润色/注入/重排 + 场内会话路由。
 */
@Component
@RequiredArgsConstructor
public class WorldEngineEventPortAdapter implements WorldEngineEventPort {

    private final WorldEventService worldEventService;
    private final EventRoutingService eventRoutingService;

    @Override
    public String polishEventByAi(long userId, long projectId, String draft, String context) {
        return worldEventService.polishEventByAi(userId, projectId, draft, context);
    }

    @Override
    public void injectExternal(long conversationId, long userId, String text) {
        worldEventService.injectExternal(conversationId, userId, text);
    }

    @Override
    public void replanForEvent(long projectId, long userId, long conversationId, long gameHour, String eventText) {
        worldEventService.replanForEvent(projectId, userId, conversationId, gameHour, eventText);
    }

    @Override
    public Long findEventTarget(long projectId, long userId, Long locationId, String locationName) {
        return eventRoutingService.findTarget(projectId, userId, locationId, locationName, null);
    }
}
