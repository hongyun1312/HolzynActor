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

package com.holzyn.actor.domain.worldgen.repository;

import com.holzyn.actor.domain.worldgen.entity.ActorWorldgenRelationSeed;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/**
 * Repository of the relation-web slots ({@code sct.relation_seed}).
 *
 * <p>Every finder is scoped by project because the table is shared by every world in the same
 * database file; a finder without the project id would leak one world's pending slots into another
 * world's resident generation.</p>
 */
public interface ActorWorldgenRelationSeedRepository extends JpaRepository<ActorWorldgenRelationSeed, Long> {

    /**
     * Lists the slots of a project in fill order: required first, then creation order.
     *
     * @param projectId project id
     *
     * @return slots, never null
     */
    List<ActorWorldgenRelationSeed> findByProjectIdOrderByRequiredFlagDescIdAsc(Long projectId);

    /**
     * Lists a project's slots in one state, in fill order.
     *
     * @param projectId project id
     *
     * @param status    slot status
     *
     * @return matching slots, never null
     */
    List<ActorWorldgenRelationSeed> findByProjectIdAndStatusOrderByRequiredFlagDescIdAsc(
            Long projectId, String status);

    /**
     * Looks a slot up by identity, scoped to its project.
     *
     * @param id        slot id
     *
     * @param projectId project id
     *
     * @return the slot, empty when it does not belong to that project
     */
    Optional<ActorWorldgenRelationSeed> findByIdAndProjectId(Long id, Long projectId);
}
