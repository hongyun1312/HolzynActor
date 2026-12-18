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
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * One row per game day: the numbers the narrative run is judged by.
 *
 * <p>Stored rather than computed on demand because the whole point is comparing runs.
 * Events are retained in a rolling window, so a metric recomputed later would silently
 * change its meaning once the window moves; the row freezes what the day looked like.</p>
 */
@Data
@Entity
@Table(name = "narrative_health", schema = "sct")
public class NarrativeHealthRow {

    /** The day's story came from the model. */
    public static final String STORY_AI = "ai";
    /** The day's story was assembled from the beat and the evidence. */
    public static final String STORY_TEMPLATE = "template";
    /** No story was written for the day. */
    public static final String STORY_NONE = "none";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "project_id", nullable = false)
    private Long projectId;

    /** World second of the row, filled by the world time filler; the timeline ordering key. */
    @Column(name = "game_second", nullable = false)
    private Long gameSecond;

    @Column(name = "game_day", nullable = false)
    private Long gameDay;

    @Column(nullable = false)
    private Integer threads = 0;

    @Column(nullable = false)
    private Integer beats = 0;

    @Column(name = "closed_threads", nullable = false)
    private Integer closedThreads = 0;

    @Column(name = "goals_closed", nullable = false)
    private Integer goalsClosed = 0;

    @Column(nullable = false)
    private Integer hooks = 0;

    @Column(name = "relation_share", nullable = false)
    private Double relationShare = 0.0d;

    @Column(name = "template_share", nullable = false)
    private Double templateShare = 0.0d;

    @Column(name = "causality_rate", nullable = false)
    private Double causalityRate = 0.0d;

    @Column(name = "story_source", length = 20)
    private String storySource = STORY_NONE;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Version
    @Column(name = "row_version", nullable = false)
    private long rowVersion;

    @PrePersist
    void prePersist() {
        if (createdAt == null) {
            createdAt = LocalDateTime.now();
        }
        if (threads == null) {
            threads = 0;
        }
        if (beats == null) {
            beats = 0;
        }
        if (closedThreads == null) {
            closedThreads = 0;
        }
        if (goalsClosed == null) {
            goalsClosed = 0;
        }
        if (hooks == null) {
            hooks = 0;
        }
        if (relationShare == null) {
            relationShare = 0.0d;
        }
        if (templateShare == null) {
            templateShare = 0.0d;
        }
        if (causalityRate == null) {
            causalityRate = 0.0d;
        }
        if (storySource == null || storySource.isBlank()) {
            storySource = STORY_NONE;
        }
    }
}
