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

package com.holzyn.actor.shared.port.worldgen;

import com.holzyn.actor.shared.contract.FrozenApi;
import com.holzyn.actor.shared.dto.worldgen.FilledSlotView;
import com.holzyn.actor.shared.dto.worldgen.RelationSlotView;
import com.holzyn.actor.shared.dto.worldgen.RelationWebView;

import java.util.List;

/**
 * Read and settle the relation web a world was designed with.
 *
 * <p>The web itself is authored by the character workflow, so this contract belongs to worldgen.
 * The consumer is the resident generator: it fills the open slots, reports each name back, and the
 * web stops asking for that person. Keeping the two sides apart is what makes the fill step
 * possible at all — before this contract the generator only knew a headcount, so "eight more
 * residents" could not be turned into "this one is old Chen's widowed mother".</p>
 *
 * <p>No existing contract can carry this. {@code WorldGenCastPort} starts and observes generation
 * tasks; {@code NpcProvisionPort} generates and saves residents. Neither owns the web rows, and
 * widening either one would put the web's storage shape into a contract about task lifecycle or
 * about resident seeding.</p>
 *
 * <p>No method opens a transaction: the provider's single save/update carries its own short
 * transaction, and the caller here is a sequential world-initialization loop whose steps must stay
 * individually retryable.</p>
 */
@FrozenApi(since = "1.3.0", owner = "worldgen", status = FrozenApi.Status.DRAFT,
        note = "P49; relation web and attached-character slots, consumed by the resident fill step")
public interface RelationWebPort {

    /**
     * Slots still waiting for a person, required ones first, then in creation order.
     *
     * @param projectId project id
     *
     * @param limit     maximum number of slots to return (zero or negative means no limit)
     *
     * @return pending slots, never null
     */
    List<RelationSlotView> pendingSlots(long projectId, int limit);

    /**
     * Slots that already received a person, in the same order as {@link #pendingSlots}.
     *
     * <p>The two projections are separate because they answer opposite questions and carry
     * different columns: a pending slot needs the age band and the hints to phrase a request, a
     * filled one needs the person's id to check that the edge promised by the slot exists. Returning
     * every slot and letting the caller filter would force the caller to know how a filled slot is
     * marked, which is storage shape, not contract.</p>
     *
     * @param projectId project id
     *
     * @return filled slots, never null
     */
    List<FilledSlotView> filledSlots(long projectId);

    /**
     * The whole web of a project, whether or not every slot has been filled.
     *
     * @param projectId project id
     *
     * @return the web, or an empty view when the world never designed one
     */
    RelationWebView webOf(long projectId);

    /**
     * Writes the cast-to-cast edges of the web into the relation table, idempotently.
     *
     * <p>This is the step that turns a design into data the simulation can read. It runs after the
     * web exists and before anything derives lineage or cohabitation from relations, and it may be
     * repeated: an edge that already exists is refreshed, not duplicated.</p>
     *
     * @param projectId project id
     *
     * @return number of rows written, counting both directions of a symmetric edge
     */
    int applyCastEdges(long projectId);

    /**
     * Marks a slot as satisfied by a generated resident.
     *
     * <p>The name is resolved inside the project. An unknown or foreign name leaves the slot
     * pending instead of failing the batch: a partially generated resident list is normal at world
     * creation, and the next batch can still fill that slot.</p>
     *
     * @param projectId     project id
     *
     * @param seedId        slot id
     *
     * @param characterName name of the resident that fills it
     */
    void markFilled(long projectId, long seedId, String characterName);

    /**
     * Drops a slot that will not be filled.
     *
     * <p>Used when the world design no longer wants that person, not when generation merely failed;
     * a failed generation must leave the slot pending, otherwise the demand silently disappears from
     * the world.</p>
     *
     * @param projectId project id
     *
     * @param seedId    slot id
     */
    void markSkipped(long projectId, long seedId);
}
