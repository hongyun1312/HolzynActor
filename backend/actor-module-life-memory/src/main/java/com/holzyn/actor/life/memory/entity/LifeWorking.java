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

package com.holzyn.actor.life.memory.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 生活记忆·L1 工作项：此刻手上/心里正搁着的事。
 *
 * <p>工作记忆是"注意力"，不是"记忆"：过 {@code expiresGameSecond} 自动失效，
 * 召回时优先级最高但不参与长期统计。{@code source} 说明它是从哪来的
 * （对话/决策/到期提醒），便于排查"角色为什么突然提这个"。</p>
 */
@Data
@Entity
@Table(name = "life_working", schema = "mnd")
public class LifeWorking {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "project_id")
    private Long projectId;

    @Column(name = "character_identity_code", length = 64)
    private String characterRef;

    /** intention / focus / carry / emotion。 */
    @Column(name = "item_type", length = 20)
    private String itemType;

    /** 时间轴口径：写入或最近刷新游戏秒。 */
    @Column(name = "game_second", nullable = false)
    private Long gameSecond = 0L;

    @Column(columnDefinition = "TEXT")
    private String content;

    private Integer importance = 2;

    /** dialogue / decision / open_loop / plan。 */
    @Column(length = 20)
    private String source;

    /** active / done / expired。 */
    @Column(length = 20, nullable = false)
    private String status = "active";

    @Column(name = "expires_game_second")
    private Long expiresGameSecond;

    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @Version
    @Column(name = "row_version", nullable = false)
    private long rowVersion;

    @PrePersist
    void prePersist() {
        LocalDateTime now = LocalDateTime.now();
        if (createdAt == null) {
            createdAt = now;
        }
        if (updatedAt == null) {
            updatedAt = now;
        }
        if (status == null) {
            status = "active";
        }
    }

    @PreUpdate
    void preUpdate() {
        updatedAt = LocalDateTime.now();
    }
}
