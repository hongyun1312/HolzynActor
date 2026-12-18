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

package com.holzyn.actor.domain.dialogue.entity;

import jakarta.persistence.*;
import lombok.Data;
import java.time.LocalDateTime;

/**
 * 消息实体，对应表 actor_dialogue_message（九模块规范化重构 原 actor_message，对话模块）。
 * <p>职责：存储对话消息——角色（user/assistant/system）、类型（text/action/event）、
 * 正文与 SSE 流式原始增量、SSE 状态（streaming/done/failed）及 token 用量。</p>
 */
@Data
@Entity
@Table(name = "dialogue_message", schema = "soc")
public class ActorMessage {

    /**
     * 世界事件注入 AI 上下文的前缀（语义梳理， A5）：
     * An event row is stored as role=system/type=event, and both the single-chat and the group-chat
     * assemblers prepend this prefix when injecting it, so the two can never drift apart. An event is
     * context about what happened in the world, not an instruction.
     */
    public static final String EVENT_CONTEXT_PREFIX = "【World event】";

    /** 主键（自增） */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 会话 ID（关联 actor_conversation.id） */
    @Column(name = "conversation_id", nullable = false)
    private Long conversationId;

    /** 角色 ID（assistant 消息归属的角色，user/system 可为空） */
    @Column(name = "character_id")
    private Long characterId;

    /** 角色：user / assistant / system */
    @Column(length = 10, nullable = false)
    private String role;

    /** 类型：text 文本 / action 行动 / event 事件 */
    @Column(length = 10, nullable = false)
    private String type = "text";

    /** 正文（assistant 为最终落库文本） */
    @Column(columnDefinition = "LONGTEXT")
    private String content;

    /** SSE 流式原始增量（调试用，可清理） */
    @Column(name = "raw_stream", columnDefinition = "LONGTEXT")
    private String rawStream;

    /**
     * Player reply suggestions generated for this turn: a JSON array of {tone,text}.
     *
     * <p>Stored on the message it answers so the client shows a batch only while that message is
     * still the last one; nothing is cleared by a background job.
     */
    @Column(name = "suggestions_json", columnDefinition = "LONGTEXT")
    private String suggestionsJson;

    /** SSE 状态：streaming / done / failed / stopped（stopped=玩家主动停止，正文是片段） */
    @Column(length = 10, nullable = false)
    private String status = "done";

    /** 输入 token 数 */
    @Column(name = "token_in")
    private Integer tokenIn = 0;

    /** 输出 token 数 */
    @Column(name = "token_out")
    private Integer tokenOut = 0;

    /** 输入中命中上下文缓存的 token 数（DeepSeek prompt_cache_hit_tokens，可空） */
    @Column(name = "prompt_cache_hit_tokens")
    private Integer cacheHitTokens = 0;

    /** 输入中未命中缓存、需全量计算的 token 数（可空） */
    @Column(name = "prompt_cache_miss_tokens")
    private Integer cacheMissTokens = 0;

    /** 创建时间 */
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    /**
     * 插入前回调：填充时间与默认值。
     */
    /** 世界时间轴（游戏秒）： 起由 {@code WorldTimeListener} 统一填充，读不到时钟写 0 并告警。 */
    @Column(name = "game_second")
    private Long gameSecond;

    /** 乐观锁版本号（标准列）：JPA {@code @Version} 维护，每次更新 +1。 */
    @Version
    @Column(name = "row_version", nullable = false)
    private long rowVersion;

    @PrePersist
    void prePersist() {
        if (createdAt == null) createdAt = LocalDateTime.now();
        if (type == null) type = "text";
        if (status == null) status = "done";
        if (tokenIn == null) tokenIn = 0;
        if (tokenOut == null) tokenOut = 0;
        if (cacheHitTokens == null) cacheHitTokens = 0;
        if (cacheMissTokens == null) cacheMissTokens = 0;
    }
}