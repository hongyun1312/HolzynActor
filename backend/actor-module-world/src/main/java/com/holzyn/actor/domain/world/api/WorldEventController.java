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

package com.holzyn.actor.domain.world.api;

import com.holzyn.actor.domain.world.event.WorldCausalityService;
import com.holzyn.actor.domain.world.event.WorldEventSseHub;
import com.holzyn.actor.shared.dto.world.WorldEventQuery;
import com.holzyn.actor.shared.dto.world.WorldEventView;
import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.shared.error.R;
import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.shared.port.project.ProjectPort;
import com.holzyn.actor.shared.port.world.WorldClockReadPort;
import com.holzyn.actor.shared.port.world.WorldEventQueryPort;
import com.holzyn.actor.shared.util.WorldEventMaps;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;
import java.util.Map;

/**
 * 世界事件总线 API 控制器（剩余次批：从 {@code agent.event.controller} 迁入世界域）。
 *
 * <p>职责：暴露项目级世界事件流的两种只读能力——<ul>
 * <li><b>SSE</b> {@code GET /api/worlds/{id}/world-events/stream}：实时世界事件流
 * （事件名 {@code world-event}，载荷含 eventId/kind/title/locationName/characterIds/gameHour/gameTimeText）；</li>
 * <li><b>查询</b> {@code GET /api/worlds/{id}/world-events}：按类别/来源/地点/角色 ref（可见性过滤）/
 * 游戏时间窗查询最近事件（时间线/前端/感知共用）。</li></ul></p>
 *
 * <p><b>为什么归属校验改走 {@code ProjectPort} 而不是直连 {@code ActorProjectRepository}</b>：
 * 事件表是世界域的表，控制器随表迁入世界构件后不能再依赖 legacy 的项目仓储；
 * {@code ProjectPort.existsForUser} 正是「这个项目属于当前用户吗」的唯一判据面，
 * 状态码仍由本控制器决定（端口不抛业务异常，见端口 Javadoc）。</p>
 */
@RestController
@RequestMapping("/api/worlds/{projectId}/world-events")
@RequiredArgsConstructor
public class WorldEventController {

    /** 事件查询端口 */
    private final WorldEventQueryPort worldEventQueryPort;

    /** 前端 SSE 广播中心 */
    private final WorldEventSseHub sseHub;

    /** 项目归属判据 */
    private final ProjectPort projectPort;

    /** 当前身份 */
    private final IdentityPort identityPort;

    /** 世界时钟（时间文本） */
    private final WorldClockReadPort worldClockService;

    /** 因果树查询 */
    private final WorldCausalityService worldCausalityService;

    /**
     * 项目世界事件流（SSE，实时推送）。
     *
     * @param projectId 项目 ID
     *
     * @return SSE 发射器（connected + world-event 事件）
     */
    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(@PathVariable("projectId") Long projectId) {
        requireProject(projectId);
        return sseHub.subscribe(projectId);
    }

    /**
     * 项目世界事件查询（最近事件，可见性过滤）。
     *
     * @param projectId 项目 ID
     *
     * @param kind 类别过滤（action/crowd/world/evolution/event/manual/system，可空）
     *
     * @param source 来源过滤（可空）
     *
     * @param locationId 地点 ID 过滤（可空）
     *
     * @param characterRef 角色 ref 过滤（special:{id}/crowd:{id}，带可见性过滤，可空）
     *
     * @param fromGameHour 起始游戏小时（可空）
     *
     * @param toGameHour 结束游戏小时（可空）
     *
     * @param limit 条数上限（默认 100，上限 500）
     *
     * @return 事件列表（id 倒序）
     */
    @GetMapping
    public R<List<Map<String, Object>>> query(@PathVariable("projectId") Long projectId,
                                              @RequestParam(name = "kind", required = false) String kind,
                                              @RequestParam(name = "source", required = false) String source,
                                              @RequestParam(name = "locationId", required = false) Long locationId,
                                              @RequestParam(name = "characterRef", required = false) String characterRef,
                                              @RequestParam(name = "fromGameHour", required = false) Long fromGameHour,
                                              @RequestParam(name = "toGameHour", required = false) Long toGameHour,
                                              @RequestParam(name = "limit", defaultValue = "100") int limit) {
        requireProject(projectId);
        WorldEventQuery query = new WorldEventQuery(kind, source, locationId, characterRef,
                fromGameHour, toGameHour, limit);
        List<WorldEventView> events = worldEventQueryPort.query(projectId, query);
        List<Map<String, Object>> rows = events.stream()
                .map(e -> WorldEventMaps.toMap(e, worldClockService))
                .toList();
        return R.ok(rows);
    }

    /**
 * 单条事件的因果树（V1.2 因果抽屉）：父链 + 一层直接子事件。
     *
     * @param projectId 项目 ID
     *
     * @param eventId 选中事件 ID
     *
     * @param upDepth 向上回溯层数（默认 6，钳制 0..12）
     *
     * @param childLimit 子事件条数（默认 20，钳制 1..50）
     *
     * @return {event, ancestors, children, truncatedUp, truncatedDown, cycle}
     */
    @GetMapping("/{eventId}/causality")
    public R<Map<String, Object>> causality(@PathVariable("projectId") Long projectId,
                                            @PathVariable("eventId") Long eventId,
                                            @RequestParam(name = "upDepth", defaultValue = "6") int upDepth,
                                            @RequestParam(name = "childLimit", defaultValue = "20") int childLimit) {
        requireProject(projectId);
        return R.ok(worldCausalityService.causality(projectId, eventId, upDepth, childLimit));
    }

    /**
     * 校验项目归属当前用户（越权抛 404）。
     *
     * @param projectId 项目 ID
     */
    private void requireProject(Long projectId) {
        if (projectId == null || !projectPort.existsForUser(projectId, identityPort.currentUserId())) {
            throw new BizException(404, "项目不存在或无权访问");
        }
    }
}
