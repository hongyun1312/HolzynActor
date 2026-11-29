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

package com.holzyn.actor.domain.conversation.rest;

import com.holzyn.actor.domain.conversation.dto.ConversationDTO;
import com.holzyn.actor.domain.conversation.dto.ConversationSceneDTO;
import com.holzyn.actor.domain.conversation.service.ConversationService;
import com.holzyn.actor.domain.conversation.vo.ConversationVO;
import com.holzyn.actor.domain.conversation.vo.MessageVO;
import com.holzyn.actor.shared.error.R;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 会话 CRUD 控制器（从原 {@code ConversationController} 拆出）。
 *
 * <p><b>为什么拆</b>：原控制器同时装了会话 CRUD 与「生成式」两类端点——前者的每个动词都只
 * 读写对话域自己的三张表（建会话/改场景/查详情/列会话/查消息/删会话），后者的每个动词都要调
 * agent 的扮演编排（发消息/流式推送/世界事件注入/无玩家推进）。把它们留在同一个类里，
 * 就只有两种结局：agent 那个控制器去 import 对话域的服务与 VO（入边清不掉），
 * 或者对话域把「生成」也拉回来（出边重新长出来）。按「谁的表谁的门」拆开，两边都不必妥协。</p>
 *
 * <p><b>为什么包名是 {@code rest} 而不是 {@code controller}</b>： 时
 * {@code domain.conversation.controller} 这个包名归 agent（旧对话 UI 门面），而本类归对话构件。
 * 两个构件不能共用一个包名——耦合基线的归属是按<b>包</b>算的，共用会让「谁在依赖谁」失去意义。
 * 已把 agent 侧那两个控制器并入 {@code domain.agent.conversation.controller}，
 * 本类保留 {@code rest} 命名以免与「五层归位的 api」混淆。</p>
 *
 * <p><b>路由不变</b>：路径与 HTTP 动词逐条照搬，前端零改动——两个控制器都挂
 * {@code /api}，Spring 按路径分发，不关心它们分属哪个构件。</p>
 */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class ConversationCrudController {

    /** 会话服务（对话域唯一写入口） */
    private final ConversationService conversationService;

    /**
     * 创建会话（单聊/群聊）。
     *
     * @param projectId 项目 ID
     *
     * @param dto 会话入参（mode + characterIds）
     *
     * @return 创建后的会话
     */
    @PostMapping("/worlds/{projectId}/conversations")
    public R<ConversationVO> create(@PathVariable("projectId") Long projectId,
                                    @Valid @RequestBody ConversationDTO dto) {
        return R.ok(conversationService.create(projectId, dto));
    }

    /**
     * 会话「对话场景」（对话所在地 / 世界时间快照）。
     *
     * @param id 会话主键
     *
     * @param dto 场景入参（location/gameTimeText 可空；location 空串=清空为远程通讯）
     *
     * @return 更新后的会话 VO
     */
    @PutMapping("/conversations/{id}/scene")
    public R<ConversationVO> updateScene(@PathVariable("id") Long id,
                                         @RequestBody(required = false) ConversationSceneDTO dto) {
        ConversationSceneDTO req = dto == null ? new ConversationSceneDTO(null, null) : dto;
        return R.ok(conversationService.updateScene(id, req.location(), req.gameTimeText()));
    }

    /**
     * 会话详情。
     *
     * @param id 会话主键
     *
     * @return 会话详情（含成员角色 ID）
     */
    @GetMapping("/conversations/{id}")
    public R<ConversationVO> detail(@PathVariable("id") Long id) {
        return R.ok(conversationService.detail(id));
    }

    /**
     * 项目会话列表（按更新时间倒序）。
     *
     * @param projectId 项目 ID
     *
     * @return 会话列表
     */
    @GetMapping("/worlds/{projectId}/conversations")
    public R<List<ConversationVO>> list(@PathVariable("projectId") Long projectId) {
        return R.ok(conversationService.list(projectId));
    }

    /**
     * 历史消息（按创建顺序升序）。
     *
     * @param id 会话主键
     *
     * @return 消息列表
     */
    @GetMapping("/conversations/{id}/messages")
    public R<List<MessageVO>> messages(@PathVariable("id") Long id) {
        return R.ok(conversationService.messages(id));
    }

    /**
     * 删除会话（归属校验）。
     *
     * @param id 会话主键
     *
     * @return 删除确认
     */
    @DeleteMapping("/conversations/{id}")
    public R<Map<String, Object>> delete(@PathVariable("id") Long id) {
        conversationService.delete(id);
        return R.ok(Map.of("id", id, "deleted", true));
    }
}
