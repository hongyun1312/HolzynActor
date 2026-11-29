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
 * 生活记忆·情节：一段有边界的生活经历。
 *
 * <p>它是召回单位：角色想起的是"那天在茶馆发生的事"，不是一句孤立的话。时刻（{@link LifeMoment}）
 * 是它的证据；实体链接（{@link LifeLink}）是它的线索；确信度（{@code certainty}）决定它被说出来时
 * 有多确定。</p>
 */
@Data
@Entity
@Table(name = "life_episode", schema = "mnd")
public class LifeEpisode {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "project_id")
    private Long projectId;

    /** 归属角色；NULL=项目级世界大事记。 */
    @Column(name = "character_identity_code", length = 64)
    private String characterRef;

    @Column(name = "game_second_start")
    private Long gameSecondStart = 0L;

    @Column(name = "game_second_end")
    private Long gameSecondEnd = 0L;

    @Column(name = "game_day")
    private Long gameDay = 0L;

    /** 时间轴口径：最近一次事件游戏秒（与 {@code gameSecondEnd} 同源）。 */
    @Column(name = "game_second", nullable = false)
    private Long gameSecond = 0L;

    @Column(name = "place_name", length = 200)
    private String placeName;

    @Column(name = "place_ref", length = 64)
    private String placeRef;

    /** 参与人引用 JSON 数组文本（只读展示用；检索走 life_link）。 */
    @Column(name = "participants_json", columnDefinition = "TEXT")
    private String participantsJson;

    @Column(length = 200)
    private String title;

    @Column(columnDefinition = "TEXT")
    private String summary;

    @Column(name = "event_kind", length = 20)
    private String eventKind;

    /** 情绪价 -2..2。 */
    private Integer affect = 0;

    /** 唤醒度 0..1。 */
    private Double arousal = 0.0;

    private Integer importance = 3;

    /** 显著度 0..1（重要度 + 承诺 + 情绪 + 意外的综合）。 */
    private Double salience = 0.0;

    /** 确信度 0..100。 */
    private Integer certainty = 70;

    @Column(name = "source_type", length = 20)
    private String sourceType;

    @Column(name = "source_ref", length = 64)
    private String sourceRef;

    /** active / faded / archived。 */
    @Column(length = 20)
    private String status = "active";

    @Column(name = "access_count")
    private Integer accessCount = 0;

    @Column(name = "last_recall_at")
    private LocalDateTime lastRecallAt;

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
        if (status == null) {
            status = "active";
        }
    }

    @PreUpdate
    void preUpdate() {
        updatedAt = LocalDateTime.now();
    }
}
