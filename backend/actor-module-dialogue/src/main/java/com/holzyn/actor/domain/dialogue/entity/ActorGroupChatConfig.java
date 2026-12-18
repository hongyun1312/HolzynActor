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

package com.holzyn.actor.domain.dialogue.entity;

import jakarta.persistence.*;
import lombok.Data;
import java.time.LocalDateTime;

/**
 * User-level conversation settings, table soc.dialogue_config.
 *
 * <p>One row per user. It started as the group-chat reply cap and now holds every knob that
 * applies to the user's conversations regardless of which page they are on: the cap decides how
 * many members may speak in one round, the suggestion flag decides whether the client may ask for
 * player reply candidates after a round.
 */
@Data
@Entity
@Table(name = "dialogue_config", schema = "soc",
        uniqueConstraints = @UniqueConstraint(name = "uk_user_id", columnNames = "user_id"))
public class ActorGroupChatConfig {

    /** Primary key. */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Owning user; exactly one row per user. */
    @Column(name = "user_id", nullable = false)
    private Long userId;

    /** Members allowed to speak in one round (default 12, clamped to 1..20). */
    @Column(name = "max_replies", nullable = false)
    private Integer maxReplies = 12;

    /**
     * Whether player reply candidates are generated automatically after a round.
     *
     * <p>Kept here rather than in a new table because it shares the lifetime and the write path of
     * the reply cap; turning it off keeps the manual entry available, so this is a cost switch and
     * not a feature flag.
     */
    @Column(name = "suggestions_enabled", nullable = false)
    private Boolean suggestionsEnabled = Boolean.TRUE;

    /** Last write time. */
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    /** World time axis in game seconds, filled by WorldTimeListener; zero when the clock is unavailable. */
    @Column(name = "game_second")
    private Long gameSecond;

    /** Optimistic locking version. */
    @Version
    @Column(name = "row_version", nullable = false)
    private long rowVersion;

    @PrePersist
    void prePersist() {
        if (updatedAt == null) updatedAt = LocalDateTime.now();
        if (maxReplies == null) maxReplies = 12;
        if (suggestionsEnabled == null) suggestionsEnabled = Boolean.TRUE;
    }

    @PreUpdate
    void preUpdate() {
        updatedAt = LocalDateTime.now();
    }
}
