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

package com.holzyn.actor.domain.agent.runtime;

import com.holzyn.actor.domain.agent.runtime.entity.ActorDecisionLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

/**
 * Decision ledger repository (actor_decision_log, P0-03 measurement base).
 *
 * <p>One row per decision point, so "the three sources add up to the day's decision points" stays
 * checkable. Counts are exposed both per game day and per game second; the second form exists
 * because a tick window is re-derived after it closes (see DecisionLedgerService).</p>
 */
public interface ActorDecisionLogRepository extends JpaRepository<ActorDecisionLog, Long> {

    /**
     * Decision counts per source for one game day.
     *
     * @param projectId project id
     *
     * @param gameDay game day counted from the epoch
     *
     * @return projection rows [decision_source, count]
     */
    @Query("select d.decisionSource as source, count(d) as cnt from ActorDecisionLog d "
            + "where d.projectId = :projectId and d.gameDay = :gameDay group by d.decisionSource")
    List<SourceCount> countBySource(@Param("projectId") Long projectId, @Param("gameDay") Long gameDay);

    /**
     * Decision counts per source inside a game second window.
     *
     * @param projectId project id
     *
     * @param fromSecond window lower bound (inclusive)
     *
     * @param toSecond window upper bound (exclusive)
     *
     * @return projection rows [decision_source, count]
     */
    @Query("select d.decisionSource as source, count(d) as cnt from ActorDecisionLog d "
            + "where d.projectId = :projectId and d.gameSecond >= :fromSecond and d.gameSecond < :toSecond "
            + "group by d.decisionSource")
    List<SourceCount> countBySourceBetween(@Param("projectId") Long projectId,
                                           @Param("fromSecond") Long fromSecond,
                                           @Param("toSecond") Long toSecond);

    /**
     * Counts per game second and source over a span.
     *
     * <p>One query covers every window that still receives late rows: a decision writes its ledger
     * row minutes after its tick closed, so re-deriving window by window would cost one query per
     * window. The caller buckets the rows into windows.</p>
     *
     * @param projectId project id
     *
     * @param fromSecond span lower bound (inclusive)
     *
     * @param toSecond span upper bound (exclusive)
     *
     * @return projection rows [game_second, decision_source, count]
     */
    @Query("select d.gameSecond as gameSecond, d.decisionSource as source, count(d) as cnt "
            + "from ActorDecisionLog d where d.projectId = :projectId "
            + "and d.gameSecond >= :fromSecond and d.gameSecond < :toSecond "
            + "group by d.gameSecond, d.decisionSource")
    List<SecondSourceCount> countBySecondAndSource(@Param("projectId") Long projectId,
                                                   @Param("fromSecond") Long fromSecond,
                                                   @Param("toSecond") Long toSecond);

    /**
     * Total decision points of one game day.
     *
     * @param projectId project id
     *
     * @param gameDay game day counted from the epoch
     *
     * @return decision point count
     */
    long countByProjectIdAndGameDay(Long projectId, Long gameDay);

    /**
     * Decision ledger of one game day, oldest first.
     *
     * @param projectId project id
     *
     * @param gameDay game day counted from the epoch
     *
     * @return ledger rows
     */
    List<ActorDecisionLog> findByProjectIdAndGameDayOrderByIdAsc(Long projectId, Long gameDay);

    /** Source count projection (source = DecisionSource name, cnt = number of rows). */
    interface SourceCount {
        /** Decision source name (DECISION_SOURCE column). */
        String getSource();

        /** Row count. */
        Long getCnt();
    }

    /** Per-second source count projection, used to re-derive tick windows after they close. */
    interface SecondSourceCount {
        /** Game second the decision was perceived at. */
        Long getGameSecond();

        /** Decision source name (DECISION_SOURCE column). */
        String getSource();

        /** Row count. */
        Long getCnt();
    }
}
