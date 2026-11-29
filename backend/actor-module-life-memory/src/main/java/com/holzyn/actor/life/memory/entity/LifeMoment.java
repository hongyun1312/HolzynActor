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
 * 生活记忆·时刻：情节里的一个可观察事件。
 *
 * <p>{@code content} 只写"能看到/听到的事"，{@code quote} 存原话；{@code observed=true} 表示
 * 本人亲眼所见，{@code false} 表示听说/推断。把"观察"与"解释"分开，是后续"两种说法"与
 * "记不清"的结构基础。</p>
 */
@Data
@Entity
@Table(name = "life_moment", schema = "mnd")
public class LifeMoment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "episode_id", nullable = false)
    private Long episodeId;

    @Column(name = "project_id")
    private Long projectId;

    @Column(name = "character_identity_code", length = 64)
    private String characterRef;

    @Column(name = "game_second")
    private Long gameSecond = 0L;

    private Integer seq = 0;

    @Column(length = 20)
    private String kind;

    @Column(columnDefinition = "TEXT")
    private String content;

    @Column(columnDefinition = "TEXT")
    private String quote;

    @Column(name = "who_identity_code", length = 64)
    private String whoRef;

    @Column(name = "who_name", length = 200)
    private String whoName;

    @Column(name = "place_name", length = 200)
    private String placeName;

    private Integer affect = 0;

    private Integer importance = 2;

    private Integer certainty = 70;

    @Column(name = "source_type", length = 20)
    private String sourceType;

    @Column(name = "source_ref", length = 64)
    private String sourceRef;

    private Boolean observed = true;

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
        if (observed == null) {
            observed = true;
        }
    }
}
