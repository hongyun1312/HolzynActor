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
import jakarta.persistence.Index;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * One person the cast is missing, as a demand the resident generator can satisfy.
 *
 * <p>A slot never becomes a person: it records what kind of relation is missing, the words the
 * world uses for it, the age band derived from the code, and finally the id of whoever filled it.
 * Keeping the demand after it is filled is deliberate — the consistency step needs to prove that
 * every slot ended up with an edge, and a deleted slot could not testify to that.</p>
 *
 * <p>The unique key {@code (project_id, anchor_character_id, relation_code, slot_index)} is what
 * makes a workflow retry converge: the second run finds the slot instead of adding a twin.</p>
 */
@Data
@Entity
@Table(name = "relation_seed", schema = "sct",
        indexes = {
                @Index(name = "idx_relation_seed_pending", columnList = "project_id,status,required_flag"),
                @Index(name = "idx_relation_seed_anchor", columnList = "anchor_character_id")
        })
public class ActorWorldgenRelationSeed {

    /** Slot state: waiting for a person. */
    public static final String STATUS_PENDING = "PENDING";

    /** Slot state: a generated resident holds it. */
    public static final String STATUS_FILLED = "FILLED";

    /** Slot state: the world no longer wants this person. */
    public static final String STATUS_SKIPPED = "SKIPPED";

    /** Primary key. */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Owning project. */
    @Column(name = "project_id", nullable = false)
    private Long projectId;

    /** Web this slot belongs to. */
    @Column(name = "web_id", nullable = false)
    private Long webId;

    /** Cast member missing this person. */
    @Column(name = "anchor_character_id", nullable = false)
    private Long anchorCharacterId;

    /** Canonical relation code. */
    @Column(name = "relation_code", length = 32, nullable = false)
    private String relationCode;

    /** Ordinal of this code under the same anchor: the first parent is 0, the second is 1. */
    @Column(name = "slot_index", nullable = false)
    private Integer slotIndex;

    /** True when the world requires the slot to be filled; false when it may be skipped. */
    @Column(name = "required_flag", nullable = false)
    private Boolean requiredFlag;

    /** Relation word in the world language, for prompts and display. */
    @Column(name = "display_role", length = 50)
    private String displayRole;

    /** Preferred gender, as the world enumerates it. */
    @Column(name = "hint_gender", length = 20)
    private String hintGender;

    /** Lower bound of the derived age band. */
    @Column(name = "age_min")
    private Integer ageMin;

    /** Upper bound of the derived age band. */
    @Column(name = "age_max")
    private Integer ageMax;

    /** Occupation hint. */
    @Column(name = "hint_occupation", length = 100)
    private String hintOccupation;

    /** Affiliation hint. */
    @Column(name = "hint_affiliation", length = 100)
    private String hintAffiliation;

    /** Location hint. */
    @Column(name = "hint_location", length = 100)
    private String hintLocation;

    /** One sentence on who this person is to the anchor. */
    @Column(name = "note", length = 500)
    private String note;

    /** True when the person is meant to share the anchor's dwelling. */
    @Column(name = "cohabit", nullable = false)
    private Boolean cohabit;

    /** Slot state: {@code PENDING}, {@code FILLED} or {@code SKIPPED}. */
    @Column(name = "status", length = 16, nullable = false)
    private String status;

    /** Character that filled the slot. */
    @Column(name = "filled_character_id")
    private Long filledCharacterId;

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
     * Fills the defaults: a new slot is pending, optional, and not cohabiting.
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
        if (status == null || status.isBlank()) {
            status = STATUS_PENDING;
        }
        if (requiredFlag == null) {
            requiredFlag = Boolean.FALSE;
        }
        if (cohabit == null) {
            cohabit = Boolean.FALSE;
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
