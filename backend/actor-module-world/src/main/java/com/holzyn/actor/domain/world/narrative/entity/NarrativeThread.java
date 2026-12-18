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

package com.holzyn.actor.domain.world.narrative.entity;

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
 * A narrative thread: one cross-day line the director keeps pushing.
 *
 * <p>A thread is the unit of continuity. It is created from something already in the world
 * (an open line, a world event, a promise, a goal, or a conflict named in the world setting)
 * and lives until the payoff condition is met, or until it stalls and is archived.</p>
 */
@Data
@Entity
@Table(name = "narrative_thread", schema = "sct")
public class NarrativeThread {

    /** Open, waiting for the first beat. */
    public static final String STATUS_OPEN = "open";
    /** Evidence keeps arriving, stakes are rising. */
    public static final String STATUS_ESCALATING = "escalating";
    /** A turn landed; the line is changing shape. */
    public static final String STATUS_TURNING = "turning";
    /** Payoff condition met. */
    public static final String STATUS_CLOSED = "closed";
    /** No evidence for several days. */
    public static final String STATUS_STALLED = "stalled";
    /** Stalled for too long; kept for history only. */
    public static final String STATUS_ARCHIVED = "archived";

    /** Origin: continued from an open thread. */
    public static final String ORIGIN_OPEN_THREAD = "open_thread";
    /** Origin: promoted from a world event. */
    public static final String ORIGIN_WORLD_EVENT = "world_event";
    /** Origin: a promise recorded as a contract fact. */
    public static final String ORIGIN_PROMISE = "promise";
    /** Origin: an active character goal. */
    public static final String ORIGIN_GOAL = "goal";
    /** Origin: a conflict named by the world setting. */
    public static final String ORIGIN_SEED = "seed";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "project_id", nullable = false)
    private Long projectId;

    /** World second of the row, filled by the world time filler; the timeline ordering key. */
    @Column(name = "game_second", nullable = false)
    private Long gameSecond;

    @Column(nullable = false, length = 120)
    private String title;

    @Column(nullable = false, length = 500)
    private String premise;

    @Column(length = 300)
    private String stakes;

    @Column(nullable = false, length = 20)
    private String status = STATUS_OPEN;

    @Column(nullable = false, length = 20)
    private String origin = ORIGIN_SEED;

    @Column(name = "start_day", nullable = false)
    private Long startDay;

    /** Day the payoff is expected; null means "as long as it takes". */
    @Column(name = "target_day")
    private Long targetDay;

    /** 1 = today's main line, 0 = candidate. */
    @Column(name = "main_flag", nullable = false)
    private Integer mainFlag = 0;

    /** Selection score, kept for explainability. */
    @Column(nullable = false)
    private Double salience = 0.0d;

    @Column(name = "last_evidence_day")
    private Long lastEvidenceDay;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @Version
    @Column(name = "row_version", nullable = false)
    private long rowVersion;

    /**
     * Whether the thread is still eligible for selection.
     *
     * @return true for open, escalating and turning
     */
    public boolean isLive() {
        return STATUS_OPEN.equals(status) || STATUS_ESCALATING.equals(status) || STATUS_TURNING.equals(status);
    }

    @PrePersist
    void prePersist() {
        LocalDateTime now = LocalDateTime.now();
        if (createdAt == null) {
            createdAt = now;
        }
        if (updatedAt == null) {
            updatedAt = now;
        }
        if (status == null || status.isBlank()) {
            status = STATUS_OPEN;
        }
        if (mainFlag == null) {
            mainFlag = 0;
        }
        if (salience == null) {
            salience = 0.0d;
        }
    }

    @PreUpdate
    void preUpdate() {
        updatedAt = LocalDateTime.now();
    }
}
