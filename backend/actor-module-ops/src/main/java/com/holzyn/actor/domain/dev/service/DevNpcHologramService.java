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

package com.holzyn.actor.domain.dev.service;

import tools.jackson.databind.ObjectMapper;
import com.holzyn.actor.shared.util.NpcRefs;
import com.holzyn.actor.shared.dto.memory.MemoryEntryView;
import com.holzyn.actor.shared.dto.agent.StimulusLogView;
import com.holzyn.actor.domain.debug.service.DebugTraceService;
import com.holzyn.actor.shared.port.agent.AgentRuntimeAdminPort;
import com.holzyn.actor.shared.port.memory.MemoryInspectionPort;
import com.holzyn.actor.shared.port.memory.MemoryQueryPort;
import com.holzyn.actor.shared.port.agent.PerceptionSnapshotPort;
import com.holzyn.actor.shared.port.world.WorldRuntimePort;
import com.holzyn.actor.shared.dto.character.NpcDiagnosticView;
import com.holzyn.actor.shared.dto.character.NpcGoalDiagnosticView;
import com.holzyn.actor.shared.dto.character.NpcStateDiagnosticView;
import com.holzyn.actor.shared.port.character.NpcDiagnosticsPort;
import com.holzyn.actor.shared.util.NpcNeedText;
import com.holzyn.actor.shared.port.world.WorldRuntimePort;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 开发者模式「NPC 全息详情」聚合服务。
 *
 * <p><b>为什么需要一个聚合接口</b>：一个角色「现在是什么状态」在数据上散落在 6 个模块——
 * 档案（actor_profile）、生理与情绪（actor_npc_state）、感知（PerceptionService 实时拼装）、
 * 目标（actor_character_goal）、决策链路（actor_ai_call_log 按 trace 聚合）、
 * 记忆（actor_memory + 核心块）、对话（actor_dialogue_*）。前端逐个拉会得到「6 个各自加载、
 * 各自报错、互相不等时」的页面；这里一次拉齐，**单块失败只降级该块**（写进 errors），
 * 整页不白屏——这正是一个「排查用」页面该有的行为。</p>
 *
 * <p><b>只读约定</b>：本服务全程不写库，也不触发任何 AI 调用（AGENTS §8.1.1 之外的额外保证：
 * 观测页面绝不能改变被观测的世界）。</p>
 *
 * <p>角色引用统一走 {@link NpcRefs}：对外是 {@code npc:{id}}，入参兼容
 * {@code special:}/{@code crowd:}/纯数字历史写法。</p>
 *
 * <p>所属模块：domain/dev（开发者模式控制台）</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DevNpcHologramService {

    /** 记忆块最多展示条数 */
    private static final int MEMORY_LIMIT = 30;

    /** 决策链路最多展示条数 */
    private static final int TRACE_LIMIT = 10;

    /** 对话会话最多展示条数 */
    private static final int SESSION_LIMIT = 5;

    /** 刺激日志最多展示条数 */
    private static final int STIMULUS_LIMIT = 30;

    /** 诊断只读端口（档案/运行态/目标三张表改用契约，调试台不再直连 npc） */
    private final NpcDiagnosticsPort npcDiagnosticsPort;
    /** 感知快照与刺激流水（P140 + P141，同一只读面） */
    private final PerceptionSnapshotPort perceptionSnapshotPort;
    /** 记忆自省（P143） */
    private final MemoryInspectionPort memoryInspectionPort;
    /** 角色记忆读取（P116，回退读法用：按 ref 取，含 characterRef 过滤） */
    private final MemoryQueryPort memoryQueryPort;
    /** agent 运行态自省（P138，今日计划原文） */
    private final AgentRuntimeAdminPort agentRuntimeAdminPort;
    private final DebugTraceService traceService;
    /** 对谈读写面（P54 契约；调试全息图不再直连对谈服务与 VO） */
    private final com.holzyn.actor.shared.port.dialogue.DialoguePort dialoguePort;
    private final WorldRuntimePort worldRuntimePort;
    private final ObjectMapper objectMapper;

    /**
     * 角色列表（特殊型 + 普通型，带状态摘要）。
     *
     * @param projectId 项目（世界）ID
     *
     * @return 角色行列表
     */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> list(Long projectId) {
        requireMounted(projectId);
        List<NpcDiagnosticView> characters = npcDiagnosticsPort.charactersOfProject(projectId);
        Map<String, NpcStateDiagnosticView> stateByRef = new LinkedHashMap<>();
        try {
            for (NpcStateDiagnosticView st : npcDiagnosticsPort.statesOfProject(projectId)) {
                if (st.npcRef() != null) {
                    stateByRef.put(st.npcRef(), st);
                }
            }
        } catch (Exception e) {
            log.debug("[开发者模式] 角色列表状态读取失败（仅影响摘要）：{}", e.getMessage());
        }

        List<Map<String, Object>> rows = new ArrayList<>();
        for (NpcDiagnosticView c : characters) {
            String ref = NpcRefs.of(c.characterId());
            NpcStateDiagnosticView st = stateByRef.get(ref);
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", c.characterId());
            row.put("ref", ref);
            row.put("name", c.name());
            row.put("type", c.type());
            row.put("typeLabel", NpcRefs.isCommonType(c.type()) ? "普通型" : "特殊型");
            row.put("title", c.title());
            row.put("occupation", c.occupation());
            row.put("age", c.age());
            row.put("stage", c.stage());
            row.put("brainTier", c.brainTier());
            row.put("importance", c.importance());
            row.put("isProtagonist", c.isProtagonist());
            row.put("status", c.status());
            row.put("location", c.location());
            row.put("locationId", c.locationId());
            row.put("currentActivity", c.currentActivity());
            if (st != null) {
                row.put("activityState", st.activityState());
                row.put("lastAction", st.lastAction());
                row.put("urgencyLevel", st.urgencyLevel());
                row.put("urgencyText", st.urgencyText());
                row.put("mood", st.mood());
                row.put("dominantEmotion", st.dominantEmotion());
                row.put("emotionPleasure", st.emotionPleasure());
                row.put("emotionArousal", st.emotionArousal());
                row.put("emotionDominance", st.emotionDominance());
                row.put("hunger", st.hunger());
                row.put("energy", st.energy());
                row.put("hasState", true);
            } else {
                row.put("hasState", false);
            }
            rows.add(row);
        }
        return rows;
    }

    /**
     * NPC 全息聚合（六个信息块；单块失败只降级该块）。
     *
     * @param projectId 项目（世界）ID
     *
     * @param rawRef 角色引用（npc:{id} / 历史前缀 / 纯数字）
     *
     * @param gameSecond 当前游戏时刻（秒；空则内部取引擎时钟）
     *
     * @return 聚合 Map（profile / state / perception / goals / decisions / memories / dialogues / stimuli / meta）
     */
    @Transactional(readOnly = true)
    public Map<String, Object> hologram(Long projectId, String rawRef, Long gameSecond) {
        requireMounted(projectId);
        Long id = NpcRefs.parseLenient(rawRef);
        NpcDiagnosticView character = id == null ? null
                : npcDiagnosticsPort.characterInProject(id, projectId);
        if (character == null) {
            throw new com.holzyn.actor.shared.error.BizException(404, "角色不存在或不属于该世界：" + rawRef);
        }
        String ref = NpcRefs.of(character.characterId());
        long gs = gameSecond == null ? safeGameSecond(projectId) : gameSecond;

        Map<String, Object> out = new LinkedHashMap<>();
        List<Map<String, Object>> errors = new ArrayList<>();

        out.put("profile", block(errors, "profile", () -> profileOf(character, ref)));
        out.put("state", block(errors, "state", () -> stateOf(projectId, ref)));
        out.put("position", block(errors, "position", () -> positionOf(character, projectId, gs)));
        out.put("perception", block(errors, "perception", () -> perceptionOf(projectId, ref, gs)));
        out.put("goals", block(errors, "goals", () -> goalsOf(projectId, ref)));
        out.put("decisions", block(errors, "decisions", () -> decisionsOf(character)));
        out.put("memories", block(errors, "memories", () -> memoriesOf(projectId, ref)));
        out.put("dialogues", block(errors, "dialogues", () -> dialoguesOf(projectId, character, ref)));
        out.put("stimuli", block(errors, "stimuli", () -> stimuliOf(projectId, ref)));

        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("projectId", projectId);
        meta.put("ref", ref);
        meta.put("characterId", character.characterId());
        meta.put("gameSecond", gs);
        meta.put("gameTimeText", safeGameTimeText(projectId, gs));
        meta.put("generatedAt", java.time.LocalDateTime.now().toString());
        meta.put("errors", errors);
        out.put("meta", meta);
        return out;
    }

    // ==================== 各信息块 ====================

    /**
     * 档案块：基础信息 + 11 维人格 JSON（解析成对象，前端可直接折叠展示）。
     */
    private Map<String, Object> profileOf(NpcDiagnosticView c, String ref) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", c.characterId());
        m.put("ref", ref);
        m.put("name", c.name());
        m.put("type", c.type());
        m.put("typeLabel", NpcRefs.isCommonType(c.type()) ? "普通型" : "特殊型");
        m.put("title", c.title());
        m.put("detail", c.detail());
        m.put("avatarUrl", c.avatarUrl());
        m.put("gender", c.gender());
        m.put("race", c.race());
        m.put("subRace", c.subRace());
        m.put("affiliation", c.affiliation());
        m.put("occupation", c.occupation());
        m.put("age", c.age());
        m.put("birthGameSecond", c.birthGameSecond());
        m.put("stage", c.stage());
        m.put("brainTier", c.brainTier());
        m.put("isProtagonist", c.isProtagonist());
        m.put("importance", c.importance());
        m.put("status", c.status());
        m.put("currentActivity", c.currentActivity());
        m.put("location", c.location());
        m.put("locationId", c.locationId());
        m.put("personaVersion", c.personaVersion());
        m.put("createdAt", c.createdAt() == null ? null : c.createdAt().toString());
        m.put("updatedAt", c.updatedAt() == null ? null : c.updatedAt().toString());
        m.put("persona", parseJson(c.personaJson()));
        return m;
    }

    /**
     * 生理与情绪块（需求 / PAD / 主导情绪 / 紧急度 / 生理基线）。
     */
    private Map<String, Object> stateOf(Long projectId, String ref) {
        NpcStateDiagnosticView st = npcDiagnosticsPort.stateOf(projectId, ref);
        if (st == null) {
            return Map.of("exists", false);
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("exists", true);
        m.put("npcType", st.npcType());
        m.put("activityState", st.activityState());
        m.put("lastAction", st.lastAction());
        m.put("needs", needsOf(st));
        m.put("mood", st.mood());
        m.put("health", st.health());
        // 注意：Map.of 不接受 null 值——PAD 三门可能是历史库的空值，必须用 LinkedHashMap 装配
        Map<String, Object> pad = new LinkedHashMap<>();
        pad.put("pleasure", st.emotionPleasure());
        pad.put("arousal", st.emotionArousal());
        pad.put("dominance", st.emotionDominance());
        m.put("pad", pad);
        m.put("dominantEmotion", st.dominantEmotion());
        m.put("emotionIntensity", st.emotionIntensity());
        Map<String, Object> expressed = new LinkedHashMap<>();
        expressed.put("pleasure", st.expressedPleasure());
        expressed.put("arousal", st.expressedArousal());
        expressed.put("dominance", st.expressedDominance());
        m.put("expressedPad", expressed);
        m.put("urgencyLevel", st.urgencyLevel());
        m.put("urgencyText", st.urgencyText());
        m.put("envModifier", st.envModifier());
        m.put("gameSecond", st.gameSecond());
        m.put("lastEatGameSecond", st.lastEatGameSecond());
        m.put("lastSleepGameSecond", st.lastSleepGameSecond());
        m.put("updatedAt", st.updatedAt() == null ? null : st.updatedAt().toString());
        m.put("physio", parseJson(st.physioJson()));
        m.put("physioCoef", parseJson(st.physioCoefJson()));
        m.put("dailyPlan", parseJson(st.dailyPlanJson()));
        m.put("maskSnapshot", parseJson(st.maskSnapshotJson()));
        return m;
    }

    /**
     * 需求块（SCUM 式 8 项需求 + 中文档位）。
     */
    private Map<String, Object> needsOf(NpcStateDiagnosticView st) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("hunger", need("饥饿", st.hunger()));
        m.put("thirst", need("口渴", st.thirst()));
        m.put("energy", need("精力", st.energy()));
        m.put("bladder", need("膀胱", st.bladder()));
        m.put("hygiene", need("清洁", st.hygiene()));
        m.put("social", need("社交", st.social()));
        m.put("fun", need("趣味", st.fun()));
        m.put("comfort", need("舒适", st.comfort()));
        return m;
    }

    /**
     * 单个需求值 + 档位文案（档位口径来自 {@link NpcNeedText}，与 npc 侧提示词同一份表）。
     *
     * @param name 需求中文名（与 {@link NpcNeedText#descriptor(String, int)} 口径一致）
     *
     * @param value 需求值（0~100，可空）
     *
     * @return {value, label}
     */
    private Map<String, Object> need(String name, Integer value) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("value", value);
        m.put("label", value == null ? "" : NpcNeedText.descriptor(name, value));
        return m;
    }

    /**
     * 位置块（档案上的位置快照 + 感知到的地点名 + 当前活动）。
     */
    private Map<String, Object> positionOf(NpcDiagnosticView c, Long projectId, long gameSecond) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("location", c.location());
        m.put("locationId", c.locationId());
        m.put("currentActivity", c.currentActivity());
        m.put("gameSecond", gameSecond);
        m.put("gameTimeText", safeGameTimeText(projectId, gameSecond));
        try {
            Map<String, Object> perception = readMapOrNull(
                    perceptionSnapshotPort.perceptionJson(projectId, NpcRefs.of(c.characterId()), gameSecond));
            if (perception != null) {
                m.put("perceivedLocationName", perception.get("locationName"));
                m.put("ownState", perception.get("ownState"));
            }
        } catch (Exception e) {
            m.put("perceivedLocationName", null);
        }
        return m;
    }

    /**
     * 感知块（当前感知到的世界：时间/地点/自身状态/可见事件/关系/目标/计划/知识）。
     *
 * <p>：感知视图由 P140 交出 JSON（形状归 agent 的感知域所有），这里只挑页面要的
     * 九个键透出——JSON 里多出来的字段不会自动流到前端，字段名契约仍由本方法钉住。</p>
     */
    private Object perceptionOf(Long projectId, String ref, long gameSecond) {
        Map<String, Object> vo = readMapOrNull(
                perceptionSnapshotPort.perceptionJson(projectId, ref, gameSecond));
        if (vo == null) {
            return Map.of("available", false, "reason", "感知服务未返回内容（世界可能未挂载）");
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("available", true);
        m.put("gameHour", vo.get("gameHour"));
        m.put("gameTimeText", vo.get("gameTimeText"));
        m.put("locationName", vo.get("locationName"));
        m.put("ownState", vo.get("ownState"));
        m.put("visibleEvents", vo.get("visibleEvents"));
        m.put("relationSummary", vo.get("relationSummary"));
        m.put("goalsSummary", vo.get("goalsSummary"));
        m.put("planSummary", vo.get("planSummary"));
        m.put("knowledgeHints", vo.get("knowledgeHints"));
        return m;
    }

    /**
     * 目标块（active/finished 全部目标 + 当前计划文本）。
     */
    private Object goalsOf(Long projectId, String ref) {
        List<NpcGoalDiagnosticView> goals = npcDiagnosticsPort.goalsOf(projectId, ref);
        List<Map<String, Object>> items = new ArrayList<>();
        for (NpcGoalDiagnosticView g : goals) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", g.goalId());
            m.put("title", g.title());
            m.put("description", g.description());
            m.put("status", g.status());
            m.put("priority", g.priority());
            m.put("finishedAt", g.finishedAt() == null ? null : g.finishedAt().toString());
            m.put("createdAt", g.createdAt() == null ? null : g.createdAt().toString());
            items.add(m);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("items", items);
        out.put("count", items.size());
        try {
            out.put("planToday", agentRuntimeAdminPort.planTodayText(projectId, ref));
        } catch (Exception e) {
            out.put("planToday", "");
        }
        return out;
    }

    /**
     * 决策块（最近决策链路：一次决策 = 感知→思考→行动→学习 的 trace）。
     */
    private Object decisionsOf(NpcDiagnosticView c) {
        return traceService.characterTraces(c.characterId(), TRACE_LIMIT);
    }

    /**
     * 记忆块（核心块 + L2 长期记忆 + 工作记忆）。
     *
 * <p>：三块都走 P143（{@link MemoryInspectionPort}）——它给的就是「调试台要的那份报表」
     * （核心块 JSON / 长期记忆分页 JSON / 工作记忆 JSON），字段与记忆管理页表格同源。
     * 越权校验不再存在（端口没有用户上下文），因此「回退直读」只剩最后一道保险。</p>
     */
    private Object memoriesOf(Long projectId, String ref) {
        Map<String, Object> out = new LinkedHashMap<>();
        Object core;
        try {
            core = parseJson(memoryInspectionPort.coreDetailJson(projectId, ref));
        } catch (Exception e) {
            core = null;
        }
        out.put("core", core);
        try {
            Map<String, Object> page = readMapOrNull(
                    memoryInspectionPort.longTermPageJson(projectId, ref, 1, MEMORY_LIMIT));
            out.put("longTerm", page == null ? List.of() : page.get("list"));
            out.put("longTermTotal", page == null ? 0 : page.get("total"));
        } catch (Exception e) {
            out.put("longTerm", fallbackMemories(projectId, ref));
            out.put("longTermTotal", -1);
        }
        try {
            Object working = parseJson(memoryInspectionPort.workingJson(projectId, ref, MEMORY_LIMIT));
            out.put("working", working == null ? List.of() : working);
        } catch (Exception e) {
            out.put("working", List.of());
        }
        return out;
    }

    /**
     * 记忆回退读法（按角色引用取最新 N 条；P116 的读取面不含用户上下文）。
     *
     * <p><b>为什么不带 version/stale</b>：{@code MemoryEntryView} 只投影运行时读取需要的列
     * （重要度/回想次数），版本链与过时标记属于管理页口径。这里保留同名键并置 {@code null}
     * 以免前端读取时报 undefined——这条路径只在端口整体异常时才会走到。</p>
     */
    private List<Map<String, Object>> fallbackMemories(Long projectId, String ref) {
        List<MemoryEntryView> all;
        try {
            all = memoryQueryPort.memoriesOfCharacter(projectId, ref);
        } catch (Exception e) {
            return List.of();
        }
        List<Map<String, Object>> rows = new ArrayList<>();
        for (MemoryEntryView m : all) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", m.memoryId());
            row.put("type", m.type());
            row.put("content", m.content());
            row.put("importance", m.importance());
            row.put("version", null);
            row.put("stale", false);
            row.put("createdAt", null);
            rows.add(row);
            if (rows.size() >= MEMORY_LIMIT) {
                break;
            }
        }
        return rows;
    }

    /**
     * 对话块（该角色参与的最近会话 + 最新会话的最近消息）。
     */
    private Object dialoguesOf(Long projectId, NpcDiagnosticView c, String ref) {
        Map<String, Object> out = new LinkedHashMap<>();
        List<com.holzyn.actor.shared.dto.dialogue.DialogueSessionView> sessions = new ArrayList<>();
        for (com.holzyn.actor.shared.dto.dialogue.DialogueSessionView s : dialoguePort.sessionsOfProject(projectId)) {
            String sr = s.characterRef();
            if (sr == null) {
                continue;
            }
            Long sid = NpcRefs.parseLenient(sr);
            if (sid != null && sid.equals(c.characterId())) {
                sessions.add(s);
            }
        }
        sessions.sort(Comparator.comparing(com.holzyn.actor.shared.dto.dialogue.DialogueSessionView::updatedAt,
                Comparator.nullsLast(Comparator.reverseOrder())));
        List<com.holzyn.actor.shared.dto.dialogue.DialogueSessionView> top =
                sessions.size() > SESSION_LIMIT ? sessions.subList(0, SESSION_LIMIT) : sessions;
        out.put("sessions", top);
        out.put("sessionCount", sessions.size());
        if (!top.isEmpty()) {
            try {
                List<com.holzyn.actor.shared.dto.dialogue.DialogueTurnView> msgs =
                        dialoguePort.turnsOf(projectId, top.get(0).id(), "dialogue");
                int from = Math.max(0, msgs.size() - 20);
                out.put("recentMessages", msgs.subList(from, msgs.size()));
            } catch (Exception e) {
                out.put("recentMessages", List.of());
            }
        } else {
            out.put("recentMessages", List.of());
        }
        return out;
    }

    /**
     * 刺激块（该角色最近收到的刺激与护栏判定结果——「为什么这次没触发 AI」的证据）。
     */
    private Object stimuliOf(Long projectId, String ref) {
        List<StimulusLogView> all = perceptionSnapshotPort.recentStimuli(projectId, 200);
        List<Map<String, Object>> rows = new ArrayList<>();
        for (StimulusLogView e : all) {
            if (!ref.equals(e.npcRef())) {
                continue;
            }
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("gameSecond", e.gameSecond());
            m.put("realTime", e.realTime() == null ? null : e.realTime().toString());
            m.put("type", e.type());
            m.put("stimulusText", e.stimulusText());
            m.put("result", e.result());
            m.put("detail", e.detail());
            rows.add(m);
            if (rows.size() >= STIMULUS_LIMIT) {
                break;
            }
        }
        return rows;
    }

    // ==================== 工具 ====================

    /**
     * 校验世界已挂载（未挂载时角色表根本不在当前连接上）。
     *
     * <p>为什么必须显式判定：路由数据源在「未挂载」时指向目录库，而 {@code actor_profile}
     * 只存在于世界库——不判定就会把「世界没打开」变成一句「Table not found」的 500，
     * 让开发者以为服务坏了。给出 409 + 人话提示，页面直接告诉用户下一步做什么。</p>
     *
     * @param projectId 世界 ID
     */
    private void requireMounted(Long projectId) {
        if (projectId == null) {
            throw new com.holzyn.actor.shared.error.BizException(400, "缺少世界 ID（projectId）");
        }
        try {
            worldRuntimePort.clockView(projectId);
        } catch (Exception e) {
            throw new com.holzyn.actor.shared.error.BizException(409,
                    "世界 " + projectId + " 未挂载：请先在世界画廊里打开该世界，再回到开发者控制台");
        }
    }

    /**
     * 单块执行器：异常只记录不抛出（观测页面不能因为某一块坏了就整页白屏）。
     *
     * @param errors 错误收集器
     *
     * @param name 块名
     *
     * @param supplier 块内容
     *
     * @return 块内容（失败为 null）
     */
    private static Object block(List<Map<String, Object>> errors, String name, java.util.function.Supplier<Object> supplier) {
        try {
            return supplier.get();
        } catch (Exception e) {
            Map<String, Object> err = new LinkedHashMap<>();
            err.put("block", name);
            err.put("message", String.valueOf(e.getMessage()));
            errors.add(err);
            log.debug("[开发者模式] NPC 全息块 {} 读取失败：{}", name, e.getMessage());
            return null;
        }
    }

    /**
     * 当前游戏时刻（秒）；时钟不可用返回 0（页面显示「未知时间」而不报错）。
     */
    private long safeGameSecond(Long projectId) {
        try {
            var clock = worldRuntimePort.findClockView(projectId);
            Long gs = clock == null ? null : clock.engineGameSecond();
            return gs == null ? 0L : gs;
        } catch (Exception e) {
            return 0L;
        }
    }

    /**
     * 世界时间文本（失败返回空串）。
     */
    private String safeGameTimeText(Long projectId, long gameSecond) {
        try {
            return worldRuntimePort.gameTimeTextOf(projectId, gameSecond);
        } catch (Exception e) {
            return "";
        }
    }

    /**
     * JSON 文本 → 对象（解析失败返回原文，避免「档案 JSON 坏了就什么都不显示」）。
     */
    private Object parseJson(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(json, Object.class);
        } catch (Exception e) {
            return json;
        }
    }

    /**
     * JSON 对象文本 → Map（{@code null}/空白/非对象时返回 {@code null}）。
     *
     * <p>与 {@link #parseJson} 的分工：那个是「尽量展示」，这个是「必须有键才能取」——
     * 感知块要按键挑字段，拿不到 Map 就只能报「不可用」。</p>
     *
     * @param json JSON 对象文本（可空）
     *
     * @return Map；不可用时 {@code null}
     */
    @SuppressWarnings("unchecked")
    private Map<String, Object> readMapOrNull(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(json, Map.class);
        } catch (Exception e) {
            return null;
        }
    }
}
