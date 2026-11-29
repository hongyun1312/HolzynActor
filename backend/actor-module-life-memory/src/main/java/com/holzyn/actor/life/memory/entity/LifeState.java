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
 * 生活记忆·每角色游标：已处理到哪里、写过哪天的日记、累计多少条。
 *
 * <p>它是幂等与补算的依据：写入方据此判断"这段对话是否已经记过"，日记据此判断
 * "今天是否已经结过"。单角色单行，唯一键 (project, character)。</p>
 */
@Data
@Entity
@Table(name = "life_state", schema = "mnd")
public class LifeState {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "project_id")
    private Long projectId;

    @Column(name = "character_identity_code", length = 64)
    private String characterRef;

    /** 时间轴口径：最近一次写入游戏秒。 */
    @Column(name = "game_second", nullable = false)
    private Long gameSecond = 0L;

    @Column(name = "last_episode_game_second")
    private Long lastEpisodeGameSecond = 0L;

    @Column(name = "last_diary_game_day")
    private Long lastDiaryGameDay = -1L;

    @Column(name = "total_episodes")
    private Long totalEpisodes = 0L;

    @Column(name = "total_moments")
    private Long totalMoments = 0L;

    @Column(name = "last_consolidate_game_second")
    private Long lastConsolidateGameSecond = 0L;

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
