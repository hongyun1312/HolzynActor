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
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 生活记忆·日记：按游戏日的第一人称日结。
 *
 * <p>日记是"自我叙述"的锚：角色的语气、在意的事、没放下的心事都会沉到这里。
 * {@code unresolvedCount} 是当天结束时仍未闭的未完成结构数量，供"心里装着事"的渲染使用。</p>
 */
@Data
@Entity
@Table(name = "life_diary", schema = "mnd")
public class LifeDiary {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "project_id")
    private Long projectId;

    @Column(name = "character_identity_code", length = 64)
    private String characterRef;

    @Column(name = "game_day", nullable = false)
    private Long gameDay = 0L;

    /** 时间轴口径：该游戏日结束的游戏秒。 */
    @Column(name = "game_second", nullable = false)
    private Long gameSecond = 0L;

    @Column(columnDefinition = "TEXT")
    private String text;

    @Column(length = 20)
    private String mood;

    @Column(name = "unresolved_count")
    private Integer unresolvedCount = 0;

    @Column(name = "source_episode_ids", columnDefinition = "TEXT")
    private String sourceEpisodeIds;

    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @Version
    @Column(name = "row_version", nullable = false)
    private long rowVersion;

    @PrePersist
    void prePersist() {
        if (createdAt == null) {
            createdAt = LocalDateTime.now();
        }
    }
}
