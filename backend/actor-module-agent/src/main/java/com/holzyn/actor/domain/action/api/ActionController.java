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

package com.holzyn.actor.domain.action.api;

import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.shared.dto.character.ActionLogView;
import com.holzyn.actor.shared.dto.agent.ActionPlanView;
import com.holzyn.actor.shared.dto.character.CharacterProfileView;
import com.holzyn.actor.shared.error.R;
import com.holzyn.actor.shared.port.character.ActionLogPort;
import com.holzyn.actor.shared.port.character.ActionPlanCommandPort;
import com.holzyn.actor.shared.port.agent.ActionPlanPort;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import com.holzyn.actor.shared.port.project.ProjectPort;
import com.holzyn.actor.domain.agent.runtime.AgentRuntime;
import com.holzyn.actor.domain.action.service.ActionSseHub;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 行动引擎控制器。
 * <p>职责：提供行动决策列表、手动触发（支持计划时间定时）、行动时间线
 * （决策 + 世界事件 + 执行日志三类节点聚合）与行动日志；并提供项目级时间线聚合
 * 与 SSE 实时行动事件流（GET /api/actions/stream）。</p>
 */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class ActionController {

    /** 智能体运行时（接线：手动行动触发统一入口，六组件门面） */
    private final AgentRuntime agentRuntime;
    private final ActionSseHub actionSseHub;
    private final ActionPlanPort actionPlanPort;
    private final ActionPlanCommandPort actionPlanCommandPort;
    private final ActionLogPort actionLogPort;
    private final CharacterQueryPort characterQueryPort;
    /** 旧对话读写面（P125 契约，世界事件时间线不再直连会话/消息仓储） */
    private final com.holzyn.actor.shared.port.dialogue.ConversationPort conversationPort;
    private final com.holzyn.actor.shared.port.project.ProjectPort projectPort;
    private final IdentityPort currentUserProvider;
    private final ObjectMapper objectMapper;

    /**
     * 行动决策列表（单角色，新→旧）。
     *
     * @param characterId 角色 ID
     *
     * @return 行动决策列表
     */
    @GetMapping("/characters/{characterId}/actions")
    public R<List<Map<String, Object>>> list(@PathVariable("characterId") Long characterId) {
        characterQueryPort.requireOwned(characterId);
        return R.ok(actionPlanPort.plansOfCharacter(characterId).stream().map(this::planVO).toList());
    }

    /**
     * 手动触发一次行动决策（manual 触发源；plannedTime 为未来时间则定时到期执行）。
     *
     * @param characterId 角色 ID
     *
     * @param body 触发请求体：{reason?, plannedTime?, situation?}
     *
     * @return 创建的行动计划（status=planned 表示待定时执行 / done 表示已执行）
     */
    @PostMapping("/characters/{characterId}/actions/trigger")
    public R<Map<String, Object>> trigger(@PathVariable("characterId") Long characterId,
                                          @RequestBody(required = false) Map<String, Object> body) {
        Long userId = currentUserProvider.currentUserId();
        String reason = body == null ? null : str(body.get("reason"));
        String situation = body == null ? null : str(body.get("situation"));
        LocalDateTime plannedTime = parseTime(body == null ? null : body.get("plannedTime"));
        // ：统一经 AgentRuntime 复合行动触发（归属校验/情境/思考决策/计划持久化/定时或立即执行）
        ActionPlanView plan = agentRuntime.triggerAction(characterId, userId, "manual", null,
                reason, plannedTime, situation);
        return R.ok(planVO(plan));
    }

    /**
     * 行动时间线（单角色：决策 + 日志聚合，时间倒序）。
     *
     * @param characterId 角色 ID
     *
     * @return 时间线节点列表
     */
    @GetMapping("/characters/{characterId}/actions/timeline")
    public R<List<Map<String, Object>>> timeline(@PathVariable("characterId") Long characterId) {
        characterQueryPort.requireOwned(characterId);
        List<ActionPlanView> plans = actionPlanPort.plansOfCharacter(characterId);
        List<ActionLogView> logs = actionLogPort.logsOfCharacter(characterId);
        return R.ok(mergeTimeline(plans, logs, List.of()));
    }

    /**
     * 行动日志（单角色，时间倒序）。
     *
     * @param characterId 角色 ID
     *
     * @return 行动日志列表
     */
    @GetMapping("/characters/{characterId}/action-logs")
    public R<List<Map<String, Object>>> logs(@PathVariable("characterId") Long characterId) {
        characterQueryPort.requireOwned(characterId);
        return R.ok(actionLogPort.logsOfCharacter(characterId).stream().map(this::logVO).toList());
    }

    /**
     * 项目级行动时间线（聚合项目全部角色的决策/事件/日志，支持角色/状态/触发源/时间范围筛选）。
     *
     * @param projectId 项目 ID
     *
     * @param characterId 角色筛选（可选）
     *
     * @param status 状态筛选（可选：planned/done/cancelled）
     *
     * @param triggerType 触发源筛选（可选：manual/after_dialog/scheduled/event）
     *
     * @param startDate 起始日期（可选，yyyy-MM-dd）
     *
     * @param endDate 结束日期（可选，yyyy-MM-dd）
     */
    @GetMapping("/worlds/{projectId}/actions/timeline")
    public R<Map<String, Object>> projectTimeline(
            @PathVariable("projectId") Long projectId,
            @RequestParam(name = "characterId", required = false) Long characterId,
            @RequestParam(name = "status", required = false) String status,
            @RequestParam(name = "triggerType", required = false) String triggerType,
            @RequestParam(name = "startDate", required = false) String startDate,
            @RequestParam(name = "endDate", required = false) String endDate) {
        requireProject(projectId);
        List<CharacterProfileView> chars = characterQueryPort.profilesOfProject(projectId);
        List<Long> ids = chars.stream().map(CharacterProfileView::characterId).toList();
        if (characterId != null) {
            ids = ids.stream().filter(id -> id.equals(characterId)).toList();
        }

        List<ActionPlanView> plans = List.of();
        List<ActionLogView> logs = List.of();
        List<com.holzyn.actor.shared.dto.dialogue.ConversationTurnView> events = List.of();
        if (!ids.isEmpty()) {
            plans = actionPlanPort.plansOfCharacters(ids);
            logs = actionLogPort.logsOfCharacters(ids);
            if (status != null && !status.isBlank()) {
                plans = plans.stream().filter(p -> status.equals(p.status())).toList();
            }
            if (triggerType != null && !triggerType.isBlank()) {
                plans = plans.stream().filter(p -> triggerType.equals(p.triggerType())).toList();
            }
            // 世界事件：该项目全部会话的 event 消息
            List<Long> convIds = conversationPort
                    .conversationsOfProjectAndUser(projectId, currentUserProvider.currentUserId())
                    .stream().map(com.holzyn.actor.shared.dto.dialogue.ConversationView::id).toList();
            if (!convIds.isEmpty()) {
                events = conversationPort.turnsOfType(convIds, "event");
            }
        }

        LocalDateTime start = parseDate(startDate, true);
        LocalDateTime end = parseDate(endDate, false);
        List<ActionPlanView> filteredPlans = filterPlansByTime(plans, start, end);
        List<ActionLogView> filteredLogs = filterLogsByTime(logs, start, end);
        List<com.holzyn.actor.shared.dto.dialogue.ConversationTurnView> filteredEvents =
                filterEventsByTime(events, start, end);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("plans", filteredPlans.stream().map(this::planVO).toList());
        result.put("logs", filteredLogs.stream().map(this::logVO).toList());
        result.put("events", filteredEvents.stream().map(this::eventVO).toList());
        result.put("timeline", mergeTimeline(filteredPlans, filteredLogs, filteredEvents));
        result.put("characters", chars.stream()
                .map(ch -> Map.of("id", ch.characterId(), "name", ch.name() == null ? "" : ch.name())).toList());
        return R.ok(result);
    }

    /**
     * 校验项目归属当前用户（越权抛 404）。
     *
     * @param projectId 项目 ID
     */
    private void requireProject(Long projectId) {
        Long userId = currentUserProvider.currentUserId();
        if (!projectPort.existsForUser(projectId, userId)) {
            throw new BizException(404, "项目不存在或无权访问");
        }
    }

    /**
     * 标记行动计划状态（详情面板「标记状态」用；仅允许 done/cancelled/planned）。
     *
     * @param planId 行动计划 ID
     *
     * @param body 请求体：{status}
     *
     * @return 更新后的计划视图
     */
    @PutMapping("/actions/{planId}/status")
    public R<Map<String, Object>> updateStatus(@PathVariable("planId") Long planId, @RequestBody Map<String, Object> body) {
        ActionPlanView plan = actionPlanPort.actionPlanOf(planId);
        if (plan == null) {
            throw new BizException(404, "行动计划不存在");
        }
        characterQueryPort.requireOwned(plan.characterId());
        String status = body == null ? null : str(body.get("status"));
        if (!List.of("planned", "done", "cancelled").contains(status)) {
            throw new BizException(400, "状态仅支持 planned/done/cancelled");
        }
        actionPlanCommandPort.transitionTo(planId, status);
        return R.ok(planVO(actionPlanPort.actionPlanOf(planId)));
    }

    /**
     * SSE 行动事件流（时间线实时刷新订阅）。
     *
     * @return SseEmitter（ActionSseHub 广播 action 事件）
     */
    @GetMapping(value = "/actions/stream", produces = "text/event-stream")
    public SseEmitter stream() {
        return actionSseHub.subscribe();
    }

    /**
     * 行动决策 → 视图 Map（扁平化 action_json 关键字段）。
     *
     * @param p 决策实体
     *
     * @return 视图 Map
     */
    private Map<String, Object> planVO(ActionPlanView p) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", p.planId());
        m.put("characterId", p.characterId());
        m.put("conversationId", p.conversationId());
        m.put("triggerType", p.triggerType());
        m.put("status", p.status());
        m.put("plannedTime", p.plannedTime());
        m.put("executedAt", p.executedAt());
        m.put("createdAt", p.createdAt());
        try {
            var d = objectMapper.readTree(p.actionJson());
            m.put("type", d.path("type").asText(""));
            m.put("action", d.path("action").asText(""));
            m.put("target", d.path("target").asText(""));
            m.put("params", d.path("params").isObject() ? objectMapper.convertValue(d.path("params"), Map.class) : Map.of());
            m.put("reason", d.path("reason").asText(""));
            m.put("urgency", d.path("urgency").asInt(0));
            m.put("duration", d.path("duration").asInt(0));
        } catch (Exception e) {
            // action_json 解析失败时保留基础字段
        }
        return m;
    }

    /**
     * 行动日志 → 视图 Map。
     *
     * @param l 日志实体
     *
     * @return 视图 Map
     */
    private Map<String, Object> logVO(ActionLogView l) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", l.logId());
        m.put("characterId", l.characterId());
        m.put("planId", l.planId());
        m.put("summary", l.summary());
        m.put("detail", l.detail());
        m.put("logTime", l.logTime());
        m.put("createdAt", l.createdAt());
        return m;
    }

    /**
     * 世界事件消息 → 视图 Map。
     *
     * @param e 事件消息实体
     *
     * @return 视图 Map
     */
    private Map<String, Object> eventVO(com.holzyn.actor.shared.dto.dialogue.ConversationTurnView e) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", e.id());
        m.put("conversationId", e.conversationId());
        m.put("content", e.content());
        m.put("time", e.createdAt());
        return m;
    }

    /**
     * 聚合时间线节点：决策(kind=plan) / 世界事件(kind=event) / 执行日志(kind=log)，时间倒序。
     *
     * @param plans 行动决策
     *
     * @param logs 执行日志
     *
     * @param events 世界事件消息
     *
     * @return 时间线节点列表
     */
    private List<Map<String, Object>> mergeTimeline(List<ActionPlanView> plans,
                                                    List<ActionLogView> logs,
                                                    List<com.holzyn.actor.shared.dto.dialogue.ConversationTurnView> events) {
        List<Map<String, Object>> nodes = new ArrayList<>();
        for (ActionPlanView p : plans) {
            Map<String, Object> n = planVO(p);
            n.put("kind", "plan");
            n.put("time", p.plannedTime() != null ? p.plannedTime() : p.createdAt());
            nodes.add(n);
        }
        for (com.holzyn.actor.shared.dto.dialogue.ConversationTurnView e : events) {
            Map<String, Object> n = eventVO(e);
            n.put("kind", "event");
            n.put("time", e.createdAt());
            nodes.add(n);
        }
        for (ActionLogView l : logs) {
            Map<String, Object> n = logVO(l);
            n.put("kind", "log");
            n.put("time", l.logTime());
            nodes.add(n);
        }
        // 时间倒序（time 为空视为最早）
        nodes.sort((a, b) -> {
            LocalDateTime ta = (LocalDateTime) a.get("time");
            LocalDateTime tb = (LocalDateTime) b.get("time");
            if (ta == null && tb == null) return 0;
            if (ta == null) return 1;
            if (tb == null) return -1;
            return tb.compareTo(ta);
        });
        return nodes;
    }

    /**
     * 按时间范围过滤行动决策（依据 created_at）。
     *
     * @param plans 决策列表
     *
     * @param start 起始时间（可空）
     *
     * @param end 结束时间（可空）
     *
     * @return 过滤后列表
     */
    private List<ActionPlanView> filterPlansByTime(List<ActionPlanView> plans, LocalDateTime start, LocalDateTime end) {
        return plans.stream()
                .filter(p -> p.createdAt() != null
                        && (start == null || !p.createdAt().isBefore(start))
                        && (end == null || !p.createdAt().isAfter(end)))
                .toList();
    }

    /**
     * 按时间范围过滤行动日志（依据 log_time）。
     */
    private List<ActionLogView> filterLogsByTime(List<ActionLogView> logs, LocalDateTime start, LocalDateTime end) {
        return logs.stream()
                .filter(l -> l.logTime() != null
                        && (start == null || !l.logTime().isBefore(start))
                        && (end == null || !l.logTime().isAfter(end)))
                .toList();
    }

    /**
     * 按时间范围过滤世界事件（依据 created_at）。
     */
    private List<com.holzyn.actor.shared.dto.dialogue.ConversationTurnView> filterEventsByTime(
            List<com.holzyn.actor.shared.dto.dialogue.ConversationTurnView> events, LocalDateTime start, LocalDateTime end) {
        return events.stream()
                .filter(e -> (start == null || !e.createdAt().isBefore(start))
                        && (end == null || !e.createdAt().isAfter(end)))
                .toList();
    }

    /**
     * 取值辅助：Object 转字符串。
     *
     * @param v 原始对象
     *
     * @return 字符串
     */
    private String str(Object v) {
        return v == null ? null : String.valueOf(v);
    }

    /**
     * 解析计划时间（支持 ISO 或 yyyy-MM-dd HH:mm）。
     *
     * @param v 原始对象
     *
     * @return 时间（解析失败返回 null）
     */
    private LocalDateTime parseTime(Object v) {
        if (v == null) {
            return null;
        }
        String raw = String.valueOf(v).trim();
        if (raw.isBlank()) {
            return null;
        }
        try {
            return LocalDateTime.parse(raw);
        } catch (Exception e1) {
            try {
                return LocalDateTime.parse(raw, DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"));
            } catch (Exception e2) {
                return null;
            }
        }
    }

    /**
     * 解析日期范围（isStart=true 取当天 00:00；false 取当天 23:59:59）。
     *
     * @param v 原始日期（yyyy-MM-dd，可空）
     *
     * @param isStart 是否为起始
     *
     * @return 时间（可空）
     */
    private LocalDateTime parseDate(Object v, boolean isStart) {
        if (v == null) {
            return null;
        }
        String raw = String.valueOf(v).trim();
        if (raw.isBlank()) {
            return null;
        }
        try {
            LocalDateTime d = LocalDate.parse(raw).atStartOfDay();
            return isStart ? d : d.plusDays(1).minusNanos(1);
        } catch (Exception e) {
            return null;
        }
    }
}