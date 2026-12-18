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

package com.holzyn.actor.domain.world.plugin;

import com.holzyn.actor.domain.world.entity.ActorEvent;
import com.holzyn.actor.domain.world.repository.ActorEventRepository;
import com.holzyn.actor.shared.dto.world.EventBriefView;
import com.holzyn.actor.shared.port.world.EventLogPort;

import java.util.ArrayList;
import java.util.List;

/**
 * {@link EventLogPort} 的过渡实现：最近参与事件的只读投影。
 *
 * <p><b>为什么还要在这里截断 limit</b>：legacy 的 {@code findByProjectIdAndCharacterRef} 没有 limit 参数，
 * 记忆路由只扫前几条（{@code RECENT_EVENT_SCAN}）。在适配器截断而不是让仓储改签名，
 * 是为了不动既有的查询方法——它还有别的调用方（世界时间线、调试页）。</p>
 */
public class EventLogPortAdapter implements EventLogPort {

    private final ActorEventRepository eventRepository;

    /**
     * 构造。
     *
     * @param eventRepository 世界事件仓储
     */
    public EventLogPortAdapter(ActorEventRepository eventRepository) {
        this.eventRepository = eventRepository;
    }

    @Override
    public List<EventBriefView> recentEventsOf(long projectId, long characterId, String characterRef, int limit) {
        int cap = Math.max(1, limit);
        List<ActorEvent> events = eventRepository.findByProjectIdAndCharacterRef(projectId, characterId, characterRef);
        List<EventBriefView> out = new ArrayList<>();
        for (ActorEvent e : events) {
            if (out.size() >= cap) {
                break;
            }
            out.add(new EventBriefView(e.getId(), e.getTitle(), e.getContent(), e.getImportance()));
        }
        return out;
    }
}
