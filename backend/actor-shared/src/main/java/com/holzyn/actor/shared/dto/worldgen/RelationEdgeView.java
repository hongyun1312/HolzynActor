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

package com.holzyn.actor.shared.dto.worldgen;

/**
 * One relation edge between two named members of the core cast.
 *
 * <p>Endpoints are names rather than ids on purpose: the edge is authored before the cast rows
 * exist (the roster is generated and persisted in the same workflow step), so the name is the only
 * stable handle at design time. Whoever writes the edge resolves the names against the project's
 * characters, which also means a stale name degrades to "edge not written" instead of pointing at
 * a recycled row id.</p>
 *
 * <p>{@code displayLabel} is the wording the player will read, in the world language. It is
 * optional because the code already carries the meaning; the column it ends up in is display text,
 * so a caller that knows the language should always send it.</p>
 *
 * @param fromName first endpoint, as the cast roster names it
 *
 * @param toName second endpoint, as the cast roster names it
 *
 * @param relationCode one of the canonical codes
 *
 * @param displayLabel wording in the world language, may be null
 *
 * @param note one sentence explaining the relation as the world tells it
 *
 * @param cohabit true when the two are meant to share one dwelling; false by default
 */
public record RelationEdgeView(
        String fromName,
        String toName,
        String relationCode,
        String displayLabel,
        String note,
        boolean cohabit
) {

    /**
     * Convenience shape without a world-language label.
     *
     * @param fromName first endpoint name
     *
     * @param toName second endpoint name
     *
     * @param relationCode canonical relation code
     *
     * @param note relation sentence
     *
     * @param cohabit true when the pair shares a dwelling
     */
    public RelationEdgeView(String fromName, String toName, String relationCode, String note, boolean cohabit) {
        this(fromName, toName, relationCode, null, note, cohabit);
    }
}
