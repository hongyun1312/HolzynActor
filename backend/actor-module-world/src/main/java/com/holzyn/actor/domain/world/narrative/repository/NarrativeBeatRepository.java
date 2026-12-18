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

import com.holzyn.actor.domain.world.narrative.entity.NarrativeBeat;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Narrative beat store.
 *
 * <p>The unique key (project, day, thread) is what makes the day-boundary tick idempotent;
 * all reads below are sized for that same tick (one project, one or two days).</p>
 */
@Repository
public interface NarrativeBeatRepository extends JpaRepository<NarrativeBeat, Long> {

    /**
     * The newest beat of a thread.
     *
     * @param projectId project id
     * @param threadId thread id
     * @return beat if any
     */
    Optional<NarrativeBeat> findFirstByProjectIdAndThreadIdOrderByGameDayDescIdDesc(Long projectId, Long threadId);

    /**
     * One thread's beats for one day (at most one by the unique constraint).
     *
     * @param projectId project id
     * @param gameDay day
     * @param threadId thread id
     * @return beat if any
     */
    Optional<NarrativeBeat> findFirstByProjectIdAndGameDayAndThreadId(Long projectId, Long gameDay, Long threadId);

    /**
     * All beats of a day, oldest thread first.
     *
     * @param projectId project id
     * @param gameDay day
     * @return beats
     */
    List<NarrativeBeat> findByProjectIdAndGameDayOrderByIdAsc(Long projectId, Long gameDay);

    /**
     * A thread's history, oldest first.
     *
     * @param projectId project id
     * @param threadId thread id
     * @return beats
     */
    List<NarrativeBeat> findByProjectIdAndThreadIdOrderByGameDayAscIdAsc(Long projectId, Long threadId);

    /**
     * Beats still waiting for evidence on the given day.
     *
     * @param projectId project id
     * @param gameDay day
     * @param statuses statuses to include
     * @return beats
     */
    List<NarrativeBeat> findByProjectIdAndGameDayAndStatusIn(Long projectId, Long gameDay, Collection<String> statuses);

    /**
     * Count of beats recorded for a day.
     *
     * @param projectId project id
     * @param gameDay day
     * @return count
     */
    long countByProjectIdAndGameDay(Long projectId, Long gameDay);

    /**
     * Count of beats in a status for a day (landed beats measure whether the plan landed).
     *
     * @param projectId project id
     * @param gameDay day
     * @param status status
     * @return count
     */
    long countByProjectIdAndGameDayAndStatus(Long projectId, Long gameDay, String status);
}
