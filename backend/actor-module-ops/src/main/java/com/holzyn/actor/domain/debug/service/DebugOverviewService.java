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

package com.holzyn.actor.domain.debug.service;

import com.holzyn.actor.shared.dto.world.WorldEventQuery;
import com.holzyn.actor.shared.dto.world.WorldEventView;
import com.holzyn.actor.shared.util.NpcRefs;
import com.holzyn.actor.shared.dto.character.ActivitySnapshot;
import com.holzyn.actor.shared.dto.character.NpcDiagnosticView;
import com.holzyn.actor.shared.port.agent.AgentRuntimeAdminPort;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import com.holzyn.actor.shared.port.character.NpcActivityPort;
import com.holzyn.actor.shared.port.character.NpcDiagnosticsPort;
import com.holzyn.actor.domain.debug.entity.ActorAiCallLog;
import com.holzyn.actor.domain.debug.repository.ActorAiCallLogRepository;
import com.holzyn.actor.shared.dto.project.ProjectDetailView;
import com.holzyn.actor.shared.port.project.ProjectPort;
import com.holzyn.actor.shared.dto.world.WorldEventView;
import com.holzyn.actor.shared.port.world.WorldEventQueryPort;
import com.holzyn.actor.shared.dto.world.ClockView;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.lang.management.ManagementFactory;
import java.lang.management.RuntimeMXBean;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 调试总览服务（调试前端总览页）。
 * <p>职责：聚合后端健康/版本/JVM 内存/线程/活跃 SSE 数 + 每个项目的摘要
 * （角色数/普通 NPC 数/对话数/世界时钟[时刻/速率/暂停]/世界模拟开关/人群定时开关/最近 AI 调用），
 * 供总览页一屏看全程序运行状态。全部只读，不引入任何写操作。</p>
 */
@Service
public class DebugOverviewService {

    /** 应用名 */
    private final String appName;

    /** 世界模拟总开关配置（application.yml holzyn.actor.world.sim-enabled） */
    private final boolean worldSimEnabled;

    /** 世界引擎扫描周期（真实毫秒，application.yml holzyn.actor.world.scan-interval-ms） */
    private final long scanIntervalMs;

    private final com.holzyn.actor.shared.port.project.ProjectPort projectPort;
    /** 角色计数与按类型取行走契约（调试总览不再直连 actor_profile） */
    private final CharacterQueryPort characterQueryPort;
    /** 诊断只读端口（角色/目标/脑力档案的按列投影） */
    private final NpcDiagnosticsPort npcDiagnosticsPort;
    /** 人群调度运行时端口（开关判定走契约，与对话侧共用同一个只读面） */
    private final com.holzyn.actor.shared.port.character.CrowdRuntimePort crowdRuntimePort;
    /** 运行态访问器：普通居民 state/lastAction 已迁 actor_state（改走 P76 活动契约） */
    private final NpcActivityPort npcActivityPort;
    /** 旧对话会话服务（P125 契约，清点会话数不再直连会话仓储） */
    private final com.holzyn.actor.shared.port.dialogue.ConversationPort conversationPort;
    private final com.holzyn.actor.shared.port.world.WorldRuntimePort worldRuntimePort;
    private final ActorAiCallLogRepository aiCallLogRepository;
    /** agent 运行态自省（引擎配置行与行动流订阅数走 P138） */
    private final AgentRuntimeAdminPort agentRuntimeAdminPort;
    private final WorldEventQueryPort worldEventQueryPort;
    private final DebugLogService debugLogService;
    private final DebugEventHub debugEventHub;
    private final DebugLogBuffer debugLogBuffer;
    private final AiCallTraceService aiCallTraceService;
    /** 沙盘广播端口（S2 调试概览统计 activeSse 计入沙盘订阅； 改走契约） */
    private final com.holzyn.actor.shared.port.map.SandboxSsePort worldSandboxSseHub;

    /** JSON 映射器（引擎配置行是 P138 交出的 JSON 对象） */
    private final ObjectMapper objectMapper;

    public DebugOverviewService(@Value("${spring.application.name:holzyn-actor}") String appName,
                                @Value("${holzyn.actor.world.sim-enabled:true}") boolean worldSimEnabled,
                                @Value("${holzyn.actor.world.scan-interval-ms:180000}") long scanIntervalMs,
                                com.holzyn.actor.shared.port.project.ProjectPort projectPort,
                                CharacterQueryPort characterQueryPort,
                                NpcDiagnosticsPort npcDiagnosticsPort,
                                com.holzyn.actor.shared.port.character.CrowdRuntimePort crowdRuntimePort,
                                NpcActivityPort npcActivityPort,
                                com.holzyn.actor.shared.port.dialogue.ConversationPort conversationPort,
                                com.holzyn.actor.shared.port.world.WorldRuntimePort worldRuntimePort,
                                ActorAiCallLogRepository aiCallLogRepository,
                                AgentRuntimeAdminPort agentRuntimeAdminPort,
                                WorldEventQueryPort worldEventQueryPort,
                                DebugLogService debugLogService,
                                DebugEventHub debugEventHub,
                                DebugLogBuffer debugLogBuffer,
                                AiCallTraceService aiCallTraceService,
                                com.holzyn.actor.shared.port.map.SandboxSsePort worldSandboxSseHub,
                                ObjectMapper objectMapper) {
        this.appName = appName;
        this.worldSimEnabled = worldSimEnabled;
        this.scanIntervalMs = scanIntervalMs;
        this.projectPort = projectPort;
        this.characterQueryPort = characterQueryPort;
        this.npcDiagnosticsPort = npcDiagnosticsPort;
        this.crowdRuntimePort = crowdRuntimePort;
        this.npcActivityPort = npcActivityPort;
        this.conversationPort = conversationPort;
        this.worldRuntimePort = worldRuntimePort;
        this.aiCallLogRepository = aiCallLogRepository;
        this.agentRuntimeAdminPort = agentRuntimeAdminPort;
        this.worldEventQueryPort = worldEventQueryPort;
        this.debugLogService = debugLogService;
        this.debugEventHub = debugEventHub;
        this.debugLogBuffer = debugLogBuffer;
        this.aiCallTraceService = aiCallTraceService;
        this.worldSandboxSseHub = worldSandboxSseHub;
        this.objectMapper = objectMapper;
    }

    /**
     * 构建调试总览（后端状态 + 项目摘要列表 + 世界引擎状态）。
     *
     * @return 总览 Map
     */
    public Map<String, Object> overview() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("backend", backendStatus());
        out.put("worldEngine", worldEngineStatus());
        out.put("projects", projectSummaries());
        out.put("lastAiCall", lastAiCall(null));
        return out;
    }

    /**
 * 世界引擎运行状态汇总（调试前端总览状态卡）：
     * 扫描间隔 / 持续运行项目数 / 暂停数 / 关闭数 / 已创建引擎配置数。
     *
     * @return 状态 Map
     */
    private Map<String, Object> worldEngineStatus() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("scanIntervalMs", scanIntervalMs);
        m.put("simEnabled", worldSimEnabled);
        int running = 0, paused = 0, stopped = 0, engines = 0;
        for (ProjectDetailView p : projectPort.detailsOf(1L)) {
            ClockView c = worldRuntimePort.findClockView(p.id());
            if (c == null) {
                stopped++; // 无时钟行=未初始化（不推进）
                continue;
            }
            if (Integer.valueOf(1).equals(c.paused())) {
                paused++;
            } else if (Integer.valueOf(1).equals(c.worldRunning())) {
                running++;
            } else {
                stopped++;
            }
            if (agentRuntimeAdminPort.hasEngineConfig(p.id())) {
                engines++;
            }
        }
        m.put("runningCount", running);
        m.put("pausedCount", paused);
        m.put("stoppedCount", stopped);
        m.put("engineConfigCount", engines);
        return m;
    }

    /**
     * 后端运行状态（健康/版本/启动/JVM/线程/SSE）。
     *
     * @return 状态 Map
     */
    private Map<String, Object> backendStatus() {
        Map<String, Object> m = new LinkedHashMap<>();
        Runtime runtime = Runtime.getRuntime();
        RuntimeMXBean mx = ManagementFactory.getRuntimeMXBean();
        long startTime = mx.getStartTime();
        long uptimeMs = System.currentTimeMillis() - startTime;

        m.put("appName", appName);
        m.put("version", BuildVersion.version());
        m.put("status", "UP");
        m.put("time", LocalDateTime.now().toString());
        m.put("startTime", java.time.Instant.ofEpochMilli(startTime).toString());
        m.put("uptimeSeconds", uptimeMs / 1000);

        Map<String, Object> jvm = new LinkedHashMap<>();
        jvm.put("usedMb", (runtime.totalMemory() - runtime.freeMemory()) / 1024 / 1024);
        jvm.put("totalMb", runtime.totalMemory() / 1024 / 1024);
        jvm.put("maxMb", runtime.maxMemory() / 1024 / 1024);
        jvm.put("processors", runtime.availableProcessors());
        m.put("jvm", jvm);
        m.put("threadCount", Thread.activeCount());

        // 活跃 SSE 连接数（行动时间线 + 调试日志流 + 调试事件流 + 世界沙盘流）
        m.put("activeSse", agentRuntimeAdminPort.actionStreamSubscribers() + debugLogService.size()
                + debugEventHub.size()
                + (worldSandboxSseHub == null ? 0 : worldSandboxSseHub.subscriberCount()));

        // 调试模块状态
        Map<String, Object> debug = new LinkedHashMap<>();
        debug.put("aiLogEnabled", aiCallTraceService.isEnabled());
        debug.put("aiLogMaxPromptChars", aiCallTraceService.getMaxPromptChars());
        // 只读展示：全量 prompt/response 是否留存（默认关）。不在调试页提供切换入口——
        // 它是启动期配置，运行期改它会让同一个库里的行一半全量一半摘要，反而无法对账。
        debug.put("aiLogFullPayloadEnabled", aiCallTraceService.isFullPayloadEnabled());
        debug.put("logAppendEnabled", debugLogBuffer.isEnabled());
        debug.put("logBufferSize", debugLogBuffer.size());
        debug.put("logBufferCapacity", debugLogBuffer.capacity());
        m.put("debug", debug);
        return m;
    }

    /**
     * 项目摘要列表（全部用户项目，未删除）。
     *
     * @return 项目摘要列表
     */
    private List<Map<String, Object>> projectSummaries() {
        List<Map<String, Object>> list = new ArrayList<>();
        for (ProjectDetailView p : projectPort.detailsOf(1L)) {
            list.add(projectSummary(p));
        }
        return list;
    }

    /**
     * 单个项目摘要：角色/普通NPC/对话/时钟/开关/最近 AI 调用。
     *
     * @param p 项目详情投影
     *
     * @return 摘要 Map
     */
    private Map<String, Object> projectSummary(ProjectDetailView p) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", p.id());
        m.put("name", p.name());
        m.put("code", p.code());
        m.put("status", p.status());
        m.put("createdAt", p.createdAt() == null ? null : p.createdAt().toString());
        m.put("updatedAt", p.updatedAt() == null ? null : p.updatedAt().toString());
        // 统一主表：角色数与普通居民数按 actor_profile.type 分列统计
        // （characterCount=特殊型角色；npcCount=普通型 NPC，与页面口径一致）
        m.put("characterCount", characterQueryPort.countActiveOfProject(p.id(), NpcRefs.TYPE_SPECIAL));
        m.put("npcCount", characterQueryPort.countActiveOfProject(p.id(), NpcRefs.TYPE_COMMON));
        m.put("conversationCount", conversationPort.conversationsOfProjectAndUser(p.id(), 1L).size());

        // 世界时钟（含实时游戏时刻/速率/暂停/持续运行/引擎回补基准）
        ClockView clockOpt = worldRuntimePort.findClockView(p.id());
        if (clockOpt != null) {
            Map<String, Object> clock = new LinkedHashMap<>();
            clock.put("rate", clockOpt.rate());
            clock.put("paused", clockOpt.paused());
            clock.put("worldRunning", clockOpt.worldRunning());
            clock.put("lastEngineRunAt", clockOpt.lastEngineRunAt() == null ? null : clockOpt.lastEngineRunAt().toString());
            clock.put("lastGameHour", clockOpt.lastGameHour());
            clock.put("gameTimeText", clockOpt.gameTimeText());
            clock.put("day", clockOpt.gameDay());
            clock.put("hourOfDay", clockOpt.gameHour());
            clock.put("periodText", clockOpt.periodText());
            clock.put("lastSummary", clockOpt.lastSummary());
            m.put("clock", clock);
        } else {
            m.put("clock", null);
        }

        // 世界引擎配置：每 tick AI 预算 / 单次步长封顶（actor_world_engine，懒创建前为 null）
        Map<String, Object> engineInfo = engineConfigOf(p.id());
        if (engineInfo != null) {
            m.put("engine", engineInfo);
        }

        m.put("worldSimEnabled", worldSimEnabled);
        // 人群调度开关：契约把「无运行时行」与「enabled=0」都归一成 false（与既有 putIfAbsent 口径一致）
        m.put("crowdScheduled", crowdRuntimePort.scheduled(p.id()));

        m.put("lastAiCall", lastAiCall(p.id()));
        return m;
    }

    /**
     * 引擎配置行的展示投影（P138 交出的 JSON 对象里取三个展示字段）。
     *
     * <p>只挑三个字段而不是整段透出：总览页与快照都按这三个键渲染，多透出会把
     * 「引擎还有哪些列」变成前端契约的一部分。</p>
     *
     * @param projectId 项目 ID
     *
     * @return 展示投影；无引擎行或解析失败返回 {@code null}
     */
    @SuppressWarnings("unchecked")
    private Map<String, Object> engineConfigOf(Long projectId) {
        String json = agentRuntimeAdminPort.engineConfigJson(projectId);
        if (json == null || json.isBlank()) {
            return null;
        }
        Map<String, Object> cfg;
        try {
            cfg = objectMapper.readValue(json, Map.class);
        } catch (Exception e) {
            return null;
        }
        Map<String, Object> info = new LinkedHashMap<>();
        info.put("budgetPerTick", cfg.get("budgetPerTick"));
        info.put("maxStepHours", cfg.get("maxStepHours"));
        info.put("lastAiBudgetResetAt", cfg.get("lastAiBudgetResetAt"));
        return info;
    }

    /**
     * 最近一条 AI 调用摘要（全局或按项目）。
     *
     * @param projectId 项目 ID（null=全局）
     *
     * @return 摘要 Map（无记录返回 null）
     */
    private Map<String, Object> lastAiCall(Long projectId) {
        Optional<ActorAiCallLog> opt = projectId == null
                ? aiCallLogRepository.findTop1ByOrderByIdDesc()
                : aiCallLogRepository.findTop1ByProjectIdOrderByIdDesc(projectId);
        if (opt.isEmpty()) {
            return null;
        }
        ActorAiCallLog log = opt.get();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", log.getId());
        m.put("scene", log.getScene());
        m.put("model", log.getModel());
        m.put("status", log.getStatus());
        m.put("tokenIn", log.getTokenIn());
        m.put("tokenOut", log.getTokenOut());
        m.put("durationMs", log.getDurationMs());
        m.put("time", log.getCreatedAt() == null ? null : log.getCreatedAt().toString());
        return m;
    }

    /**
 * 世界引擎快照（W-2 最小回滚手段前置）：按项目 dump 世界关键表为 JSON——
     * 时钟（world_running/暂停/推进位置/回补基准）+ 引擎配置（预算/步长）+ 特殊角色状态 +
     * 普通居民状态 + 近期事件 + 近期 AI 调用。
     * <p>用途：无人值守自转后需要回滚/排查时，导出「某一时刻的世界状态」作为对照基准；
     * 纯读不写，调试前端「世界快照」入口消费。</p>
     *
     * @param projectId 项目 ID
     *
     * @return 快照 Map（项目不存在返回仅含项目ID的空壳）
     */
    public Map<String, Object> engineSnapshot(Long projectId) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("projectId", projectId);
        out.put("snapshotAt", LocalDateTime.now().toString());
        ProjectDetailView snapshotProject = projectPort.detailOf(projectId);
        if (snapshotProject != null) {
            out.put("projectName", snapshotProject.name());
            out.put("projectCode", snapshotProject.code());
            out.put("projectStatus", snapshotProject.status());
        }

        // ① 世界时钟（含持续运行/暂停/回补基准/逐时进度）
        ClockView snapshotClock = worldRuntimePort.findClockView(projectId);
        if (snapshotClock != null) {
            Map<String, Object> c = new LinkedHashMap<>();
            c.put("rate", snapshotClock.rate());
            c.put("paused", snapshotClock.paused());
            c.put("worldRunning", snapshotClock.worldRunning());
            c.put("worldStartAt", snapshotClock.worldStartAt() == null ? null : snapshotClock.worldStartAt().toString());
            c.put("worldStartGameHour", snapshotClock.worldStartGameHour());
            c.put("lastGameHour", snapshotClock.lastGameHour());
            c.put("lastEngineRunAt", snapshotClock.lastEngineRunAt() == null ? null : snapshotClock.lastEngineRunAt().toString());
            c.put("lastSimTime", snapshotClock.lastSimTime() == null ? null : snapshotClock.lastSimTime().toString());
            c.put("gameTimeText", snapshotClock.gameTimeText());
            c.put("lastSummary", snapshotClock.lastSummary());
            out.put("clock", c);
        }

        // ② 引擎配置（预算/步长/预算重置时刻）
        Map<String, Object> engineSnapshotOfProject = engineConfigOf(projectId);
        if (engineSnapshotOfProject != null) {
            out.put("engine", engineSnapshotOfProject);
        }

        // ③ 特殊角色状态
        List<Map<String, Object>> characters = new ArrayList<>();
        for (NpcDiagnosticView ch : npcDiagnosticsPort.charactersOfProject(projectId, NpcRefs.TYPE_SPECIAL)) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", ch.characterId());
            m.put("name", ch.name());
            m.put("importance", ch.importance());
            m.put("location", ch.location());
            m.put("currentActivity", ch.currentActivity());
            m.put("roleTitle", ch.title());
            characters.add(m);
        }
        out.put("characters", characters);

        // ④ 普通居民状态（：统一主表 type=common；state/lastAction 来自 actor_state 批量读取，
        // 主表实体已不再承载这两个运行态字段）
        // 批量活动快照改走 P76（返回列表而非 Map，按 ref 建一次索引，顺序与 legacy 一致）
        Map<String, ActivitySnapshot> acts = new LinkedHashMap<>();
        for (ActivitySnapshot a : npcActivityPort.activityByRef(projectId)) {
            if (a.npcRef() != null) {
                acts.put(a.npcRef(), a);
            }
        }
        List<Map<String, Object>> npcs = new ArrayList<>();
        for (NpcDiagnosticView n : npcDiagnosticsPort.charactersOfProject(projectId, NpcRefs.TYPE_COMMON)) {
            Map<String, Object> m = new LinkedHashMap<>();
            ActivitySnapshot u = acts.get(NpcRefs.of(n.characterId()));
            m.put("id", n.characterId());
            m.put("name", n.name());
            m.put("state", u == null ? NpcActivityPort.DEFAULT_ACTIVITY : u.state());
            m.put("lastAction", u == null ? null : u.lastAction());
            m.put("location", n.location());
            npcs.add(m);
        }
        out.put("npcs", npcs);

        // ⑤ 近期事件（最近 30 条，倒序）
        List<Map<String, Object>> events = new ArrayList<>();
        worldEventQueryPort.query(projectId, WorldEventQuery.recent(30)).forEach(ev -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", ev.getId());
            m.put("kind", ev.getKind());
            m.put("source", ev.getSource());
            m.put("visibility", ev.getVisibility());
            m.put("gameHour", ev.getGameHour());
            m.put("title", ev.getTitle());
            m.put("content", ev.getContent());
            m.put("sourceKey", ev.getSourceKey());
            events.add(m);
        });
        out.put("events", events);

        // ⑥ 近期 AI 调用（最近 10 条，倒序）
        List<Map<String, Object>> aiCalls = new ArrayList<>();
        aiCallLogRepository.findTop10ByProjectIdOrderByIdDesc(projectId).forEach(call -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", call.getId());
            m.put("scene", call.getScene());
            m.put("status", call.getStatus());
            m.put("tokens", (call.getTokenIn() == null ? 0 : call.getTokenIn())
                    + "/" + (call.getTokenOut() == null ? 0 : call.getTokenOut()));
            m.put("time", call.getCreatedAt() == null ? null : call.getCreatedAt().toString());
            aiCalls.add(m);
        });
        out.put("recentAiCalls", aiCalls);
        return out;
    }
}
