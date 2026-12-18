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
 * One day's push on one thread.
 *
 * <p>The beat is the contract between the director and the world: the director writes down
 * what is at stake and what would count as a payoff, then the injector turns it into an event
 * plus a situation the cast can perceive. Evidence events arriving later are appended to the
 * same row, which is what makes the causal chain readable afterwards.</p>
 */
@Data
@Entity
@Table(name = "narrative_beat", schema = "sct")
public class NarrativeBeat {

    /** Opening beat: the intent and the obstacle are established. */
    public static final String TYPE_SETUP = "setup";
    /** Escalation: the obstacle gets more expensive. */
    public static final String TYPE_ESCALATE = "escalate";
    /** Turn: an unexpected but explainable new fact or cost. */
    public static final String TYPE_TURN = "turn";
    /** Payoff: the stakes are settled one way or another. */
    public static final String TYPE_PAYOFF = "payoff";

    /** Planned but not injected yet. */
    public static final String STATUS_PLANNED = "planned";
    /** Injected as a world event plus stimuli. */
    public static final String STATUS_INJECTED = "injected";
    /** At least one evidence event was collected. */
    public static final String STATUS_LANDED = "landed";
    /** Injection failed; the day continues without this beat. */
    public static final String STATUS_FAILED = "failed";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "project_id", nullable = false)
    private Long projectId;

    /** World second of the row, filled by the world time filler; the timeline ordering key. */
    @Column(name = "game_second", nullable = false)
    private Long gameSecond;

    @Column(name = "thread_id", nullable = false)
    private Long threadId;

    @Column(name = "game_day", nullable = false)
    private Long gameDay;

    @Column(name = "beat_type", nullable = false, length = 20)
    private String beatType = TYPE_ESCALATE;

    @Column(nullable = false, length = 300)
    private String intent;

    @Column(length = 300)
    private String obstacle;

    @Column(name = "turn_hint", length = 300)
    private String turnHint;

    @Column(length = 300)
    private String stakes;

    /** Comma separated character refs (npc:1,npc:6). */
    @Column(name = "target_refs", length = 300)
    private String targetRefs;

    @Column(name = "scene_name", length = 80)
    private String sceneName;

    @Column(name = "payoff_condition", length = 300)
    private String payoffCondition;

    @Column(nullable = false, length = 20)
    private String status = STATUS_PLANNED;

    /** World event id created by the injector (causal parent of later evidence). */
    @Column(name = "event_id")
    private Long eventId;

    /** Evidence event ids, comma separated, in arrival order. */
    @Column(name = "evidence_event_ids", length = 1000)
    private String evidenceEventIds;

    @Column(name = "ai_trace_id", length = 64)
    private String aiTraceId;

    @Column(name = "created_at")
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
        if (status == null || status.isBlank()) {
            status = STATUS_PLANNED;
        }
        if (beatType == null || beatType.isBlank()) {
            beatType = TYPE_ESCALATE;
        }
    }

    @PreUpdate
    void preUpdate() {
        updatedAt = LocalDateTime.now();
    }
}
