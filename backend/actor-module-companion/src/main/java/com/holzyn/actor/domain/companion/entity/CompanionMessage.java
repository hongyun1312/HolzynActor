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
import jakarta.persistence.Version;
import lombok.Data;
import org.hibernate.annotations.DynamicUpdate;

import java.time.LocalDateTime;

/**
 * 陪伴消息，对应表 {@code cmp.companion_message}。
 *
 * <p><b>一行一条，而不是一句一条</b>：界面上「她连发三条」是同一个回复的三个分段，共用一个已读状态、
 * 一个心情快照与一次 AI 调用。把分段拆成行会让「她说了什么」与「她分几次发完」变成同一张表里的两种事实。</p>
 *
 * <p><b>已读是行为不是延迟</b>：{@link #readAt} 由用户真的看到时写入（前端可见即回执），
 * 不做「等 5 秒算已读」——那只是假装。</p>
 *
 * <p><b>{@link #segmentsJson} 保存的是发送节奏</b>（每段的文本与时间戳），用于重连后按原节奏回放；
 * 正文 {@link #content} 始终是完整的一段话，列表预览与检索都读它。</p>
 */
@Data
@Entity
@DynamicUpdate
@Table(name = "companion_message", schema = "cmp")
public class CompanionMessage {

    /** 用户方向 */
    public static final String ROLE_USER = "user";

    /** 她方向 */
    public static final String ROLE_COMPANION = "companion";

    /** 主动类型：用户要求到点提醒（不占每日额度）。 */
    public static final String PROACTIVE_OWNER = "owner";

    /** 主动类型：她自己惦记的事（占额度）。 */
    public static final String PROACTIVE_CARE = "care";

    /** 主动类型：很久没说话，想他。 */
    public static final String PROACTIVE_MISS = "miss";

    /** 主动类型：到饭点了。 */
    public static final String PROACTIVE_MEAL = "meal";

    /** 主动类型：想分享自己看到/想到的东西。 */
    public static final String PROACTIVE_SHARE = "share";

    /** 主动类型：单纯有点无聊。 */
    public static final String PROACTIVE_IDLE = "idle";

    /** 主键（自增） */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 陪伴角色 ID */
    @Column(name = "companion_id", nullable = false)
    private Long companionId;

    /** 所属线程 ID */
    @Column(name = "thread_id", nullable = false)
    private Long threadId;

    /** 消息方向：user 用户 / companion 她 */
    @Column(nullable = false, length = 16)
    private String role;

    /** 消息正文 */
    @Column(nullable = false, columnDefinition = "text")
    private String content;

    /** 分段发送的片段与时间戳（JSON 数组） */
    @Column(name = "segments_json", columnDefinition = "text")
    private String segmentsJson;

    /** 是否由她主动发出 */
    @Column(nullable = false)
    private boolean proactive;

    /**
     * 主动消息的类型（非主动时为空）：{@code owner} 用户要求到点提醒，{@code care} 她自己惦记，
     * 以及搭话的原因 {@code miss}/{@code meal}/{@code share}/{@code idle}。
     *
     * <p>为什么要分类型而不是只留一个布尔：每日主动上限统计的是"她自己想找你"的那几种，用户让她
     * 提醒的事不该占这个额度——把两者混在一起，用户会发现"让她八点叫我"之后，那天她就再没主动
     * 说过话。</p>
     */
    @Column(name = "proactive_kind", length = 16)
    private String proactiveKind;

    /** 用户读到这条消息的时刻 */
    @Column(name = "read_at")
    private LocalDateTime readAt;

    /** 发送时刻的心情快照（基调 + 主要情绪） */
    @Column(name = "mood_snapshot", length = 64)
    private String moodSnapshot;

    /** 创建时间 */
    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    /** 乐观锁版本号 */
    @Version
    @Column(name = "row_version", nullable = false)
    private long rowVersion;
}
