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

package com.holzyn.actor.shared.dto.character;

import java.util.List;

/**
 * Outcome of one consistency pass over a world's relation topology.
 *
 * <p>Everything the world-initialization console has to say about the relations step is here: how
 * much was designed, how much was written, what had to be corrected, and what is still wrong. The
 * split between {@code written} and {@code removed} matters because both happen in the same pass —
 * the design is applied first, then the catalog rules prune it — and a single net number would hide
 * the pruning entirely.</p>
 *
 * <p>{@code designed} is the branch switch for the caller: a world built without a relation web has
 * nothing to check, and the step then falls back to inferring relations instead of validating
 * them. Reporting it as data rather than asking a second question keeps the step to one call.</p>
 *
 * <p>{@code violations} counts what could not be repaired. They are kept in the world on purpose:
 * a relation that is odd but readable beats a world that refuses to open, and the lines in
 * {@code notes} are what an operator needs to fix it by hand.</p>
 *
 * @param designed true when the world was built from a relation web
 *
 * @param castEdges cast-to-cast edges the web designed
 *
 * @param slots slots the web designed, filled and pending
 *
 * @param written relation rows written or refreshed in this pass, both directions counted
 *
 * @param removed relation rows deleted by the catalog rules
 *
 * @param retyped relation rows whose type was downgraded
 *
 * @param agesAdjusted characters whose age was corrected into their slot band
 *
 * @param rows relation rows left in the project after the pass
 *
 * @param violations issues that remain in the world, one line each in {@code notes}
 *
 * @param notes human-readable issue lines, at most a few dozen
 */
public record RelationConsistencySummary(
        boolean designed,
        int castEdges,
        int slots,
        int written,
        int removed,
        int retyped,
        int agesAdjusted,
        int rows,
        int violations,
        List<String> notes
) {

    /** Result of a pass over a world that never designed a relation web. */
    public static final RelationConsistencySummary NONE =
            new RelationConsistencySummary(false, 0, 0, 0, 0, 0, 0, 0, 0, List.of());

    public RelationConsistencySummary {
        notes = notes == null ? List.of() : List.copyOf(notes);
    }
}
