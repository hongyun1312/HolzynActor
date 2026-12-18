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

package com.holzyn.actor.domain.sandbox.service;

import com.holzyn.actor.shared.dto.agent.ActionPlanBrief;
import com.holzyn.actor.shared.dto.character.CharacterProfileView;
import com.holzyn.actor.shared.dto.world.ClockView;
import com.holzyn.actor.shared.dto.dialogue.DialogueSessionBrief;
import com.holzyn.actor.shared.dto.world.WeatherView;
import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.shared.port.agent.AgentActionTriggerPort;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import com.holzyn.actor.shared.port.dialogue.DialoguePort;
import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.shared.port.project.ProjectPort;
import com.holzyn.actor.shared.port.dialogue.RoleplayChatPort;
import com.holzyn.actor.shared.port.world.WorldAdvancePort;
import com.holzyn.actor.shared.port.world.WorldEnvironmentPort;
import com.holzyn.actor.shared.port.world.WorldEventPublishPort;
import com.holzyn.actor.shared.port.world.WorldRuntimePort;
import com.holzyn.actor.shared.util.NpcRefs;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 沙盘干预编排服务。
 *
 * <p><b>为什么从 {@code SandboxController} 抽出来</b>：四个干预动作的真实编排（会话定位、
 * 特殊角色判定、行动触发、事件写入、时钟推进、天气切换）原本写在控制器里，导致第一个复用它
 * 的地方（{@code UnityBridgeController}）只能<b>控制器调控制器</b>。控制器是 HTTP 适配层，
 * 它的方法带 {@code R<>} 包装、参数是 {@code Map}——任何复用都会把 HTTP 形状拖进调用方。
 * 抽到服务后，控制器与本服务各占一层：控制器只做协议转换，服务只做编排。</p>
 *
 * <p><b>行为等价性</b>：方法体逐字搬迁，错误码与文案保持不变（前端与 Unity 客户端按文案做过断言）。
 * 唯一的结构变化是把 {@code requireProject} 换成服务内的同名校验——它原本就只做「存在且未软删」。</p>
 *
 * <p><b>为什么不把 {@code body} 换成 command record</b>：这些动作的参数来自 HTTP JSON，
 * 且各入口客户端（Web 沙盘 / Unity / 未来的桌面端）字段名必须一致。在这里定义 4 个 command
 * 只会把「HTTP body 的形状」从控制器搬到服务，没有减少任何一处耦合；真正的契约在
 * {@link com.holzyn.actor.shared.port.map.SandboxInterventionPort}（对外是 kind + JSON）。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SandboxInterventionService {

    private final ProjectPort projectPort;
    private final CharacterQueryPort characterQueryPort;
    private final DialoguePort dialoguePort;
    private final RoleplayChatPort roleplayChatPort;
    private final AgentActionTriggerPort agentActionTriggerPort;
    private final WorldRuntimePort worldRuntimePort;
    private final WorldAdvancePort worldAdvancePort;
    private final WorldEnvironmentPort worldEnvironmentPort;
    private final WorldEventPublishPort worldEventPublishPort;
    private final IdentityPort identityPort;

    /** JSON 解析（把端口返回的界面视图 JSON 还原成控制器要的 Map）。 */
    private static final ObjectMapper MAPPER = new ObjectMapper();

    /**
     * 干预-插话：向指定 NPC 说一句话（自动查找已有单聊，无则创建），消息落库后由 SSE 流式生成回复。
     *
     * @param projectId 项目 ID
     *
     * @param body 入参 {@code {npcRef, content}}
     *
     * @return 结果（会话 ID/模式/消息 + 发送结果）
     */
    public Map<String, Object> talk(Long projectId, Map<String, Object> body) {
        requireProject(projectId);
        String npcRef = str(body, "npcRef");
        String content = str(body, "content");
        if (npcRef == null || npcRef.isBlank()) {
            throw new BizException(400, "npcRef 不能为空（npc:{id}）");
        }
        if (content == null || content.isBlank()) {
            throw new BizException(400, "插话内容不能为空");
        }
        requireNpc(projectId, npcRef);
        DialogueSessionBrief conv = dialoguePort.ensureSingleConversation(projectId, npcRef,
                characterQueryPort.typeOf(projectId, npcRef));
        String sentJson = roleplayChatPort.sendMessage(conv.sessionId(), content.trim(), NpcRefs.idOf(npcRef));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("conversationId", conv.sessionId());
        out.put("mode", conv.mode());
        out.put("message", "插话已写入，回复经沙盘流式推送（npc:talk）");
        out.putAll(parseObject(sentJson));
        return out;
    }

    /**
     * 干预-触发行动：手动触发特殊角色一轮思考决策 + 行动。
     *
     * @param projectId 项目 ID
     *
     * @param body 入参 {@code {npcRef, reason?}}
     *
     * @return 结果（计划 ID / 角色 / 状态 / 触发类型 / 原因）
     */
    public Map<String, Object> action(Long projectId, Map<String, Object> body) {
        requireProject(projectId);
        String npcRef = str(body, "npcRef");
        if (npcRef == null || !characterQueryPort.isSpecialNpc(projectId, npcRef)) {
            throw new BizException(400, "仅特殊角色支持手动触发行动（npcRef 形如 npc:{id}）");
        }
        Long characterId = NpcRefs.idOf(npcRef);
        CharacterProfileView ch = characterQueryPort.profileInProject(characterId, projectId);
        if (ch == null) {
            throw new BizException(404, "角色不存在或不属于该项目");
        }
        String reason = str(body, "reason");
        ActionPlanBrief plan = agentActionTriggerPort.triggerAction(characterId,
                identityPort.currentUserId(), reason);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("planId", plan.planId());
        out.put("characterId", plan.characterId());
        out.put("characterName", ch.name());
        out.put("status", plan.status());
        out.put("triggerType", plan.triggerType());
        out.put("reason", reason);
        out.put("message", "行动已触发（思考决策 + 计划持久化，执行结果进入世界事件流）");
        return out;
    }

    /**
     * 干预-手动事件：向世界注入一条事件（持久化 + 事件总线广播）。
     *
     * @param projectId 项目 ID
     *
     * @param body 入参 {@code {title?, content, kind?}}
     *
     * @return 新增事件视图（同时间线接口）
     */
    public Map<String, Object> event(Long projectId, Map<String, Object> body) {
        requireProject(projectId);
        String content = str(body, "content");
        if (content == null || content.isBlank()) {
            throw new BizException(400, "事件内容不能为空");
        }
        String json = worldEventPublishPort.appendManualEventJson(identityPort.currentUserId(), projectId,
                str(body, "kind"), str(body, "title"), content.trim(), asLong(body.get("characterId")));
        return parseObject(json);
    }

    /**
     * 干预-时间控制：更新世界时钟（速率/暂停/常驻运行）或手动补推一轮。
     *
     * @param projectId 项目 ID
     *
     * @param body 入参 {@code {rate?, paused?, worldRunning?, advance?}}
     *
     * @return {@code advance=false} → {@code {clock: 时钟 VO}}；{@code advance=true} → 推进结果
     */
    public Map<String, Object> clock(Long projectId, Map<String, Object> body) {
        requireProject(projectId);
        Long userId = identityPort.currentUserId();
        boolean advance = body != null && Boolean.TRUE.equals(asBool(body.get("advance")));
        if (advance) {
            // 先确保时钟行存在（与既有 getClock 同口径：懒创建 + 归属校验），再强制推进一轮
            worldRuntimePort.clockView(projectId);
            return parseObject(worldAdvancePort.advanceProjectForce(projectId, true));
        }
        ClockView clock = worldRuntimePort.applyClock(projectId, userId,
                body == null ? null : asInt(body.get("rate")),
                body == null ? null : asBool(body.get("paused")),
                body == null ? null : asInt(body.get("worldRunning")));
        return Map.of("clock", clock);
    }

    /**
     * 干预-天气切换：把当前世界帧天气确定性切换为指定条件。
     *
     * @param projectId 项目 ID
     *
     * @param body 入参 {@code {condition}}
     *
     * @return 天气视图
     */
    public WeatherView weather(Long projectId, Map<String, Object> body) {
        requireProject(projectId);
        String condition = body == null ? null : str(body, "condition");
        return worldEnvironmentPort.switchWeather(projectId, condition);
    }

    // ==================== 内部工具（与控制器同源搬迁） ====================

    /** 项目校验（不存在/已删除 → 404）。 */
    private void requireProject(Long projectId) {
        if (projectId == null || !projectPort.exists(projectId)) {
            throw new BizException(404, "项目不存在或已删除");
        }
    }

    /** NPC 引用校验：npc:{id} → 档案行存在且属于项目。 */
    private void requireNpc(Long projectId, String npcRef) {
        Long id = NpcRefs.idOf(npcRef);
        if (id == null || characterQueryPort.characterInProject(id, projectId) == null) {
            throw new BizException(404, "NPC 不存在或不属于该项目");
        }
    }

    /**
     * 端口返回的界面视图 JSON → Map（控制器签名保持 {@code Map<String,Object>}，
     * JSON 只是契约层的承载形式，形状由 world 侧决定）。
     *
     * @param json 视图 JSON（可空=空 Map）
     *
     * @return 视图 Map
     */
    @SuppressWarnings("unchecked")
    private Map<String, Object> parseObject(String json) {
        if (json == null || json.isBlank()) {
            return Map.of();
        }
        return MAPPER.readValue(json, Map.class);
    }

    /** Map 取字符串（null 安全）。 */
    private String str(Map<String, Object> body, String key) {
        if (body == null || body.get(key) == null) {
            return null;
        }
        String s = String.valueOf(body.get(key)).trim();
        return s.isEmpty() ? null : s;
    }

    /** Map 取布尔（null 安全）。 */
    private Boolean asBool(Object v) {
        if (v == null) {
            return null;
        }
        return "true".equalsIgnoreCase(String.valueOf(v)) || Boolean.TRUE.equals(v);
    }

    /** Map 取整数（null 安全）。 */
    private Integer asInt(Object v) {
        if (v == null) {
            return null;
        }
        if (v instanceof Number n) {
            return n.intValue();
        }
        try {
            return Integer.parseInt(String.valueOf(v).trim());
        } catch (Exception e) {
            return null;
        }
    }

    /** Map 取长整数（null 安全）。 */
    private Long asLong(Object v) {
        if (v == null) {
            return null;
        }
        if (v instanceof Number n) {
            return n.longValue();
        }
        try {
            return Long.parseLong(String.valueOf(v).trim());
        } catch (Exception e) {
            return null;
        }
    }
}
