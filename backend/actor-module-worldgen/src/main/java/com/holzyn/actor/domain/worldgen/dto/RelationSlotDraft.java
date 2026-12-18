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

package com.holzyn.actor.domain.worldgen.dto;

/**
 * One slot about to be stored, with the anchor already resolved to a character id.
 *
 * <p>The web is authored with names, so the writer resolves each anchor before reaching this
 * record; keeping names out of the storage shape means a later rename cannot silently re-point a
 * slot at a different person.</p>
 *
 * @param anchorCharacterId cast member missing this person
 *
 * @param relationCode      canonical relation code
 *
 * @param slotIndex         ordinal of this code under the same anchor
 *
 * @param required          true when the world requires the slot to be filled
 *
 * @param displayRole       relation word in the world language
 *
 * @param hintGender       preferred gender, may be null
 *
 * @param ageMin            lower bound of the derived age band
 *
 * @param ageMax            upper bound of the derived age band
 *
 * @param hintOccupation    occupation hint, may be null
 *
 * @param hintAffiliation   affiliation hint, may be null
 *
 * @param hintLocation      location hint, may be null
 *
 * @param note              one sentence on who this person is to the anchor
 *
 * @param cohabit           true when the person shares the anchor's dwelling
 */
public record RelationSlotDraft(
        long anchorCharacterId,
        String relationCode,
        int slotIndex,
        boolean required,
        String displayRole,
        String hintGender,
        int ageMin,
        int ageMax,
        String hintOccupation,
        String hintAffiliation,
        String hintLocation,
        String note,
        boolean cohabit
) {
}
