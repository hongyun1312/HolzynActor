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

package com.holzyn.actor.domain.companion.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Data;
import org.hibernate.annotations.DynamicUpdate;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 陪伴对话线程，对应表 {@code cmp.companion_thread}。
 *
 * <p><b>为什么一天一条</b>：会话无限变长会让每一轮都更贵，也会让「昨天说过的事」与「今天说过的事」
 * 在上下文里同等新鲜。按本地日切分后，昨天的事靠长期记忆与日记带过来——那恰好是「她记得」的语义。</p>
 *
 * <p><b>「哪一天」由 {@code PresenceClockPort.localDayOf} 回答</b>，不是 {@code LocalDate.now()}：
 * 换日时刻是可配的（凌晨 5 点前还算前一天），各处自己算会出现「日记在前一天、消息落进后一天」。</p>
 */
@Data
@Entity
@DynamicUpdate
@Table(name = "companion_thread", schema = "cmp")
public class CompanionThread {

    /** 主键（自增） */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 陪伴角色 ID */
    @Column(name = "companion_id", nullable = false)
    private Long companionId;

    /** 线程所属的本地日（按换日时刻切分） */
    @Column(name = "local_date", nullable = false)
    private LocalDate localDate;

    /** 线程标题（首句或日期） */
    @Column(length = 128)
    private String title;

    /** 线程内消息条数 */
    @Column(name = "message_count", nullable = false)
    private Integer messageCount = 0;

    /** 最后一条消息时刻 */
    @Column(name = "last_message_at")
    private LocalDateTime lastMessageAt;

    /** 关闭时刻（跨日后由下一线程取代） */
    @Column(name = "closed_at")
    private LocalDateTime closedAt;

    /**
     * 更早对话的压缩摘要（Agent 式 checkpoint）。
     *
     * <p>压缩后这一段替代被覆盖的消息进入上下文；它只在压缩时改写，
     * 「摘要 + 之后的新消息」正好拼回完整对话，不会丢掉中间某一段。</p>
     */
    @Column(name = "summary_text", columnDefinition = "text")
    private String summaryText;

    /** 摘要覆盖到的最后一条消息 ID（该 ID 及更早的消息不再逐条进入上下文） */
    @Column(name = "summary_upto_message_id")
    private Long summaryUptoMessageId;

    /** 最近一次压缩时刻 */
    @Column(name = "summary_at")
    private LocalDateTime summaryAt;

    /**
     * 最近一次对话实际的输入 token 数。
     *
     * <p>阈值按实测值判断，不按字符估算：中文、标点、标签的折算比各不相同，
     * 估出来的数字会让「已占四成」时而早到、时而永远不到。</p>
     */
    @Column(name = "last_prompt_tokens")
    private Integer lastPromptTokens;

    /** 最近一次输入 token 的采样时刻 */
    @Column(name = "last_prompt_tokens_at")
    private LocalDateTime lastPromptTokensAt;

    /** 创建时间 */
    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;
}
