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
 * 生活记忆·未完成结构：答应过的事、欠着的情、发出去的邀请、说了一半的秘密、没解开的争执。
 *
 * <p>"活人感"很大程度上来自"还惦记着"：{@code status='open'} 的条目参与召回与搭话，
 * 到期未兑现会抬高显著度。它不是待办清单——{@code what} 用第一人称记，闭掉时写
 * {@code closedBy}（履行/食言/作废），为后续"食言会留疤"留出结构。</p>
 */
@Data
@Entity
@Table(name = "life_open_loop", schema = "mnd")
public class LifeOpenLoop {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "project_id")
    private Long projectId;

    @Column(name = "character_identity_code", length = 64)
    private String characterRef;

    /** promise / debt / invitation / secret / grudge。 */
    @Column(length = 20, nullable = false)
    private String kind;

    /** 时间轴口径：最近一次状态变更游戏秒。 */
    @Column(name = "game_second", nullable = false)
    private Long gameSecond = 0L;

    @Column(name = "with_identity_code", length = 64)
    private String withRef;

    @Column(name = "with_name", length = 200)
    private String withName;

    @Column(columnDefinition = "TEXT")
    private String what;

    @Column(name = "due_game_second")
    private Long dueGameSecond;

    /** open / kept / broken / voided。 */
    @Column(length = 20, nullable = false)
    private String status = "open";

    @Column(name = "opened_game_second")
    private Long openedGameSecond = 0L;

    @Column(name = "closed_game_second")
    private Long closedGameSecond;

    @Column(name = "closed_by", length = 64)
    private String closedBy;

    @Column(name = "evidence_episode_id")
    private Long evidenceEpisodeId;

    private Double salience = 0.5;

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
            status = "open";
        }
        if (salience == null) {
            salience = 0.5;
        }
    }

    @PreUpdate
    void preUpdate() {
        updatedAt = LocalDateTime.now();
    }
}
