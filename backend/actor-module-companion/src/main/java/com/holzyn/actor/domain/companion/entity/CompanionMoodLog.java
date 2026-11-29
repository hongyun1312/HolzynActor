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
 * 心情变化记录，对应表 {@code cmp.companion_mood_log}。
 *
 * <p><b>为什么不是每次都记</b>：基调回归是时间的纯函数，每分钟都会算出一个新值。把回归结果也记下来，
 * 心情曲线会变成一条"每 60 秒一个点"的噪声线，真正有信息量的节点（被夸了一下、被冷落了）反而看不见。
 * 因此只有变化幅度过线时才落一行：基调变化 ≥6，或某项瞬态情绪变化 ≥20。</p>
 *
 * <p><b>为什么记 {@code delta} 而不是只记结果</b>：曲线要能回答"她为什么变好/变差"，只留结果就得反推；
 * 而反推在有回归的情况下不成立——两个点之间既有回归又有事件。</p>
 */
@Data
@Entity
@Table(name = "companion_mood_log", schema = "cmp")
public class CompanionMoodLog {

    /** 来源：对话。 */
    public static final String SOURCE_CHAT = "chat";

    /** 来源：事件（看到什么、想起什么）。 */
    public static final String SOURCE_EVENT = "event";

    /** 来源：用户手动修正。 */
    public static final String SOURCE_MANUAL = "manual";

    /** 主键（自增） */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 陪伴角色 ID */
    @Column(name = "companion_id", nullable = false)
    private Long companionId;

    /** 变化后的基调 0–100 */
    @Column(nullable = false)
    private Integer mood;

    /** 本次基调变化（±25 内；聊天来源已乘 0.5） */
    @Column(nullable = false)
    private Integer delta;

    /** 本次瞬态情绪变化 JSON */
    @Column(name = "dims_json", columnDefinition = "text")
    private String dimsJson;

    /** 她心里的一句话 */
    @Column(length = 200)
    private String reason;

    /** 来源 */
    @Column(nullable = false, length = 16)
    private String source = SOURCE_EVENT;

    /** 判定置信度 0–100（规则化判定为空） */
    private Integer confidence;

    /** 记录时间（她的本地时间） */
    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;
}
