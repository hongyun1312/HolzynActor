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

package com.holzyn.actor.domain.agent.conversation.api;

import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.domain.agent.roleplay.service.RoleplayService;
import com.holzyn.actor.domain.agent.conversation.autoplay.service.AutoPlayService;
import com.holzyn.actor.domain.agent.conversation.event.service.WorldEventService;
import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.shared.error.R;
import com.holzyn.actor.shared.port.dialogue.ConversationPort;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.Map;

/**
 * 对话引擎控制器（A-）。
 * <p>职责：消息发送、SSE 流式通道（单聊/群聊）、世界事件注入与「无玩家轮次」自主推进——
 * 也就是「会触发 AI 生成」的那一半端点。</p>
 *
 * <p><b> 拆分</b>：会话 CRUD（建/改场景/详情/列表/消息/删除）搬进对话构件的
 * {@code ConversationCrudController}——那六个动词只碰对话域自己的表；本类只留需要调用
 * agent 扮演编排的动词，因此不再依赖对话域的服务与 VO。路由逐条不变，前端零改动。</p>
 */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class ConversationController {

    /** 角色扮演组件（接线：对话/群聊编排唯一入口，旧 ChatService 已删） */
    private final RoleplayService roleplayService;
    /** 世界事件服务（注入 / 无玩家推进； 起归 agent，编排语义而非对话表语义） */
    private final WorldEventService worldEventService;
    /** 自动演出编排（单聊：给一个情景，角色自己往下演，直到玩家停止） */
    private final AutoPlayService autoPlayService;
    private final IdentityPort currentUserProvider;

    /** 会话实时订阅 Hub（NPC 内群围观：订阅型长连接，被动推送已落库消息） */
    private final com.holzyn.actor.domain.agent.event.ConversationLiveSseHub conversationLiveSseHub;

    /** 旧对话读写面（P125 契约；只用于 live-stream 的归属校验） */
    private final ConversationPort conversationPort;

    /**
     * AI 生成对话专属标题（创建弹窗「AI 重写」按钮）。
     * <p>依据角色/所在地/世界时间生成简短标题；未配置可用 AI API 时返回 400，前端回退规则标题。</p>
     *
     * @param projectId 项目 ID
     *
     * @param dto 入参（characterId/location/gameTimeText 均可空）
     */
    @PostMapping("/worlds/{projectId}/conversations/generate-title")
    public R<Map<String, Object>> generateTitle(@PathVariable("projectId") Long projectId,
                                                @RequestBody(required = false) ConversationTitleDTO dto) {
        ConversationTitleDTO req = dto == null ? new ConversationTitleDTO(null, null, null) : dto;
        return R.ok(Map.of("title", roleplayService.generateTitle(projectId, req.characterId(),
                req.location(), req.gameTimeText())));
    }

    /**
     * 发送消息：单聊写 user + assistant 占位；群聊仅写 user 消息（发言人由编排动态确定）。
     *
     * @param id 会话主键
     *
     * @param dto 消息入参（content 必填，forceCharacterId 可选指定发言人）
     *
     * @return userMessageId / assistantMessageId（单聊）/ mode / group
     */
    @PostMapping("/conversations/{id}/messages")
    public R<Map<String, Object>> sendMessage(@PathVariable("id") Long id, @Valid @RequestBody SendMessageDTO dto) {
        return R.ok(roleplayService.sendMessage(id, dto.content(), dto.forceCharacterId()));
    }

    /**
     * SSE 流式对话通道（EventSource 消费，不包 R）。
     * <p>事件：message-start（群聊新角色）/ token（增量，带 characterId）/ done / error；
     * 群聊模式下由编排服务逐角色生成；forceCharacterId 指定群聊首轮发言人。</p>
     *
     * @param id 会话主键
     *
     * @param forceCharacterId 群聊指定发言人（可选）
     *
     * @return SseEmitter 流
     */
    @GetMapping(value = "/conversations/{id}/stream", produces = "text/event-stream")
    public SseEmitter stream(@PathVariable("id") Long id,
                             @RequestParam(name = "forceCharacterId", required = false) Long forceCharacterId) {
        return roleplayService.stream(id, forceCharacterId);
    }

    // Stops the generation running in this conversation. The turn keeps the text it already produced and is
    // stored as interrupted, so the bubble reads "stopped" instead of "failed". Idempotent: with nothing
    // running it sweeps placeholder rows left behind by a restart.
    @PostMapping("/conversations/{id}/stop")
    public R<Map<String, Object>> stop(@PathVariable("id") Long id) {
        Long userId = currentUserProvider.currentUserId();
        Map<String, Object> out = new java.util.LinkedHashMap<>(roleplayService.stopGeneration(id, userId));
        // A running performance owns the conversation, so one stop button ends both the beat and the loop;
        // an explicit stop deserves the closing note that a silent stop deliberately skips.
        Map<String, Object> auto = autoPlayService.stop(id, userId, false);
        if (Boolean.TRUE.equals(auto.get("stopping"))) {
            out.put("autoPlay", "stopped");
        }
        return R.ok(out);
    }

    /**
     * 会话实时消息订阅（NPC 内群围观：被动订阅，不触发任何生成）：
     * 无玩家群聊轮/世界推进写消息后经 {@code ConversationLiveSseHub} 实时推送
     * 订阅型长连接：心跳 15s，断线由前端自动重连。
     *
     * @param id 会话主键
     *
     * @return SseEmitter（订阅即返回）
     */
    @GetMapping(value = "/conversations/{id}/live-stream", produces = "text/event-stream")
    public SseEmitter liveStream(@PathVariable("id") Long id) {
        // 归属校验（无权访问直接 404），再订阅——端口口径与 ConversationService#requireOwned 一致
        Long userId = currentUserProvider.currentUserId();
        if (userId == null || conversationPort.conversationOfOwned(id, userId) == null) {
            throw new BizException(404, "会话不存在或无权访问");
        }
        return conversationLiveSseHub.subscribe(id);
    }

    /**
     * 注入世界事件：手填文本或 AI 按 world_event 模板生成，插入 type=event 消息并触发在场角色回应。
     *
     * @param id 会话主键
     *
     * @param body 入参：{text? 手填事件文本, generate? 是否 AI 生成}
     *
     * @return eventMessageId / mode / reaction（前端应打开 SSE 触发角色回应）
     */
    @PostMapping("/conversations/{id}/world-event")
    public R<Map<String, Object>> worldEvent(@PathVariable("id") Long id,
                                             @RequestBody(required = false) Map<String, Object> body) {
        return R.ok(worldEventService.inject(id, currentUserProvider.currentUserId(), body));
    }

    /**
     * 「无玩家轮次」自主推进：
     * 无需玩家消息，打开 SSE 后调度器自主推进一轮群聊。
     *
     * @param id 会话主键
     */
    @PostMapping("/conversations/{id}/advance")
    public R<Map<String, Object>> advance(@PathVariable("id") Long id) {
        return R.ok(worldEventService.advance(id, currentUserProvider.currentUserId()));
    }

    // Starts auto play on a single chat: the scenario is stored, then the character keeps the scene moving
    // until stopped or capped. The loop runs on the server because a performance spans minutes and a
    // page-driven loop dies when the tab closes or the player switches conversations; the page is only a
    // viewer that can reconnect. Returns the status snapshot (running/turns/maxTurns/intervalMs/scenarioMessageId).
    @PostMapping("/conversations/{id}/auto-play")
    public R<Map<String, Object>> startAutoPlay(@PathVariable("id") Long id,
                                                @Valid @RequestBody(required = false) AutoPlayDTO dto) {
        String scenario = dto == null ? null : dto.scenario();
        return R.ok(autoPlayService.start(id, currentUserProvider.currentUserId(), scenario));
    }

    // Stops auto play: the running beat is aborted at the next token and only stored content remains.
    // silent=true means the player is about to speak, so the loop ends without a closing note.
    @PostMapping("/conversations/{id}/auto-play/stop")
    public R<Map<String, Object>> stopAutoPlay(@PathVariable("id") Long id,
                                               @RequestBody(required = false) AutoPlayStopDTO dto) {
        boolean silent = dto != null && Boolean.TRUE.equals(dto.silent());
        return R.ok(autoPlayService.stop(id, currentUserProvider.currentUserId(), silent));
    }

    // Auto play status, so a reloaded page or a re-entered conversation can restore the running badge and
    // its subscription. Returns running/turns/maxTurns/elapsedMs.
    @GetMapping("/conversations/{id}/auto-play")
    public R<Map<String, Object>> autoPlayStatus(@PathVariable("id") Long id) {
        return R.ok(autoPlayService.status(id, currentUserProvider.currentUserId()));
    }

    // ==================== REST 入参（agent 侧专用，故与控制器同住一个包） ====================

    // Auto play request body. A null or blank scenario continues from the existing scene.
    public record AutoPlayDTO(
            @jakarta.validation.constraints.Size(max = 2000, message = "情景最长 2000 字符") String scenario
    ) {
    }

    // Auto play stop body. silent=true means the player's own message ended the performance, so no closing
    // note is written; null or false is an ordinary stop.
    public record AutoPlayStopDTO(Boolean silent) {
    }

    /**
     * 发送消息请求体。
     *
     * <p><b>为什么是嵌套 record 而不是 {@code domain.conversation.dto} 里的独立文件</b>：那个包归
     * 对话构件（会话 CRUD 的入参都在那儿）。这个请求体只服务于「发消息 → 触发扮演编排」这一条
 * agent 链路，放进对话构件会让 agent 的控制器反过来 import 对话域的包——正是 要清掉的入边。
     * JSON 形状与校验注解逐字未变，前端零改动。</p>
     *
     * @param content 消息正文（必填）
     *
     * @param forceCharacterId 指定发言人角色 ID（可选，仅群聊生效；为空则按 AI 发言欲望调度）
     */
    public record SendMessageDTO(
            @jakarta.validation.constraints.NotBlank(message = "消息内容不能为空") String content,
            Long forceCharacterId
    ) {
    }

    /**
     * 对话标题生成请求体（AI 重写专属标题；所有字段可空，缺省补默认文案）。
     *
     * @param characterId 参与角色 ID（可空）
     *
     * @param location 对话所在地（可空，空=远程通讯）
     *
     * @param gameTimeText 世界时间快照（可空）
     */
    public record ConversationTitleDTO(
            Long characterId,
            @jakarta.validation.constraints.Size(max = 200, message = "对话所在地最长 200 字符") String location,
            @jakarta.validation.constraints.Size(max = 120, message = "世界时间快照最长 120 字符") String gameTimeText
    ) {
    }
}
