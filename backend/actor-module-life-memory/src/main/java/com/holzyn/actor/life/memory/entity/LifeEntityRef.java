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
 * 生活记忆·实体索引：人物、地点、物品、组织、事件的可匹配名字。
 *
 * <p>它是"线索召回"的字典：文本里出现一个名字，就能沿 {@link LifeLink} 找到相关情节。
 * 同一项目内 {@code entity_ref} 唯一；别名用换行分隔，匹配时逐个 contains。</p>
 */
@Data
@Entity
@Table(name = "life_entity_ref", schema = "mnd")
public class LifeEntityRef {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "project_id")
    private Long projectId;

    @Column(name = "entity_identity_code", length = 64)
    private String entityRef;

    /** npc / place / item / org / event。 */
    @Column(name = "entity_type", length = 20)
    private String entityType;

    /** 时间轴口径：最近一次同步游戏秒。 */
    @Column(name = "game_second", nullable = false)
    private Long gameSecond = 0L;

    @Column(length = 200)
    private String name;

    @Column(name = "aliases_text", columnDefinition = "TEXT")
    private String aliasesText;

    @Column(name = "first_seen_game_second")
    private Long firstSeenGameSecond = 0L;

    @Column(name = "last_seen_game_second")
    private Long lastSeenGameSecond = 0L;

    private Double salience = 0.0;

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
    }

    @PreUpdate
    void preUpdate() {
        updatedAt = LocalDateTime.now();
    }
}
