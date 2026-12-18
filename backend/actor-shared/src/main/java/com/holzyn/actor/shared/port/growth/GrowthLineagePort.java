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

package com.holzyn.actor.shared.port.growth;

import com.holzyn.actor.shared.dto.growth.FamilyGenesisView;
import com.holzyn.actor.shared.dto.growth.LineageEdgeView;

import java.util.List;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * Lineage read side plus the opening archive pass (P96).
 *
 * Provided by growth, the only writer of {@code actor_growth_lineage}. Consumed by the relation topology of
 * npc, which needs parent and marriage edges to compute connected components and surname families.
 *
 * Only the whole project is exposed. A component query cannot be answered from a per-character view: with
 * edges A-B and B-C, asking about A alone loses C. The provider reads everything for the project once and the
 * consumer unions it, which is the standing ruling that filtering belongs to the consumer.
 */
@FrozenApi(since = "1.2.0", owner = "growth", status = FrozenApi.Status.DRAFT,
        note = "P96；B7 为 npc 的关系拓扑收口，替代直接注入 ActorGrowthLineageRepository")
public interface GrowthLineagePort {

    /**
     * All lineage edges of one project, ordered by id.
     *
     * @param projectId project id
     *
     * @return lineage edges, empty when there are none, never null
     */
    List<LineageEdgeView> edgesOfProject(long projectId);

    /**
     * Opening archive pass: completes gender, age, stage and birth second, then files one genome per
     * character.
     *
     * No marriage or parent edge is written. In a newly created world every kinship edge comes from the
     * relation web and from the resident fill step, and the relation step then validates the caps those edges
     * must respect. A surname-clustering pass would run after that validation and re-add the edges it had just
     * removed, so the initialisation step is archiving only.
     *
     * The AI pass inside accepts a null {@code userId}: startup paths have no login, and null means "no model
     * call, programmatic only", the same rule the backfill runner uses.
     *
     * No transaction is opened here. The pass may call the model, so the provider keeps AI outside any
     * transaction (row locks across a model round trip time out and the paid answer is lost).
     *
     * @param userId owner of the AI usage, may be null
     *
     * @param projectId project id
     *
     * @param gameSecond current world second, null lets the provider read the clock
     *
     * @return counters; {@link FamilyGenesisView#EMPTY} when the provider is not assembled or has no characters
     */
    FamilyGenesisView ensureFamilyArchive(Long userId, long projectId, Long gameSecond);
}
