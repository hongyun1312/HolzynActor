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

package com.holzyn.actor.domain.world.narrative.repository;

import com.holzyn.actor.domain.world.narrative.entity.NarrativeThread;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Narrative thread store.
 *
 * <p>All lookups are scoped by project: a world only ever reads its own lines, and the
 * repository surface stays small enough that selection logic lives in the service.</p>
 */
@Repository
public interface NarrativeThreadRepository extends JpaRepository<NarrativeThread, Long> {

    /**
     * Live threads of a project, highest salience first.
     *
     * @param projectId project id
     * @param statuses statuses to include
     * @return threads, possibly empty
     */
    List<NarrativeThread> findByProjectIdAndStatusInOrderBySalienceDesc(Long projectId, Collection<String> statuses);

    /**
     * Today's main thread, if one was already picked.
     *
     * @param projectId project id
     * @param mainFlag 1 for main
     * @param statuses statuses to include
     * @return the most salient match
     */
    Optional<NarrativeThread> findFirstByProjectIdAndMainFlagAndStatusInOrderBySalienceDesc(
            Long projectId, Integer mainFlag, Collection<String> statuses);

    /**
     * Every thread of a project, newest first (API listing and diagnostics).
     *
     * @param projectId project id
     * @return threads
     */
    List<NarrativeThread> findByProjectIdOrderByStartDayDescIdDesc(Long projectId);

    /**
     * Threads of a project in a given status, newest first.
     *
     * @param projectId project id
     * @param status status
     * @return threads
     */
    List<NarrativeThread> findByProjectIdAndStatusOrderByStartDayDescIdDesc(Long projectId, String status);

    /**
     * Count of threads in a status.
     *
     * @param projectId project id
     * @param status status
     * @return count
     */
    long countByProjectIdAndStatus(Long projectId, String status);

    /**
     * Lookup by identity, used to keep selection idempotent on repeated ticks.
     *
     * @param projectId project id
     * @param startDay start day
     * @param title title
     * @return thread if it already exists
     */
    Optional<NarrativeThread> findFirstByProjectIdAndStartDayAndTitle(Long projectId, Long startDay, String title);

    /**
     * Threads whose target day is at or before the given day (overdue hooks).
     *
     * @param projectId project id
     * @param targetDay day
     * @param statuses statuses to include
     * @return threads
     */
    List<NarrativeThread> findByProjectIdAndTargetDayLessThanEqualAndStatusIn(
            Long projectId, Long targetDay, Collection<String> statuses);
}
