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

import com.holzyn.actor.domain.world.narrative.entity.NarrativeHealthRow;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * Per-day narrative metrics store.
 */
@Repository
public interface NarrativeHealthRepository extends JpaRepository<NarrativeHealthRow, Long> {

    /**
     * One day's row (unique by project and day).
     *
     * @param projectId project id
     * @param gameDay day
     * @return row if present
     */
    Optional<NarrativeHealthRow> findFirstByProjectIdAndGameDay(Long projectId, Long gameDay);

    /**
     * Rows of a day range, oldest first.
     *
     * @param projectId project id
     * @param fromDay first day (inclusive)
     * @param toDay last day (inclusive)
     * @return rows
     */
    List<NarrativeHealthRow> findByProjectIdAndGameDayBetweenOrderByGameDayAsc(
            Long projectId, Long fromDay, Long toDay);

    /**
     * Latest rows of a project, newest first.
     *
     * @param projectId project id
     * @return rows (at most ten)
     */
    List<NarrativeHealthRow> findTop10ByProjectIdOrderByGameDayDesc(Long projectId);
}
