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

package com.holzyn.actor.domain.world.service;

import com.holzyn.actor.shared.dto.character.CharacterProfileView;
import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.shared.util.JsonUtil;
import com.holzyn.actor.shared.util.PromptPhrases;
import com.holzyn.actor.shared.util.PromptSections;
import com.holzyn.actor.shared.dto.ai.AiUsageRecord;
import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.shared.port.UsageMeter;
import com.holzyn.actor.shared.util.WorldEventCommands;
import com.holzyn.actor.shared.dto.world.WorldEventView;
import com.holzyn.actor.shared.port.world.EvolutionPlayPort;
import com.holzyn.actor.shared.port.world.EvolutionStream;
import com.holzyn.actor.shared.port.world.WorldEventPublishPort;
import com.holzyn.actor.domain.world.entity.ActorEvent;
import com.holzyn.actor.domain.world.entity.ActorEvolution;
import com.holzyn.actor.domain.world.entity.ActorEvolutionParticipant;
import com.holzyn.actor.domain.world.entity.ActorEvolutionTurn;
import com.holzyn.actor.domain.world.entity.ActorScene;
import com.holzyn.actor.domain.world.entity.ActorWorldClock;
import com.holzyn.actor.domain.world.repository.ActorEventRepository;
import com.holzyn.actor.domain.world.repository.ActorEvolutionParticipantRepository;
import com.holzyn.actor.domain.world.repository.ActorEvolutionRepository;
import com.holzyn.actor.domain.world.repository.ActorEvolutionTurnRepository;
import com.holzyn.actor.domain.world.repository.ActorSceneRepository;
import com.holzyn.actor.domain.world.repository.ActorWorldSettingRepository;
import com.holzyn.actor.shared.dto.ai.AiChatRequest;
import com.holzyn.actor.shared.dto.ai.AiChatResult;
import com.holzyn.actor.shared.port.AiGateway;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import com.holzyn.actor.shared.port.TraceContextPort;
import com.holzyn.actor.shared.port.world.WorldClockReadPort;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;
import com.holzyn.actor.domain.world.service.EvolutionDramatizeTrigger;

/**
 * 世界演化机制服务（拆壳，世界域能力提供方；旧 WorldEvolutionService 已物理删除）。
 * <p>职责：实现「场景化世界演化」引擎的世界域<b>机制</b>（创建/推进/加入退场/删除/流式播放循环/
 * 收尾归档/查询）——AI 编排（选角/逐轮编排/逐拍调度与生成）一律走 {@link EvolutionPlayPort}
 * （六组件架构：AI 编排收敛于 agent 域，本服务为世界域机制承载；起不再直连角色扮演组件）。</p>
 * <p>要点：</p>
 * <ul>
 * <li>① 创建/选角：手动指定或委托 {@link EvolutionPlayPort#selectCast} AI 选角；</li>
 * <li>② 逐轮推进：委托 {@link EvolutionPlayPort#orchestrate} AI 编排（角色言行/环境/加入退场/收尾判定）；</li>
 * <li>③ 流式播放循环（群聊式连续演化）：每拍委托 {@link EvolutionPlayPort#scheduleBeat} 选拍、
 * {@link EvolutionPlayPort#generateBeat} 生成本拍，本服务负责播放循环/并发锁/加入退场落库；</li>
 * <li>④ 收尾归档：AI 生成事件（标题+内容）写 actor_event（时间线）+ 给每位参与者（含已退场）写
 * <b>角色级事实记忆</b>（仅当事人知道，非项目级）。</li>
 * </ul>
 * <p>数据来源：actor_evolution / participant / turn、actor_event、actor_memory、世界观、角色卡。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WorldEvolutionMechanismService {

    /** 归档事件生成输出最大 token */
    private static final int ARCHIVE_MAX_TOKENS = 1024;

    /** 归档角色级记忆的重要度（高，优先注入该角色对话） */
    private static final int ARCHIVE_MEMORY_IMPORTANCE = 4;

    /** 归档事件 AI 温度 */
    private static final double ARCHIVE_TEMPERATURE = 0.4;

    /** 流式并发锁：防止同一演化被多个播放流同时推进（单实例内存锁） */
    private final ConcurrentHashMap<Long, AtomicBoolean> streamLocks = new ConcurrentHashMap<>();

    private final ActorEvolutionRepository evolutionRepository;
    private final ActorEvolutionParticipantRepository participantRepository;
    private final ActorEvolutionTurnRepository turnRepository;
    private final ActorSceneRepository sceneRepository;
    private final ActorEventRepository eventRepository;
    private final com.holzyn.actor.shared.port.memory.MemoryPort memoryRepository;
    private final CharacterQueryPort characterQueryPort;
    @org.springframework.beans.factory.annotation.Autowired
    private com.holzyn.actor.shared.port.growth.PersonaPort personaService;
    private final com.holzyn.actor.shared.port.project.ProjectPort projectRepository;
    private final ActorWorldSettingRepository worldSettingRepository;
    private final WorldClockReadPort worldClockService;
    private final AiGateway aiChatGateway;
    private final TraceContextPort traceContextPort;
    private final UsageMeter usageLogService;
    private final IdentityPort currentUserProvider;
    private final WorldEventPublishPort worldEventPublishPort;
    private final ObjectMapper objectMapper;
    /** 角色扮演组件（接线：演化 AI 编排唯一入口，旧壳已拆；本服务为世界域机制承载） */
    private final EvolutionPlayPort evolutionPlayPort;

    /**
     * 世界帧服务（世界演化与游戏时间系统：场景化演化重构——三处注入当前世界帧「今日世界状态」
     * 作导演编排事实源 + 自动演绎背景组装；@Autowired(required=false) 字段注入避免改构造器[存量单测]，
     * null=未装配时世界帧注入降级为空段不阻断演化）
     */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private WorldFrameService worldFrameService;

    /** 演化最大轮次数（超过强制收尾，保证不会无限演化） */
    @Value("${holzyn.actor.evolution.max-turns:20}")
    private int maxTurns;

    // ==================== 创建 ====================

    /**
     * 开始一次世界演化。
     *
     * @param userId 归属用户 ID
     *
     * @param projectId 项目 ID
     *
     * @return 演化会话视图（含参与者）
     */
    @Transactional
    public Map<String, Object> start(Long userId, Long projectId, Map<String, Object> body) {
        requireProject(projectId);
        String mode = body == null || str(body.get("mode")) == null ? "manual" : str(body.get("mode"));
        Long requestedSceneId = asLong(body == null ? null : body.get("sceneId"));
        String requestedBackground = body == null ? null : str(body.get("background"));
        List<Long> requestedCharacterIds = asLongList(body == null ? null : body.get("characterIds"));

        // 用户指定了全部要素或显式 manual：直接用；否则 AI 自动选择缺失要素
        Long sceneId = requestedSceneId;
        String background = requestedBackground;
        String title = null;
        List<Long> characterIds = requestedCharacterIds;
        if ("ai".equals(mode) || characterIds == null || characterIds.isEmpty() || sceneId == null) {
            // 场景化演化重构：AI 选角注入当前世界帧「今日世界状态」（导演上帝视角事实源）
            Map<String, Object> ai = aiSelect(userId, projectId, requestedSceneId, requestedBackground,
                    requestedCharacterIds, frameSummary(projectId));
            sceneId = ai.get("sceneId") == null ? null : asLong(ai.get("sceneId"));
            if (background == null || background.isBlank()) background = str(ai.get("background"));
            if (title == null) title = str(ai.get("title"));
            if (characterIds == null || characterIds.isEmpty()) characterIds = asLongList(ai.get("characterIds"));
        }
        if (characterIds == null || characterIds.isEmpty()) {
            throw new BizException(400, "至少选择一位参与角色（或使用 AI 自动选择）");
        }
        if (background == null || background.isBlank()) {
            background = "Default situation: the characters have gathered here for reasons of their"
                    + " own and a story unfolds naturally.";
        }
        if (title == null || title.isBlank()) {
            title = sceneName(sceneId) + " · world evolution";
        }

        // 校验角色属于项目
        for (Long cid : characterIds) {
            requireCharacterInProject(cid, projectId);
        }

        ActorEvolution evolution = new ActorEvolution();
        evolution.setProjectId(projectId);
        evolution.setSceneId(sceneId);
        evolution.setTitle(title.trim());
        evolution.setBackground(background.trim());
        evolution.setMode("ai".equals(mode) ? "ai" : "manual");
        evolution = evolutionRepository.save(evolution);

        for (Long cid : characterIds) {
            ActorEvolutionParticipant p = new ActorEvolutionParticipant();
            p.setEvolutionId(evolution.getId());
            p.setCharacterId(cid);
            p.setStatus("active");
            participantRepository.save(p);
        }
        // Opening system turn
        addTurn(evolution.getId(), null, "system", "system",
                "Evolution begins: " + title + "\nScene: " + (sceneName(sceneId)) + "\nBackground: "
                        + background + "\nCharacters present: " + characterNames(characterIds));

        log.info("[演化] 开始：项目={} 演化={} 场景={} 角色={}", projectId, evolution.getId(),
                sceneName(sceneId), characterIds);
        return detail(evolution.getId());
    }

    /**
     * AI 自动选择场景/背景/角色（模式 ai 或缺失要素时）。
     *
     * @param userId 归属用户 ID
     *
     * @param projectId 项目 ID
     *
     * @param requestedSceneId 用户指定场景（可空）
     *
     * @param requestedBackground 用户指定背景（可空）
     *
     * @param requestedCharacterIds 用户指定角色（可空）
     *
     * @param worldFrameSummary 当前世界帧「今日世界状态」摘要
     */
    private Map<String, Object> aiSelect(Long userId, Long projectId, Long requestedSceneId,
                                         String requestedBackground, List<Long> requestedCharacterIds,
                                         String worldFrameSummary) {
        // 接线：演化 AI 选角恒走编排端口（旧壳 AI 体已删；六组件架构 AI 编排收敛 agent 域）
        return parseOrchestrationJson(evolutionPlayPort.selectCast(userId, projectId, requestedSceneId,
                requestedBackground, requestedCharacterIds, worldFrameSummary));
    }

    // ==================== 推进 ====================

    /**
     * 推进一轮世界演化（AI 编排角色言行 + 加入/退场 + 收尾判定）。
     *
     * @param userId 归属用户 ID
     *
     * @param evolutionId 演化会话 ID
     *
     * @return 本轮结果（turns/joins/leaves/finished/...）
     */
    @Transactional
    public Map<String, Object> turn(Long userId, Long evolutionId) {
        ActorEvolution evolution = requireEvolution(evolutionId);
        if (!"running".equals(evolution.getStatus())) {
            throw new BizException(400, "演化已结束，无法继续推进");
        }
        List<ActorEvolutionParticipant> active = participantRepository
                .findByEvolutionIdOrderByIdAsc(evolutionId).stream()
                .filter(p -> "active".equals(p.getStatus())).toList();
        if (active.isEmpty()) {
            throw new BizException(400, "场景内没有在场角色，无法推进（可加入角色或结束演化）");
        }
        int fromCount = evolution.getTurnCount() == null ? 0 : evolution.getTurnCount();
        long turnStartMs = System.currentTimeMillis();
        // 控制台日志（对齐 ChatService [对话] 格式）：推进开始，便于观察自动/手动推进节奏
        log.info("[演化] 任务开始：演化={} 第{}轮 在场角色={}个 标题={}", evolutionId, fromCount + 1,
                active.size(), evolution.getTitle());

        // 场景化演化重构：逐轮编排注入当前世界帧「今日世界状态」（导演上帝视角事实源）
        Map<String, Object> plan = orchestrate(userId, evolution, active, frameSummary(evolution.getProjectId()));
        List<Map<String, Object>> turns = castList(plan.get("messages"));
        for (Map<String, Object> t : turns) {
            Long cid = asLong(t.get("characterId"));
            if (cid == null) continue;
            String type = "text".equals(str(t.get("type"))) ? "text" : "action";
            String content = str(t.get("content"));
            if (content == null || content.isBlank()) continue;
            addTurn(evolutionId, cid, "assistant", type, content.trim());
        }
        // 场景环境变化
        String sceneEvent = str(plan.get("sceneEvent"));
        if (sceneEvent != null && !sceneEvent.isBlank()) {
            addTurn(evolutionId, null, "system", "system", PromptSections.ENVIRONMENT + sceneEvent.trim());
        }

        // 加入/退场（带理由，有理有据）
        List<Map<String, Object>> joins = castList(plan.get("joins"));
        for (Map<String, Object> j : joins) {
            Long cid = asLong(j.get("characterId"));
            if (cid == null) continue;
            requireCharacterInProject(cid, evolution.getProjectId());
            ActorEvolutionParticipant p = participantRepository
                    .findByEvolutionIdAndCharacterId(evolutionId, cid).orElseGet(() -> {
                        ActorEvolutionParticipant np = new ActorEvolutionParticipant();
                        np.setEvolutionId(evolutionId);
                        np.setCharacterId(cid);
                        return np;
                    });
            p.setStatus("active");
            p.setLeaveAt(null);
            participantRepository.save(p);
            String reason = str(j.get("reason"));
            addTurn(evolutionId, cid, "system", "system",
                    (charName(cid) + " joins: "
                            + (reason == null || reason.isBlank() ? "walked onto the scene." : reason)));
        }
        List<Map<String, Object>> leaves = castList(plan.get("leaves"));
        for (Map<String, Object> l : leaves) {
            Long cid = asLong(l.get("characterId"));
            if (cid == null) continue;
            ActorEvolutionParticipant p = participantRepository
                    .findByEvolutionIdAndCharacterId(evolutionId, cid).orElse(null);
            if (p != null && "active".equals(p.getStatus())) {
                p.setStatus("left");
                p.setLeaveAt(LocalDateTime.now());
                participantRepository.save(p);
                String reason = str(l.get("reason"));
                addTurn(evolutionId, cid, "system", "system",
                        (charName(cid) + " leaves: "
                                + (reason == null || reason.isBlank() ? "walked off the scene." : reason)));
            }
        }

        // 轮次计数与收尾判定
        int nextCount = (evolution.getTurnCount() == null ? 0 : evolution.getTurnCount()) + 1;
        evolution.setTurnCount(nextCount);
        evolutionRepository.save(evolution);

        int remaining = (int) participantRepository.findByEvolutionIdOrderByIdAsc(evolutionId).stream()
                .filter(p -> "active".equals(p.getStatus())).count();
        boolean shouldFinish = shouldFinish(Boolean.TRUE.equals(plan.get("shouldFinish")), remaining, nextCount, maxTurns);
        String finishReason = str(plan.get("finishReason"));
        if (shouldFinish) {
            if (remaining <= 1 && (finishReason == null || finishReason.isBlank())) {
                finishReason = "Only one character is left, so the conversation cannot go on and the"
                        + " story closes naturally.";
            }
            if (nextCount >= maxTurns && (finishReason == null || finishReason.isBlank())) {
                finishReason = "This evolution has reached its turn limit and closes here.";
            }
            addTurn(evolutionId, null, "system", "system",
                    PromptSections.CLOSING + " " + (finishReason == null || finishReason.isBlank()
                            ? "The story closes naturally." : finishReason));
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("evolutionId", evolutionId);
        out.put("turnCount", nextCount);
        out.put("turns", turns);
        out.put("sceneEvent", sceneEvent);
        out.put("joins", joins);
        out.put("leaves", leaves);
        out.put("shouldFinish", shouldFinish);
        out.put("finishReason", finishReason);
        out.put("summary", str(plan.get("summary")));
        out.put("remainingCharacters", remaining);
        out.put("finished", false);
        if (shouldFinish) {
            Map<String, Object> archive = finish(userId, evolutionId);
            out.put("finished", true);
            out.put("archive", archive);
        }
        // 控制台日志（对齐 ChatService [对话] 格式）：推进结束，输出本轮统计便于调试
        log.info("[演化] 任务结束：演化={} 第{}轮 耗时={}ms 消息={}条 环境变化={} 加入={} 退场={} 收尾={} 摘要={}",
                evolutionId, nextCount, System.currentTimeMillis() - turnStartMs, turns.size(),
                sceneEvent == null || sceneEvent.isBlank() ? 0 : 1, joins.size(), leaves.size(),
                shouldFinish, str(plan.get("summary")));
        return out;
    }

    /**
     * AI 编排一轮（演化导演）。
     * <p>接线：演化 AI 编排<b>恒委托</b>角色扮演组件 {@link RoleplayService#orchestrateEvolution}
     * （六组件架构 AI 编排收敛 agent 域；旧壳 AI 体已随旧 WorldEvolutionService 物理删除，不再有回退分支）。
     * 编排注入当前世界帧摘要（worldFrameSummary），导演读世界帧作事实源。</p>
     *
     * @param userId 归属用户 ID
     *
     * @param evolution 演化会话
     *
     * @param active 在场角色
     *
     * @param worldFrameSummary 当前世界帧「今日世界状态」摘要（可空）
     *
     * @return 编排计划（messages/sceneEvent/joins/leaves/shouldFinish/finishReason/summary）
     */
    private Map<String, Object> orchestrate(Long userId, ActorEvolution evolution,
                                            List<ActorEvolutionParticipant> active,
                                            String worldFrameSummary) {
        return parseOrchestrationJson(evolutionPlayPort.orchestrate(userId, evolution.getProjectId(),
                evolution.getId(), evolution.getSceneId(), evolution.getBackground(),
                active.stream().map(ActorEvolutionParticipant::getCharacterId).toList(),
                worldFrameSummary));
    }

    /**
     * 解析 AI 编排输出（静态纯逻辑，可单测）。
     * <p>规则：只保留在场角色的 messages；空 messages 时用首位在场角色兜底一句推进；
     * joins/leaves 输出 {characterId, reason}；shouldFinish/finishReason/summary 透传。</p>
     *
     * @param json AI 输出文本
     *
     * @param activeIds 当前在场角色 ID 列表
     *
     * @return 编排计划 Map（无有效 JSON 返回 null）
     */
    static Map<String, Object> parsePlan(String json, List<Long> activeIds) {
        if (json == null) {
            return null;
        }
        try {
            String extracted = JsonUtil.extractJson(json);
            if (extracted == null) {
                return null;
            }
            JsonNode node = new ObjectMapper().readTree(extracted);
            Map<String, Object> plan = new LinkedHashMap<>();
            List<Map<String, Object>> messages = new ArrayList<>();
            for (JsonNode m : node.path("messages")) {
                Long cid = m.path("characterId").asLong(-1);
                if (cid <= 0 || activeIds == null || !activeIds.contains(cid)) {
                    continue;
                }
                Map<String, Object> msg = new LinkedHashMap<>();
                msg.put("characterId", cid);
                msg.put("type", "text".equals(m.path("type").asText("text")) ? "text" : "action");
                msg.put("content", m.path("content").asText(""));
                if (msg.get("content") != null && !String.valueOf(msg.get("content")).isBlank()) {
                    messages.add(msg);
                }
            }
            if (messages.isEmpty() && activeIds != null && !activeIds.isEmpty()) {
                messages.add(Map.of("characterId", activeIds.get(0), "type", "text", "content", "……"));
            }
            plan.put("messages", messages);
            plan.put("sceneEvent", node.path("sceneEvent").asText(""));
            plan.put("joins", nodeArrayOf(node, "joins"));
            plan.put("leaves", nodeArrayOf(node, "leaves"));
            plan.put("shouldFinish", node.path("shouldFinish").asBoolean(false));
            plan.put("finishReason", node.path("finishReason").asText(""));
            plan.put("summary", node.path("summary").asText(""));
            return plan;
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 解析 joins/leaves 数组（静态，{characterId, reason}）。
     *
     * @param node JSON 节点
     *
     * @return 解析后的列表
     */
    private static List<Map<String, Object>> nodeArrayOf(JsonNode node, String field) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (JsonNode item : node.path(field)) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("characterId", item.path("characterId").asLong(-1));
            m.put("reason", item.path("reason").asText(""));
            out.add(m);
        }
        return out;
    }

    // ==================== 手动加入/退场 ====================

    /**
     * 手动加入一位角色（用户操作，系统消息说明）。
     *
     * @param userId 归属用户 ID
     *
     * @param evolutionId 演化会话 ID
     *
     * @param characterId 角色 ID
     */
    @Transactional
    public void join(Long userId, Long evolutionId, Long characterId) {
        ActorEvolution evolution = requireEvolution(evolutionId);
        if (!"running".equals(evolution.getStatus())) {
            throw new BizException(400, "演化已结束，无法加入角色");
        }
        requireCharacterInProject(characterId, evolution.getProjectId());
        ActorEvolutionParticipant p = participantRepository
                .findByEvolutionIdAndCharacterId(evolutionId, characterId).orElseGet(() -> {
                    ActorEvolutionParticipant np = new ActorEvolutionParticipant();
                    np.setEvolutionId(evolutionId);
                    np.setCharacterId(characterId);
                    return np;
                });
        p.setStatus("active");
        p.setLeaveAt(null);
        participantRepository.save(p);
        addTurn(evolutionId, characterId, "system", "system",
                charName(characterId) + " was invited onto the scene (player action).");
        log.info("[演化] 手动加入角色：演化={} 角色={}", evolutionId, characterId);
    }

    /**
     * 手动退场一位角色（用户操作，系统消息说明）。
     *
     * @param userId 归属用户 ID
     *
     * @param evolutionId 演化会话 ID
     *
     * @param characterId 角色 ID
     */
    @Transactional
    public void leave(Long userId, Long evolutionId, Long characterId) {
        ActorEvolution evolution = requireEvolution(evolutionId);
        if (!"running".equals(evolution.getStatus())) {
            throw new BizException(400, "演化已结束，无法操作角色");
        }
        ActorEvolutionParticipant p = participantRepository
                .findByEvolutionIdAndCharacterId(evolutionId, characterId)
                .orElseThrow(() -> new BizException(404, "该角色不在演化中"));
        if ("active".equals(p.getStatus())) {
            p.setStatus("left");
            p.setLeaveAt(LocalDateTime.now());
            participantRepository.save(p);
            addTurn(evolutionId, characterId, "system", "system",
                    charName(characterId) + " walked off the scene (player action).");
        }
        log.info("[演化] 手动退场角色：演化={} 角色={}", evolutionId, characterId);
    }

    /**
     * 删除演化会话。
     * <p>级联清理参与者与轮次消息；已归档的事件（时间线节点）保留（保留编年史，避免事件孤儿化）。
     * 演化正在播放中禁止删除。</p>
     *
     * @param userId 归属用户 ID
     *
     * @param evolutionId 演化会话 ID
     */
    @Transactional
    public void delete(Long userId, Long evolutionId) {
        ActorEvolution evolution = requireEvolution(evolutionId, userId);
        AtomicBoolean lock = streamLocks.get(evolutionId);
        if (lock != null && lock.get()) {
            throw new BizException(400, "演化正在播放中，请先停止播放再删除");
        }
        // 级联清理：参与者 + 轮次消息 + 演化会话本体（归档事件保留在时间线）
        participantRepository.deleteByEvolutionId(evolutionId);
        turnRepository.deleteByEvolutionId(evolutionId);
        evolutionRepository.delete(evolution);
        streamLocks.remove(evolutionId);
        log.info("[演化] 删除：演化={} 项目={}", evolutionId, evolution.getProjectId());
    }

    // ==================== 群聊式连续演化 ====================

    /** Event output used by both the legacy emitter and backend-owned playback tasks. */
    @FunctionalInterface
    public interface EventSink {
        boolean send(String name, Object data);
    }

    private static final class SseEmitterSink implements EventSink {
        private final SseEmitter emitter;

        SseEmitterSink(SseEmitter emitter) {
            this.emitter = emitter;
        }

        @Override
        public boolean send(String name, Object data) {
            try {
                emitter.send(SseEmitter.event().name(name).data(data));
                return true;
            } catch (Exception disconnected) {
                return false;
            }
        }
    }

    /**
     * Runs continuous evolution playback directly against an event sink.
     *
     * The caller owns ownership and cancellation through alive. A false sink result stops this playback
     * view; task cancellation is signalled through alive so explicit stops unwind generation at beat boundaries.
     */
    public void runStream(Long evolutionId, Long userId, EventSink sink, AtomicBoolean alive) {
        ActorEvolution evolution = requireEvolution(evolutionId, userId);
        if (!"running".equals(evolution.getStatus())) {
            pushEventSafe(sink, "error", Map.of("message", "演化已结束，无法继续播放"));
            return;
        }
        AtomicBoolean lock = streamLocks.computeIfAbsent(evolutionId, k -> new AtomicBoolean(false));
        if (!lock.compareAndSet(false, true)) {
            pushEventSafe(sink, "error", Map.of("message", "该演化已在播放中，请先停止"));
            return;
        }
        long streamStart = System.currentTimeMillis();
        int beats = 0;
        log.info("[演化-流] 任务开始：演化={} 标题={}", evolutionId, evolution.getTitle());
        try {
            while (alive.get()) {
                List<ActorEvolutionParticipant> active = participantRepository
                        .findByEvolutionIdOrderByIdAsc(evolutionId).stream()
                        .filter(p -> "active".equals(p.getStatus())).toList();
                if (active.size() <= 1) {
                    log.info("[演化-流] 场景只剩 {} 名角色，自动收尾归档：演化={}", active.size(), evolutionId);
                    Map<String, Object> archive = finish(userId, evolutionId);
                    pushEventSafe(sink, "finished", archive == null ? Map.of() : archive);
                    break;
                }
                if (!alive.get()) {
                    break;
                }
                Map<String, Object> decision = parseOrchestrationJson(evolutionPlayPort.scheduleBeat(userId,
                        evolution.getProjectId(), evolution.getId(), evolution.getSceneId(),
                        evolution.getBackground(),
                        active.stream().map(ActorEvolutionParticipant::getCharacterId).toList(),
                        evolution.getTurnCount() == null ? 0 : evolution.getTurnCount(),
                        frameSummary(evolution.getProjectId())));
                if (decision == null || !alive.get()) {
                    break;
                }
                pushEvent(sink, "schedule", decision);
                String sceneEvent = str(decision.get("sceneEvent"));
                if (sceneEvent != null && !sceneEvent.isBlank()) {
                    String sys = PromptSections.ENVIRONMENT + sceneEvent.trim();
                    addTurn(evolutionId, null, "system", "system", sys);
                    pushEvent(sink, "system", Map.of("content", sys));
                }
                applyJoinsLeaves(userId, evolution, castList(decision.get("joins")),
                        castList(decision.get("leaves")), sink);
                Long cid = asLong(decision.get("characterId"));
                if (cid != null) {
                    String beatType = "action".equals(str(decision.get("beatType"))) ? "action" : "text";
                    boolean ok = evolutionPlayPort.generateBeat(
                            new SseEvolutionStream(sink, alive), evolution.getId(),
                            evolution.getProjectId(), evolution.getSceneId(), evolution.getBackground(),
                            cid, userId, beatType, str(decision.get("reason")),
                            frameSummary(evolution.getProjectId()));
                    if (!ok) {
                        break;
                    }
                }
                beats++;
                int nextCount = (evolution.getTurnCount() == null ? 0 : evolution.getTurnCount()) + 1;
                evolution.setTurnCount(nextCount);
                evolutionRepository.save(evolution);
            }
            if (alive.get()) {
                log.info("[演化-流] 任务结束：演化={} 共推进 {} 节拍 耗时={}ms", evolutionId, beats,
                        System.currentTimeMillis() - streamStart);
            } else {
                log.info("[演化-流] 任务被手动停止：演化={} 已推进 {} 节拍", evolutionId, beats);
            }
        } catch (Exception e) {
            String errMsg = e.getMessage() == null ? "" : e.getMessage();
            if (!errMsg.contains("SSE 连接已断开")) {
                log.warn("[演化-流] 任务异常：演化={} : {}", evolutionId, e.getMessage());
                pushEventSafe(sink, "error", Map.of("message", friendlyEvolutionError(e)));
            }
        } finally {
            lock.set(false);
        }
    }

    /**
     * Legacy SSE entry point; the connection only displays playback and closing it still stops the old caller.
     */
    public void stream(SseEmitter emitter, Long evolutionId, Long userId, AtomicBoolean alive) {
        try {
            runStream(evolutionId, userId, new SseEmitterSink(emitter), alive);
        } finally {
            try {
                emitter.complete();
            } catch (Exception ignored) {
                // Already closed by the container.
            }
        }
    }

    /**
     * 应用调度中的加入/退场（低频、有理有据），并推送系统消息。
     *
     * @param userId 归属用户 ID
     *
     * @param evolution 演化会话
     *
     * @param joins 加入列表
     *
     * @param leaves 退场列表
     *
     * @param sink Event output for this playback.
     */
    private void applyJoinsLeaves(Long userId, ActorEvolution evolution, List<Map<String, Object>> joins,
                                  List<Map<String, Object>> leaves, EventSink sink) {
        for (Map<String, Object> j : joins) {
            Long cid = asLong(j.get("characterId"));
            if (cid == null) {
                continue;
            }
            requireCharacterInProject(cid, evolution.getProjectId());
            ActorEvolutionParticipant p = participantRepository
                    .findByEvolutionIdAndCharacterId(evolution.getId(), cid).orElseGet(() -> {
                        ActorEvolutionParticipant np = new ActorEvolutionParticipant();
                        np.setEvolutionId(evolution.getId());
                        np.setCharacterId(cid);
                        return np;
                    });
            p.setStatus("active");
            p.setLeaveAt(null);
            participantRepository.save(p);
            String reason = str(j.get("reason"));
            String sys = charName(cid) + " joins: "
                    + (reason == null || reason.isBlank() ? "walked onto the scene." : reason);
            addTurn(evolution.getId(), cid, "system", "system", sys);
            pushEvent(sink, "system", Map.of("content", sys));
        }
        for (Map<String, Object> l : leaves) {
            Long cid = asLong(l.get("characterId"));
            if (cid == null) {
                continue;
            }
            ActorEvolutionParticipant p = participantRepository
                    .findByEvolutionIdAndCharacterId(evolution.getId(), cid).orElse(null);
            if (p != null && "active".equals(p.getStatus())) {
                p.setStatus("left");
                p.setLeaveAt(LocalDateTime.now());
                participantRepository.save(p);
                String reason = str(l.get("reason"));
                String sys = charName(cid) + " leaves: "
                        + (reason == null || reason.isBlank() ? "walked off the scene." : reason);
                addTurn(evolution.getId(), cid, "system", "system", sys);
                pushEvent(sink, "system", Map.of("content", sys));
            }
        }
    }

    /**
     * Publishes one playback event; false from the sink aborts the loop.
     */
    private void pushEvent(EventSink sink, String name, Map<String, Object> data) {
        if (!sink.send(name, data)) {
            throw new RuntimeException("SSE 连接已断开");
        }
    }

    /**
     * Publishes an event without letting a detached display break early validation paths.
     */
    private void pushEventSafe(EventSink sink, String name, Map<String, Object> data) {
        sink.send(name, data);
    }

    /**
     * 生成失败的用户友好提示。
     *
     * @param e 异常
     *
     * @return 中文提示
     */
    private String friendlyEvolutionError(Exception e) {
        if (e instanceof BizException be) {
            return be.getMessage();
        }
        if (e instanceof com.holzyn.actor.shared.error.AiCallException ae) {
            return ae.getMessage();
        }
        return "演化播放失败：" + (e.getMessage() == null ? "未知错误" : e.getMessage());
    }

    // ==================== 重大世界帧事件触发演绎 ====================

    /**
     * 重大世界帧事件触发演绎（主方案 §4.5：world_frame 事件重要度 ≥ 阈值时自动创建一场演化会话
     * 去「演绎」该事件，导演式呈现；由 {@link EvolutionDramatizeTrigger} 事件总线订阅者调用）。
     * <p>创建语义：标题=「【演绎】{事件标题}」；background=「演绎目标：
     * {事件内容}」+ 当前世界帧「今日世界状态」摘要；AI 选角（selectEvolutionCast，模式=ai，场景/角色
     * 由 AI 依事件与世界观选择）；创建即 running，用户可在演化页手动播放/推进；失败抛出由触发方隔离。</p>
     *
     * @param projectId 项目 ID
     *
     * @param event 触发的世界帧事件（kind=world_frame/source=engine，非空）
     *
     * @return 演化会话详情（含参与者）
     */
    @Transactional
    public Map<String, Object> startDramatization(Long projectId, WorldEventView event) {
        String title = PromptSections.STAGING + " " + (event.title() == null || event.title().isBlank()
                ? "world frame event" : event.title().trim());
        StringBuilder background = new StringBuilder("Staging goal: ");
        if (event.content() != null && !event.content().isBlank()) {
            background.append(event.content().trim());
        } else {
            background.append("Re-enact and develop this world event. The event details are missing;"
                    + " stage it from the title and the current world state.");
        }
        String summary = frameSummary(projectId);
        if (!summary.isBlank()) {
            background.append("\n\n").append(PromptSections.WORLD_STATE).append('\n').append(summary);
        }
        log.info("[演化] 重大世界帧事件触发演绎：project={} event={} 标题={}", projectId, event.id(), title);
        return start(currentUserProvider.currentUserId(), projectId,
                Map.of("mode", "ai", "title", title, "background", background.toString()));
    }

    // ==================== 结束归档 ====================

    /**
     * 结束演化并归档：AI 生成事件（标题+内容）写入 actor_event；给每位参与者（含已退场）
     * 写入<b>角色级事实记忆</b>（仅当事人知道，防止不相干角色知晓这段经历）。
     *
     * @param userId 归属用户 ID
     *
     * @param evolutionId 演化会话 ID
     */
    @Transactional
    public Map<String, Object> finish(Long userId, Long evolutionId) {
        // 显式 userId 归属校验：本方法会被演化流式线程调用（无 SecurityContext，不能走 requireEvolution(id)）
        ActorEvolution evolution = requireEvolution(evolutionId, userId);
        if ("finished".equals(evolution.getStatus()) && evolution.getEventId() != null) {
            return Map.of("event", eventVO(eventRepository.findById(evolution.getEventId()).orElse(null)),
                    "memoryCount", 0, "already", true);
        }
        // ① AI 生成归档事件
        String archiveJson = archiveEvent(userId, evolution);
        ActorEvent event = new ActorEvent();
        event.setProjectId(evolution.getProjectId());
        // 场景化演化重构（主方案 §4.5）：演化归档事件 kind 统一为 world_frame 子类
        // （source=evolution，保留 evolutionId 追溯——时间线与世界帧事件体系同类别）
        event.setKind("world_frame");
        event.setSceneId(evolution.getSceneId());
        event.setEvolutionId(evolution.getId());
        event.setSource("evolution");
        // 收口：AI 输出的标题长度不可控，而本方法在事件总线发布开关关闭时会
        // 用同一实体**直写落库**（绕过总线的截断），故此处按列宽截断（title 200）。
        event.setTitle(com.holzyn.actor.domain.world.event.ActorEventFields.truncate(
                str(com.holzyn.actor.domain.world.support.JsonField.extractField(archiveJson, "title")),
                com.holzyn.actor.domain.world.event.ActorEventFields.TITLE_MAX));
        event.setContent(str(com.holzyn.actor.domain.world.support.JsonField.extractField(archiveJson, "content")));
        if (event.getContent() == null || event.getContent().isBlank()) {
            event.setContent("(this evolution left no clear record)");
        }
        event.setGameHour(currentGameHour(evolution.getProjectId()));

        // （世界事件总线）：演化归档统一经 publish（含 visibility=global + 参与者 character_refs +
        // payload=归档摘要 + 幂等键 evolution:{id}，修断链2 归档侧）——时间线多出演化节点、事件流广播。
        // 事件发布开关关闭时 publish 返回 null → 直写落库兜底（演化归档必须持久化，不依赖开关）。
        List<ActorEvolutionParticipant> participants = participantRepository
                .findByEvolutionIdOrderByIdAsc(evolutionId);
        ActorEvent published = publishEvolutionEvent(userId, evolution, event, participants, archiveJson);
        event = published != null ? published : eventRepository.save(event);

        // ② 给每位参与者（含已退场）写角色级事实记忆（仅当事人，participants 已在上方取出）
        int memoryCount = 0;
        String memoryContent = PromptSections.EVOLUTION_MARK + " "
                + (event.getTitle() == null ? "" : event.getTitle() + ": ") + event.getContent();
        for (ActorEvolutionParticipant p : participants) {
            Long evolutionProjectId = evolution.getProjectId();
            Long participantId = p.getCharacterId();
            if (evolutionProjectId == null || participantId == null) {
                continue;
            }
            memoryRepository.recordMilestone(evolutionProjectId, participantId, memoryContent,
                    ARCHIVE_MEMORY_IMPORTANCE);
            memoryCount++;
        }

        // ③ 更新演化状态
        evolution.setStatus("finished");
        evolution.setEventId(event.getId());
        evolution.setAiSummary(event.getContent());
        evolution.setFinishedAt(LocalDateTime.now());
        evolutionRepository.save(evolution);

        log.info("[演化] 结束归档：演化={} 事件={} 记忆={} 条（仅当事人）", evolutionId, event.getId(), memoryCount);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("event", eventVO(event));
        out.put("memoryCount", memoryCount);
        return out;
    }

    /**
 * 演化归档发布到世界事件总线。
     * <p>（主方案 §4.5）：kind 统一为 <b>world_frame</b>子类、source=<b>evolution</b>（保留区分）、
     * visibility=global（大事记级，全项目知晓）、characterRefs=参与者（special:{id}，含已退场）、
     * sceneId/evolutionId 追溯保留、payload=归档 JSON（title/content）、game_hour 沿用归档时刻、
     * source_key=evolution:{evolutionId}（幂等，防重复归档发布）。
     * ⚠️ source=evolution 同时作为 EvolutionDramatizeTrigger 的防环依据（归档事件不触发演绎）。</p>
     *
     * @param userId 归属用户 ID
     *
     * @param evolution 演化会话
     *
     * @param event 已组装的归档事件实体（字段取自 archiveJson）
     *
     * @param participants 参与者列表（含已退场）
     *
     * @param archiveJson 归档 AI 输出 JSON（title/content）
     *
     * @return 发布成功的事件实体；开关关闭/失败返回 null（由调用方直写兜底）
     */
    private ActorEvent publishEvolutionEvent(Long userId, ActorEvolution evolution, ActorEvent event,
                                             List<ActorEvolutionParticipant> participants, String archiveJson) {
        try {
            List<String> refs = participants.stream()
                    .map(p -> com.holzyn.actor.shared.util.NpcRefs.of(p.getCharacterId()))
                    .toList();
            WorldEventView published = worldEventPublishPort.publish(userId, evolution.getProjectId(),
                    WorldEventCommands.builder()
                    .kind("world_frame")
                    .source("evolution")
                    .characterRefs(refs)
                    .sceneId(evolution.getSceneId())
                    .evolutionId(evolution.getId())
                    .visibility("global")
                    .title(event.getTitle())
                    .content(event.getContent())
                    .payloadJson(archiveJson)
                    .importance(4)
                    .gameHour(event.getGameHour())
                    .sourceKey("evolution:" + evolution.getId())
                    .build());
            return published == null ? null : eventRepository.findById(published.id()).orElse(null);
        } catch (Exception e) {
            log.warn("[演化] 归档事件发布失败，直写兜底：演化={} : {}", evolution.getId(), e.getMessage());
            return null;
        }
    }

    /**
     * AI 生成归档事件（标题+内容）。
     *
     * @param userId 归属用户 ID
     *
     * @param evolution 演化会话
     *
     * @return JSON 文本 {title, content}
     */
    private String archiveEvent(Long userId, ActorEvolution evolution) {
        List<ActorEvolutionTurn> turns = turnRepository.findByEvolutionIdOrderByIdAsc(evolution.getId());
        String transcript = turns.stream()
                .map(t -> (t.getCharacterId() == null ? "[" + typeLabel(t.getType()) + "] "
                        : charName(t.getCharacterId()) + ": ") + t.getContent())
                .collect(Collectors.joining("\n"));
        if (transcript.length() > 6000) {
            transcript = transcript.substring(transcript.length() - 6000);
        }
        String prompt = """
                You are the chronicler of this world. Archive the evolution below as one world event.
                Output a single JSON object and nothing else.

                - Output shape -
                { "title": "event title, one sentence (e.g. a quiet talk in a late-night cafe)", "content": "event content, at most 120 words: time and place, what happened, the key exchange or action, and how it ended" }

                - Rules -
                1. Record only what objectively happened; add no setting that did not occur.
                2. The content must let someone who was present recall and retell it; do not replay every line.

                - World setting -
                %s

                - Evolution transcript -
                %s
                """.formatted(
                worldSettingRepository.findTopByProjectIdOrderByVersionDesc(evolution.getProjectId())
                        .map(s -> s.getFreeText()).orElse("(not provided)"),
                transcript.isBlank() ? "(empty)" : transcript);

        AiChatRequest req = new AiChatRequest(null, List.of(
                new AiChatRequest.ChatMessage("system", PromptPhrases.JSON_ONLY),
                new AiChatRequest.ChatMessage("user", prompt)), ARCHIVE_TEMPERATURE, ARCHIVE_MAX_TOKENS, true);
        try {
            AiChatResult result = traceContextPort.traceAiCall("world_event", null, () ->
                    aiChatGateway.chatCompletion(userId, evolution.getProjectId(), null, req));
            // A4 修复：用量 scene 与 trace scene（world_event）对齐
            usageLogService.record(new AiUsageRecord(userId, evolution.getProjectId(), null,
                    result.providerId(), result.model(), "world_event",
                    result.promptTokens(), result.completionTokens(),
                    result.cacheHitTokens(), result.cacheMissTokens(), 0));
            String json = JsonUtil.extractJson(result.content());
            if (json != null) {
                return json;
            }
        } catch (Exception e) {
            log.warn("[演化] 归档 AI 调用失败，使用摘要兜底: {}", e.getMessage());
        }
        // 兜底：用演化标题 + 最后一条摘要
        return "{\"title\":\"" + (evolution.getTitle() == null ? "世界演化" : evolution.getTitle())
                + "\",\"content\":\"" + (evolution.getBackground() == null ? "" : evolution.getBackground().replace("\"", ""))
                + "\"}";
    }

    // ==================== 查询 ====================

    /**
     * 项目演化会话列表（进行中优先）。
     *
     * @param userId 归属用户 ID
     *
     * @param projectId 项目 ID
     *
     * @return 演化会话视图列表
     */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> list(Long userId, Long projectId) {
        requireProject(projectId);
        return evolutionRepository.findByProjectIdOrderByStatusAscIdDesc(projectId).stream()
                .map(this::summaryVO).toList();
    }

    /**
     * 演化会话详情（含参与者与轮次消息）。
     *
     * @param userId 归属用户 ID
     *
     * @param evolutionId 演化会话 ID
     *
     * @return 详情视图
     */
    @Transactional(readOnly = true)
    public Map<String, Object> detail(Long evolutionId) {
        ActorEvolution evolution = requireEvolution(evolutionId);
        Map<String, Object> vo = new LinkedHashMap<>();
        vo.put("id", evolution.getId());
        vo.put("projectId", evolution.getProjectId());
        vo.put("sceneId", evolution.getSceneId());
        vo.put("sceneName", sceneName(evolution.getSceneId()));
        vo.put("title", evolution.getTitle());
        vo.put("background", evolution.getBackground());
        vo.put("mode", evolution.getMode());
        vo.put("status", evolution.getStatus());
        vo.put("turnCount", evolution.getTurnCount());
        vo.put("eventId", evolution.getEventId());
        vo.put("aiSummary", evolution.getAiSummary());
        vo.put("finishedAt", evolution.getFinishedAt());
        vo.put("createdAt", evolution.getCreatedAt());
        vo.put("participants", participantRepository.findByEvolutionIdOrderByIdAsc(evolutionId).stream()
                .map(p -> {
                    // 必须用可变 Map：leaveAt 对在场参与者为 null，Map.of 遇 null 值会抛 NPE
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("characterId", p.getCharacterId());
                    m.put("name", charName(p.getCharacterId()));
                    m.put("status", p.getStatus());
                    m.put("joinAt", p.getJoinAt());
                    m.put("leaveAt", p.getLeaveAt());
                    return m;
                })
                .toList());
        vo.put("turns", turnRepository.findByEvolutionIdOrderByIdAsc(evolutionId).stream()
                .map(t -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", t.getId());
                    m.put("characterId", t.getCharacterId());
                    m.put("characterName", t.getCharacterId() == null ? null : charName(t.getCharacterId()));
                    m.put("role", t.getRole());
                    m.put("type", t.getType());
                    m.put("content", t.getContent());
                    m.put("createdAt", t.getCreatedAt());
                    return m;
                })
                .toList());
        return vo;
    }

    /**
     * 演化会话摘要视图（列表用）。
     *
     * @param evolution 演化会话
     *
     * @return 摘要视图
     */
    private Map<String, Object> summaryVO(ActorEvolution evolution) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", evolution.getId());
        m.put("projectId", evolution.getProjectId());
        m.put("sceneId", evolution.getSceneId());
        m.put("sceneName", sceneName(evolution.getSceneId()));
        m.put("title", evolution.getTitle());
        m.put("mode", evolution.getMode());
        m.put("status", evolution.getStatus());
        m.put("turnCount", evolution.getTurnCount());
        m.put("eventId", evolution.getEventId());
        m.put("aiSummary", evolution.getAiSummary());
        m.put("finishedAt", evolution.getFinishedAt());
        m.put("createdAt", evolution.getCreatedAt());
        m.put("participantCount", participantRepository.findByEvolutionIdOrderByIdAsc(evolution.getId()).size());
        return m;
    }

    // ==================== 辅助 ====================

    /**
     * 收尾判定（静态纯逻辑，可单测）。
     * <p>规则：AI 判定收束 / 在场角色 ≤ 1 / 达到轮次上限（保证不会无限演化），任一成立即收尾。</p>
     *
     * @param aiFinish AI 是否判定剧情收束
     *
     * @param remaining 当前在场角色数
     *
     * @param turnCount 已推进轮次数
     *
     * @param maxTurns 轮次上限
     *
     * @return true 表示应开始收尾
     */
    public static boolean shouldFinish(boolean aiFinish, int remaining, int turnCount, int maxTurns) {
        return aiFinish || remaining <= 1 || (maxTurns > 0 && turnCount >= maxTurns);
    }

    /**
     * 写入一条演化轮次消息。
     */
    private void addTurn(Long evolutionId, Long characterId, String role, String type, String content) {
        ActorEvolutionTurn turn = new ActorEvolutionTurn();
        turn.setEvolutionId(evolutionId);
        turn.setCharacterId(characterId);
        turn.setRole(role);
        turn.setType(type);
        turn.setContent(content);
        turn.setGameHour(currentGameHourOf(evolutionId));
        turnRepository.save(turn);
    }

    /**
     * 当前游戏时刻（小时数）。
     * <p>时间口径统一：委托 {@link WorldClockReadPort#currentGameHour}（=引擎推进位置，
     * 世界权威时间），不再按真实锚点 × 速率流动换算。</p>
     */
    private Long currentGameHour(Long projectId) {
        try {
            return worldClockService.currentGameHour(projectId);
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 演化会话的当前游戏时刻（通过演化查项目）。
     */
    private Long currentGameHourOf(Long evolutionId) {
        try {
            ActorEvolution ev = evolutionRepository.findById(evolutionId).orElse(null);
            return ev == null ? null : currentGameHour(ev.getProjectId());
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 当前世界帧「今日世界状态」紧凑摘要。
     * <p>上帝视角直读 active 帧（WorldFrameService.activeFrameSummary，纯文本零 AI、总长截断 400）；
     * 无 active 帧 / 服务未装配 / 异常 → 返回空串（三处注入侧静默降级为空段，不阻断演化）。</p>
     *
     * @param projectId 项目 ID
     *
     * @return 紧凑摘要文本（可空串）
     */
    private String frameSummary(Long projectId) {
        if (worldFrameService == null || projectId == null) {
            return "";
        }
        try {
            return worldFrameService.activeFrameSummary(projectId);
        } catch (Exception e) {
            log.warn("[演化] 世界帧摘要获取失败（降级空段）：project={} : {}", projectId, e.getMessage());
            return "";
        }
    }

    /**
     * 角色人设摘要（从角色卡提取关键信息；无卡时用档案 detail）。
     *
     * @param characterId 角色 ID
     *
     * @return 人设摘要文本
     */
    private String personaSummary(Long characterId) {
        CharacterProfileView ch = characterQueryPort.profileOf(characterId);
        if (ch == null) return "";
        com.holzyn.actor.shared.dto.growth.PersonaBriefView brief =
                 personaService.personaBrief(characterId);
        if (brief != null) {
            StringBuilder sb = new StringBuilder();
            sb.append("Standing: ").append(brief.identityTitle())
                    .append("; social class: ").append(brief.socialClass());
            sb.append("\nTraits: ").append(String.join(", ", brief.traitsSummary()));
            sb.append("\nGoals: ").append(String.join(", ", brief.lifeGoals()));
            sb.append("\nSpeech style: ").append(brief.register());
            return sb.toString();
        }
        return "Profile: " + (ch.detail() == null ? "" : ch.detail());
    }

    /**
     * Scene background: the evolution scene plus the evolution's own setting.
     */
    private String buildSceneBackground(ActorEvolution evolution) {
        StringBuilder sb = new StringBuilder();
        if (evolution.getSceneId() != null) {
            sceneRepository.findById(evolution.getSceneId()).ifPresent(s -> {
                sb.append("Place: ").append(s.getName());
                if (s.getDescription() != null) sb.append(" (").append(s.getDescription()).append(")");
                if (s.getBackground() != null) sb.append("\nScene background: ").append(s.getBackground());
            });
        } else {
            sb.append("World-wide evolution, with no fixed place.");
        }
        if (evolution.getBackground() != null && !evolution.getBackground().isBlank()) {
            sb.append("\nSetting for this evolution: ").append(evolution.getBackground());
        }
        return sb.toString();
    }

    /**
     * Resolve a scene name.
     *
     * @param sceneId scene id (nullable)
     *
     * @return scene name, or the world-wide label when there is none
     */
    private String sceneName(Long sceneId) {
        if (sceneId == null) return "world-wide";
        return sceneRepository.findById(sceneId).map(ActorScene::getName).orElse("scene " + sceneId);
    }

    /**
     * Resolve a character name.
     *
     * @param characterId character id
     *
     * @return character name, or a placeholder when the profile is missing
     */
    private String charName(Long characterId) {
        if (characterId == null) return "system";
        CharacterProfileView ch = characterQueryPort.profileOf(characterId);
        return ch == null || ch.name() == null ? "character " + characterId : ch.name();
    }

    /**
     * Join a list of character names.
     */
    private String characterNames(List<Long> ids) {
        return ids.stream().map(this::charName).collect(Collectors.joining(", "));
    }

    /**
     * Turn type label as it appears in the transcript handed to the model.
     */
    private String typeLabel(String type) {
        return switch (type == null ? "" : type) {
            case "action" -> "action";
            case "system" -> "system";
            case "event" -> "event";
            default -> "speech";
        };
    }

    /**
     * 事件视图。
     */
    private Map<String, Object> eventVO(ActorEvent e) {
        if (e == null) return Map.of();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", e.getId());
        m.put("projectId", e.getProjectId());
        m.put("kind", e.getKind());
        m.put("title", e.getTitle());
        m.put("content", e.getContent());
        m.put("sceneId", e.getSceneId());
        m.put("evolutionId", e.getEvolutionId());
        m.put("source", e.getSource());
        m.put("createdAt", e.getCreatedAt());
        return m;
    }

    /**
     * 查询演化会话（归属校验）。
     */
    private ActorEvolution requireEvolution(Long evolutionId) {
        ActorEvolution evolution = evolutionRepository.findById(evolutionId)
                .orElseThrow(() -> new BizException(404, "演化会话不存在"));
        requireProject(evolution.getProjectId());
        return evolution;
    }

    /**
     * 查询演化会话（显式 userId 归属校验，异步/流式线程安全）。
     *
     * @param evolutionId 演化会话 ID
     *
     * @param userId 归属用户 ID（请求线程捕获传入）
     *
     * @return 演化会话实体
     */
    private ActorEvolution requireEvolution(Long evolutionId, Long userId) {
        ActorEvolution evolution = evolutionRepository.findById(evolutionId)
                .orElseThrow(() -> new BizException(404, "演化会话不存在"));
        requireProject(evolution.getProjectId(), userId);
        return evolution;
    }

    /**
     * 校验项目归属当前用户。
     */
    private void requireProject(Long projectId) {
        requireProject(projectId, currentUserProvider.currentUserId());
    }

    /**
     * 校验项目归属指定用户（异步/流式线程用显式 userId 版本，规避无 SecurityContext 回退演示用户）。
     *
     * @param projectId 项目 ID
     *
     * @param userId 归属用户 ID
     */
    private void requireProject(Long projectId, Long userId) {
        if (projectId == null || userId == null || !projectRepository.existsForUser(projectId, userId)) {
            throw new BizException(404, "项目不存在或无权访问");
        }
    }

    /**
     * 校验角色属于项目。
     */
    private void requireCharacterInProject(Long characterId, Long projectId) {
        CharacterProfileView c = characterQueryPort.profileInProject(characterId, projectId);
        if (c == null) {
            throw new BizException(404, "角色不存在或无权访问");
        }
    }

    /**
     * Long 取值辅助。
     */
    private Long asLong(Object v) {
        if (v == null) return null;
        try {
            return Long.parseLong(String.valueOf(v));
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Long 列表取值辅助。
     */
    private List<Long> asLongList(Object v) {
        if (v instanceof List<?> list) {
            List<Long> out = new ArrayList<>();
            for (Object o : list) {
                Long x = asLong(o);
                if (x != null) out.add(x);
            }
            return out;
        }
        return null;
    }

    /**
     * 字符串取值辅助。
     */
    private String str(Object v) {
        return v == null ? null : String.valueOf(v);
    }

    /**
     * List 转 Object 列表。
     */
    private List<Map<String, Object>> castList(Object v) {
        if (v instanceof List<?> list) {
            List<Map<String, Object>> out = new ArrayList<>();
            for (Object o : list) {
                if (o instanceof Map<?, ?> m) {
                    Map<String, Object> map = new LinkedHashMap<>();
                    m.forEach((k, val) -> map.put(String.valueOf(k), val));
                    out.add(map);
                }
            }
            return out;
        }
        return List.of();
    }

    /**
     * 编排结果 JSON → Map（端口以 JSON 文本返回 AI 直出的结构，见 {@link EvolutionPlayPort}）。
     *
     * <p>空串/非法 JSON 一律返回 {@code null}：调用方据此停止播放循环——把「模型没给出可用输出」
     * 当成空 Map 会让循环空转下去。</p>
     *
     * @param json 编排结果 JSON
     *
     * @return 取值用 Map；无有效输出返回 {@code null}
     */
    private Map<String, Object> parseOrchestrationJson(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(json, new tools.jackson.core.type.TypeReference<Map<String, Object>>() { });
        } catch (RuntimeException e) {
            log.warn("[演化] 编排结果 JSON 无法解析: {}", e.getMessage());
            return null;
        }
    }

    /** Adapts playback events to the {@link EvolutionStream} contract consumed by agent orchestration. */
    private static final class SseEvolutionStream implements EvolutionStream {

        private final EventSink sink;
        private final AtomicBoolean alive;

        SseEvolutionStream(EventSink sink, AtomicBoolean alive) {
            this.sink = sink;
            this.alive = alive;
        }

        @Override
        public void pushEvent(String name, String payloadJson) {
            if (!sink.send(name, payloadJson)) {
                throw new RuntimeException("SSE 连接已断开");
            }
        }

        @Override
        public void pushToken(String delta, long characterId) {
            pushEvent("token", delta, characterId);
        }

        @Override
        public void pushError(String message) {
            sink.send("error", Map.of("message", message));
        }

        @Override
        public boolean alive() {
            return alive.get();
        }

        private void pushEvent(String name, String delta, long characterId) {
            if (!sink.send(name, Map.of("delta", delta, "characterId", characterId))) {
                throw new RuntimeException("SSE 连接已断开");
            }
        }
    }
}
