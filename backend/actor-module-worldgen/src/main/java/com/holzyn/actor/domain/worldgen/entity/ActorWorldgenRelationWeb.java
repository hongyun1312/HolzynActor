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

package com.holzyn.actor.domain.worldgen.entity;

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
 * Relation web of one world, one row per project.
 *
 * <p>The edges live in {@code edges_json} rather than in rows because the web is authored and read
 * as a whole: it is a design artifact of the cast, bounded by a dozen people, and splitting it into
 * rows would only buy the ability to query a single edge that nobody queries alone. The canonical
 * relation code stays in the JSON because the relation table's type column is display text for the
 * world language, and a code is not display text.</p>
 *
 * <p>The unique key on {@code project_id} makes "this world has one web" a database fact; a
 * regeneration refreshes that row instead of leaving two designs to compete.</p>
 */
@Data
@Entity
@Table(name = "worldgen_relation_web", schema = "sct")
public class ActorWorldgenRelationWeb {

    /** Primary key. */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Owning project. */
    @Column(name = "project_id", nullable = false)
    private Long projectId;

    /** Generation task that produced this web; null for a manually maintained web. */
    @Column(name = "task_id")
    private Long taskId;

    /** Cast-to-cast edges, as a JSON array of relation edge views. */
    @Column(name = "edges_json", nullable = false, columnDefinition = "TEXT")
    private String edgesJson;

    /** Origin of the row: {@code workflow} or {@code manual}. */
    @Column(name = "source", length = 20, nullable = false)
    private String source;

    /** World timeline position, filled by {@code WorldTimeFiller} at insert. */
    @Column(name = "game_second")
    private Long gameSecond;

    /** Creation timestamp. */
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    /** Last update timestamp. */
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    /** Optimistic lock version. */
    @Version
    @Column(name = "row_version", nullable = false)
    private long rowVersion;

    /**
     * Fills the defaults a caller does not have to know about.
     */
    @PrePersist
    void prePersist() {
        LocalDateTime now = LocalDateTime.now();
        if (createdAt == null) {
            createdAt = now;
        }
        if (updatedAt == null) {
            updatedAt = now;
        }
        if (source == null || source.isBlank()) {
            source = "workflow";
        }
    }

    /**
     * Refreshes the update timestamp.
     */
    @PreUpdate
    void preUpdate() {
        updatedAt = LocalDateTime.now();
    }
}
