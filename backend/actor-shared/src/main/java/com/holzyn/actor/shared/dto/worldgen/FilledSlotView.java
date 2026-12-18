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
 * A relation slot that already received a person, with the person's id.
 *
 * <p>The pending projection answers "who is still missing"; this one answers "who arrived, and
 * what were they supposed to be". The consistency pass needs the second question because a filled
 * slot is a promise: the person exists, so an edge between them and the anchor has to exist too,
 * and the code recorded here is the only place that still knows which relation that edge carries
 * once the wording has been written into the relation table as plain text.</p>
 *
 * <p>Names are deliberately absent: the caller already loads every character of the project to
 * check ages and endpoints, so carrying two more strings would only duplicate that lookup.</p>
 *
 * @param seedId slot id
 *
 * @param anchorCharacterId cast member the person belongs to
 *
 * @param relationCode canonical code the slot was created for
 *
 * @param displayRole wording the world uses for that relation, may be null
 *
 * @param characterId character that fills the slot
 */
public record FilledSlotView(
        long seedId,
        long anchorCharacterId,
        String relationCode,
        String displayRole,
        long characterId
) {
}
