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
 * 生活记忆·自我叙事块：身份、信念、价值观、人生章节。
 *
 * <p>与人物卡（设定）不同，这里的内容是"角色自己在生活里长出来的解释"，可被后续情节
 * 改写（{@code version} 递增）。{@code editable=false} 的块来自设定，只读不改。</p>
 */
@Data
@Entity
@Table(name = "life_self", schema = "mnd")
public class LifeIdentity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "project_id")
    private Long projectId;

    @Column(name = "character_identity_code", length = 64)
    private String characterRef;

    /** identity / belief / value / chapter / coat。 */
    @Column(name = "block_key", length = 50)
    private String blockKey;

    /** 时间轴口径：最近一次改写游戏秒。 */
    @Column(name = "game_second", nullable = false)
    private Long gameSecond = 0L;

    @Column(name = "block_name", length = 100)
    private String blockName;

    @Column(columnDefinition = "TEXT")
    private String content;

    private Integer importance = 3;

    private Boolean editable = true;

    private Integer version = 1;

    @Column(name = "source_episode_id")
    private Long sourceEpisodeId;

    private Boolean deleted = false;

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
        if (deleted == null) {
            deleted = false;
        }
        if (editable == null) {
            editable = true;
        }
        if (version == null) {
            version = 1;
        }
    }

    @PreUpdate
    void preUpdate() {
        updatedAt = LocalDateTime.now();
    }
}
