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

package com.holzyn.actor.domain.world.engine;

import com.holzyn.actor.domain.world.engine.entity.ActorWorldEngineTickStat;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/**
 * Repository for the per-tick engine budget statistics (P0-03 measurement base).
 *
 * <p>Owns the persistent form of "how much AI budget this tick spent", which used to live only in
 * the in-memory BudgetGuard and was gone at endTick.</p>
 */
public interface ActorWorldEngineTickStatRepository extends JpaRepository<ActorWorldEngineTickStat, Long> {

    /**
     * Most recent N ticks, newest first.
     *
     * @param projectId project id
     *
     * @param pageable page request (takes the first N rows)
     *
     * @return ticks in descending game time
     */
    List<ActorWorldEngineTickStat> findByProjectIdOrderByGameSecondDesc(Long projectId, Pageable pageable);

    /**
     * One tick row by its window end, used to update a window that is re-derived after closing.
     *
     * @param projectId project id
     *
     * @param gameSecond game second the window advanced to
     *
     * @return the newest row of that window, or empty when the window was never recorded
     */
    Optional<ActorWorldEngineTickStat> findTopByProjectIdAndGameSecondOrderByIdDesc(Long projectId,
                                                                                    Long gameSecond);
}
