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

package com.holzyn.actor.domain.world.entity;

import jakarta.persistence.*;
import lombok.Data;
import java.time.LocalDateTime;

/**
 * 世界演化轮次消息实体，对应表 actor_evolution_turn。
 * <p>职责：记录演化会话的消息流——角色对话（text/assistant）、角色行动（action）、
 * 系统环境变化（system）、事件卡片（event）；character_id NULL=系统/环境消息。
 * 与 .holzyn events.jsonl 的 kind=system/event/action 对齐。</p>
 */
@Data
@Entity
@Table(name = "evolution_turn", schema = "sct")
public class ActorEvolutionTurn {

    /** 主键（自增） */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 演化会话 ID */
    @Column(name = "evolution_id", nullable = false)
    private Long evolutionId;

    /** 归属角色 ID（NULL=系统/环境） */
    @Column(name = "character_id")
    private Long characterId;

    /** 角色：system / assistant / user */
    @Column(nullable = false, length = 10)
    private String role = "assistant";

    /** 消息类型：text 对话 / action 行动 / system 系统环境变化 / event 事件 */
    @Column(nullable = false, length = 20)
    private String type = "text";

    /** 消息内容 */
    @Column(nullable = false, columnDefinition = "TEXT")
    private String content;

    /** 游戏时刻（小时数，可空） */
    @Column(name = "game_hour")
    private Long gameHour;

    /** 创建时间 */
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    /**
     * 插入前回调：填充时间与默认值。
     */
    /** 世界时间轴（游戏秒）：R5 起由 {@code WorldTimeListener} 统一填充，读不到时钟写 0 并告警。 */
    @Column(name = "game_second")
    private Long gameSecond;

    /** 乐观锁版本号（R5 标准列）：JPA {@code @Version} 维护，每次更新 +1。 */
    @Version
    @Column(name = "row_version", nullable = false)
    private long rowVersion;

    @PrePersist
    void prePersist() {
        if (createdAt == null) createdAt = LocalDateTime.now();
        if (role == null || role.isBlank()) role = "assistant";
        if (type == null || type.isBlank()) type = "text";
    }
}
