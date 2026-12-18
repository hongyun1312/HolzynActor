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

import java.util.List;

/**
 * The whole relation web of one world: the edges among the core cast and the open slots.
 *
 * <p>The two halves are returned together because every consumer that needs one of them needs the
 * other in the same breath — the fill step reads the slots, the consistency step reads both, and
 * splitting them into two calls would let one of them observe a half-written web.</p>
 *
 * <p>An absent web is an empty view rather than null: "this world never designed a web" and "the
 * web has no edges" lead to the same code path, and a null would push a branch into every caller.
 * {@code castEdges} lists only edges between cast members; anything involving an attached person is
 * expressed by a slot until that person exists.</p>
 *
 * @param castEdges edges among core cast members
 *
 * @param slots every slot of the web, pending or already filled
 */
public record RelationWebView(
        List<RelationEdgeView> castEdges,
        List<RelationSlotView> slots
) {

    /** The empty web: no edges, no slots. */
    public static final RelationWebView EMPTY = new RelationWebView(List.of(), List.of());
}
