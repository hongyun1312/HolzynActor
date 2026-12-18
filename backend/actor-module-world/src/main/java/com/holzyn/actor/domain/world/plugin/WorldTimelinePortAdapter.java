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
import com.holzyn.actor.domain.world.service.TimelineService;
import com.holzyn.actor.shared.dto.world.WorldEventView;
import com.holzyn.actor.shared.port.world.WorldTimelinePort;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * {@link WorldTimelinePort} 的世界域实现（剩余次批）。
 *
 * <p><b>为什么还要做一层 Map → 具名参数的转换</b>：{@code TimelineService#createEvent} 的入参是
 * HTTP 请求体的形状（{@code Map<String,Object>}），它的契约是给 controller 用的。
 * 跨模块消费方不该被那份「请求体形状」绑住——本适配器把具名字段装回请求体，是这次转换的唯一现场；
 * 将来 {@code TimelineService} 收口成具名参数时，只有本类要改。</p>
 *
 * <p><b>为什么不直接返回 {@code Map}</b>：端口签名禁 {@code Map}（§8.1.9），而且调用方只需要 id。
 * 这里从返回值里取 {@code id} 再经仓储回读事件视图——回读失败按 {@code null} 降级（事件已落库，
 * 只是拿不到视图，调用方按「已注入但无 id」处理）。</p>
 */
public class WorldTimelinePortAdapter implements WorldTimelinePort {

    /** 时间线写入口 */
    private final TimelineService timelineService;

    /** 事件仓储（回读刚发布的事件视图） */
    private final ActorEventRepository eventRepository;

    /**
     * 构造。
     *
     * @param timelineService 时间线服务
     *
     * @param eventRepository 事件仓储
     */
    public WorldTimelinePortAdapter(TimelineService timelineService, ActorEventRepository eventRepository) {
        this.timelineService = timelineService;
        this.eventRepository = eventRepository;
    }

    @Override
    public WorldEventView createManualEvent(long projectId, String title, String content, String kind,
                                            Long characterId) {
        if (timelineService == null) {
            return null;
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("title", title);
        body.put("content", content);
        body.put("kind", kind);
        body.put("characterId", characterId);
        Map<String, Object> view = timelineService.createEvent(projectId, body);
        Object id = view == null ? null : view.get("id");
        if (!(id instanceof Number number) || eventRepository == null) {
            return null;
        }
        ActorEvent event = eventRepository.findById(number.longValue()).orElse(null);
        return event == null ? null : event.toView();
    }
}
