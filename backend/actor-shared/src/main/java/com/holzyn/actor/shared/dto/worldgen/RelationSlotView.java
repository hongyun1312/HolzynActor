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
 * One person still missing from a core cast member's relation web.
 *
 * <p>A slot is a demand, not a person: it says who is missing, what the world calls them, and the
 * band their age has to fall in. The resident generator reads it, invents someone inside those
 * bounds, and reports the name back; the slot then stops being pending.</p>
 *
 * <p>The age band is derived by the provider from the relation code and the anchor's age, never by
 * the model, because a model asked for an age will happily produce a 20-year-old teacher of a
 * 45-year-old. {@code anchorAge} is carried so the consumer can phrase the request ("her mother,
 * in her sixties") without a second query per slot.</p>
 *
 * @param seedId slot id, used to report back which demand was satisfied
 *
 * @param anchorName name of the cast member this person belongs to
 *
 * @param anchorAge age of that cast member
 *
 * @param anchorGender gender of that cast member, may be null when the world has none
 *
 * @param relationCode canonical relation code the new person will hold
 *
 * @param displayRole what the world calls this relation, in the world language
 *
 * @param hintGender preferred gender for the new person, may be null
 *
 * @param ageMin lower bound of the age band, inclusive; null when the provider stored no band
 *
 * @param ageMax upper bound of the age band, inclusive; null when the provider stored no band
 *
 * @param hintOccupation occupation hint, may be null
 *
 * @param hintAffiliation affiliation hint, may be null
 *
 * @param hintLocation location hint, may be null
 *
 * @param note one sentence on who this person is to the anchor
 *
 * @param cohabit true when this person is meant to share the anchor's dwelling
 */
public record RelationSlotView(
        long seedId,
        String anchorName,
        Integer anchorAge,
        String anchorGender,
        String relationCode,
        String displayRole,
        String hintGender,
        Integer ageMin,
        Integer ageMax,
        String hintOccupation,
        String hintAffiliation,
        String hintLocation,
        String note,
        boolean cohabit
) {
}
