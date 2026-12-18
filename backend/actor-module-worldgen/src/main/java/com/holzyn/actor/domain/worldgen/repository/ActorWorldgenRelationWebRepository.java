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

import com.holzyn.actor.domain.worldgen.entity.ActorWorldgenRelationWeb;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

/**
 * Repository of the per-project relation web ({@code sct.worldgen_relation_web}).
 *
 * <p>Only one lookup exists because the table holds one row per world; a second finder would be a
 * second way to answer "which web does this world have".</p>
 */
public interface ActorWorldgenRelationWebRepository extends JpaRepository<ActorWorldgenRelationWeb, Long> {

    /**
     * Finds the web of a project.
     *
     * @param projectId project id
     *
     * @return the web row, empty when the world never designed one
     */
    Optional<ActorWorldgenRelationWeb> findByProjectId(Long projectId);
}
