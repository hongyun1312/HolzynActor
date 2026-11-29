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
 * 生活记忆·有向印象：我对某人的记忆，方向不可对称。
 *
 * <p>{@code subjectRef → targetRef} 是方向；{@code mood} 是底色（暖/冷/防备/愧疚），
 * {@code impact} 是影响（帮我/伤我/欠我/无关）。同一件事在两个人身上可以留下相反印象，
 * 因此唯一键是 (project, subject, target)，而不是把印象塞进人物卡。</p>
 */
@Data
@Entity
@Table(name = "life_impression", schema = "mnd")
public class LifeImpression {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "project_id")
    private Long projectId;

    @Column(name = "subject_identity_code", length = 64, nullable = false)
    private String subjectRef;

    @Column(name = "target_identity_code", length = 64, nullable = false)
    private String targetRef;

    /** warm / cold / wary / guilty / neutral。 */
    @Column(length = 20)
    private String mood;

    /** helped / hurt / owed / owed_by / none。 */
    @Column(length = 20)
    private String impact;

    /** 触发印象的那件事（第一人称短句）。 */
    @Column(name = "event_text", columnDefinition = "TEXT")
    private String eventText;

    /** 我因此怎么做了/怎么想的。 */
    @Column(name = "outcome_text", columnDefinition = "TEXT")
    private String outcomeText;

    /** 现在仍带着的态度。 */
    @Column(name = "carried_text", columnDefinition = "TEXT")
    private String carriedText;

    @Column(name = "last_episode_id")
    private Long lastEpisodeId;

    @Column(name = "game_second")
    private Long gameSecond = 0L;

    private Integer certainty = 70;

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
