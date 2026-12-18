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

package com.holzyn.actor.shared.port.character;

import com.holzyn.actor.shared.contract.FrozenApi;
import com.holzyn.actor.shared.dto.character.FieldDictSummary;
import com.holzyn.actor.shared.dto.character.OrdinaryNpcDraft;
import com.holzyn.actor.shared.dto.character.RelationConsistencySummary;
import com.holzyn.actor.shared.dto.character.RelationGenerationSummary;

import java.util.List;

/**
 * Seeding of the NPC population at world creation: field dictionary, resident drafts, resident
 * rows, and the relation topology.
 *
 * All four steps run once per world, inside one sequential initialization loop, and no other caller
 * needs any of them. Split per step they became four contracts and four injection points for a
 * single flow, which is how one boundary crossing gets mistaken for four capabilities.
 *
 * Draft and save stay separate for residents because the caller owns the ordering rule ("no drafts
 * means save nothing") and streams per-draft progress to the console. Relations are generated and
 * saved in one call on purpose: the intermediate draft list has no reader on the other side of the
 * boundary, and handing it out would invite a caller to pick rows before saving.
 *
 * Every method is best-effort at world creation: the caller isolates failures per step so that a
 * failed seeding step never blocks the world from opening.
 */
@FrozenApi(since = "1.2.0", owner = "npc", status = FrozenApi.Status.DRAFT,
        note = "P02 + P05 provisioning faces; one contract for the whole world-init seeding flow")
public interface NpcProvisionPort {

    /**
     * Whether the project already has a usable field dictionary (both {@code race} and
     * {@code affiliation} non-empty).
     *
     * @param projectId project id
     * @return true when the dictionary can be reused instead of regenerated
     */
    boolean hasFieldDict(long projectId);

    /**
     * Generates the field dictionary from the world setting and saves it immediately.
     *
     * @param projectId project id
     * @return counts and the primary/secondary classification, for the workflow log
     */
    FieldDictSummary generateAndSaveFieldDict(long projectId);

    /**
     * Generates resident drafts in batches, without saving them.
     *
     * @param projectId project id
     * @param count     target count (the provider batches on its own)
     * @param listener  per-draft callback ({@code null} when no progress is needed)
     * @return cleaned drafts, possibly fewer than {@code count}, never {@code null}
     */
    List<OrdinaryNpcDraft> generateDrafts(long projectId, int count, ProgressListener listener);

    /**
     * Saves resident drafts; idempotent per project and name.
     *
     * @param projectId project id
     * @param drafts    drafts ({@code null} or empty returns 0)
     * @return number of rows actually inserted
     */
    int saveDrafts(long projectId, List<OrdinaryNpcDraft> drafts);

    /**
     * Lets the model infer relations between the project's characters and saves them.
     *
     * When {@code rebuild} is true the project's relations are cleared first (the user asked for a
     * full rebuild); otherwise rows are appended and duplicates are dropped by the provider.
     *
     * @param projectId project id
     * @param rebuild   true to clear and rewrite, false to append
     * @return inferred and inserted counts
     */
    RelationGenerationSummary generateProjectRelations(long projectId, boolean rebuild);

    /**
     * Makes the relation topology of a designed world agree with its relation web and its catalog.
     *
     * <p>The pass writes the cast-to-cast edges the web designed, then checks the whole topology
     * against the rules the web was authored under: both endpoints exist, no self-loop, no duplicate
     * row, no more people under one code than the catalog allows, ages that the code can support, at
     * most one sibling pair and one collateral pair among the core cast, and every person the world
     * asked for actually reachable by an edge. What can be corrected is corrected; what cannot is
     * reported and left in place, because a world that opens with one odd relation beats a world
     * that refuses to open.</p>
     *
     * <p>A world that never designed a web returns {@link RelationConsistencySummary#NONE} and
     * nothing is written: those worlds keep whatever relations they already have. A pass that fails
     * after the web was found still reports itself as designed, with the failure as its one
     * violation, so a transient error can never make the caller replace the design with inferred
     * relations.</p>
     *
     * <p>No transaction covers the whole pass. Each write is its own short unit, and the caller is
     * the sequential world-initialization loop, which must be able to retry this step on its own.</p>
     *
     * @param projectId project id
     * @return what was designed, written, corrected and left, never null
     */
    RelationConsistencySummary reconcileRelations(long projectId);

    /**
     * Progress callback for one draft batch.
     *
     * Only {@link #onDraft} is abstract: the per-draft row is what the caller must consume, while
     * the start and end lines are optional log entries, and empty defaults are harder to get wrong
     * than three mandatory empty bodies. The provider calls back serially within a batch and must
     * swallow any exception it gets, so a failed progress push cannot abort resident generation.
     *
     * It is part of the contract rather than a standalone port, because the only reason it exists
     * is being the third argument of {@link #generateDrafts}; a separate top-level type would count
     * as a capability nobody can implement on its own.
     */
    @FunctionalInterface
    @FrozenApi(since = "1.2.0", owner = "npc", status = FrozenApi.Status.DRAFT,
            note = "callback shape of NpcProvisionPort#generateDrafts")
    interface ProgressListener {

        /**
         * Called once per generated resident.
         *
         * @param draft cleaned draft
         * @param index running ordinal, starting at 1
         */
        void onDraft(OrdinaryNpcDraft draft, int index);

        /**
         * Called before generation starts.
         *
         * @param total     target count
         * @param batchSize drafts per batch
         */
        default void onStart(int total, int batchSize) {
        }

        /**
         * Called after the last batch.
         *
         * @param total         target count
         * @param generated     drafts actually produced
         * @param failedBatches number of failed batches
         */
        default void onDone(int total, int generated, int failedBatches) {
        }
    }
}
