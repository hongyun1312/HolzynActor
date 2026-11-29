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

import java.time.LocalDateTime;

/**
 * 养成变化流水，对应表 {@code cmp.companion_bond_log}。
 *
 * <p><b>为什么只追加不改写</b>：养成曲线、面板上的"最近变化"、审计时的复算，读的都是同一批行；
 * 一旦允许改写，"她现在 47 分"就没有任何一个可核对的过程，只剩一个结论。</p>
 *
 * <p><b>为什么同时记 delta 与 after</b>：delta 回答"这一轮为什么涨"，after 回答"涨完是多少"。
 * 只留 delta 要累加全部历史才能画曲线（角色聊上几个月后，面板打开就得扫几千行）；
 * 只留 after 则看不出哪一句起了作用。</p>
 *
 * <p><b>为什么截断也写一行</b>：单日上限把一次 +6 截成 +2 时，如果什么都不写，用户看到的是
 * "她今天怎么不涨了"，而真实原因是"今天已经涨够"。{@code truncated} 就是给这种情况留的痕迹。</p>
 */
@Data
@Entity
@Table(name = "companion_bond_log", schema = "cmp")
public class CompanionBondLog {

    /** 来源：对话。 */
    public static final String SOURCE_CHAT = "chat";

    /** 来源：主动消息被回应。 */
    public static final String SOURCE_PROACTIVE = "proactive";

    /** 来源：里程碑。 */
    public static final String SOURCE_MILESTONE = "milestone";

    /** 来源：规则兜底（模型不可用或输出非法）。 */
    public static final String SOURCE_RULE = "rule";

    /** 来源：档案导入。 */
    public static final String SOURCE_IMPORT = "import";

    /** 主键（自增） */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 陪伴角色 ID */
    @Column(name = "companion_id", nullable = false)
    private Long companionId;

    /** 来源 */
    @Column(nullable = false, length = 16)
    private String source = SOURCE_CHAT;

    /** 实际生效的亲密度变化 */
    @Column(name = "intimacy_delta", nullable = false)
    private Integer intimacyDelta = 0;

    /** 实际生效的默契变化 */
    @Column(name = "rapport_delta", nullable = false)
    private Integer rapportDelta = 0;

    /** 模型/规则给的原始亲密度提议（截断前） */
    @Column(name = "proposed_intimacy")
    private Integer proposedIntimacy;

    /** 模型/规则给的原始默契提议（截断前） */
    @Column(name = "proposed_rapport")
    private Integer proposedRapport;

    /** 落库后的亲密度 */
    @Column(name = "intimacy_after", nullable = false)
    private Integer intimacyAfter = 0;

    /** 落库后的默契 */
    @Column(name = "rapport_after", nullable = false)
    private Integer rapportAfter = 0;

    /** 落库后的关系阶段 */
    @Column(name = "stage_after", length = 16)
    private String stageAfter;

    /** 本次解锁的里程碑 key（未解锁为空） */
    @Column(length = 32)
    private String milestone;

    /** 她心里的一句话 */
    @Column(length = 200)
    private String reason;

    /** 是否被日上限截断 */
    @Column(nullable = false)
    private Boolean truncated = false;

    /** 触发这次变化的对话消息 ID */
    @Column(name = "message_id")
    private Long messageId;

    /** 判定时刻（Unix 毫秒） */
    @Column(name = "at_epoch_ms", nullable = false)
    private Long atEpochMs;

    /** 记录时间 */
    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;
}
