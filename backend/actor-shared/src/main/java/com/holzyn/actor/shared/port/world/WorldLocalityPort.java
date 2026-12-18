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

package com.holzyn.actor.shared.port.world;

import com.holzyn.actor.shared.contract.FrozenApi;


/**
 * Section 2F (where you are) rendering port, / P53.
 *
 * Who provides: the world plugin, which turns entity state plus macro events into one readable
 * passage. Who consumes: agent, for context section 2F and for the one-line fast-decision form.
 *
 * Why the port returns laid-out text rather than entity lists: the whole value is the curating -
 * one event touching both a place row and a person row is stated once, "around you" keeps at most
 * two items, changes older than a day are left to the chronicle, and a line over budget is dropped
 * whole instead of cut mid-sentence. Those rules are semantics of the world state tables, so only
 * world can honour them; handing lists to callers would duplicate the rules and the copies drift.
 *
 * Why character facts are passed in: the profile table belongs to the npc domain, so world should
 * not read it just to render text. The caller already holds the row and passes place name,
 * character id and character name.
 *
 * Fail-open: implementations swallow failures and return an empty string, because context
 * enrichment must never block a decision tick. Read only, no transaction.
 */
@FrozenApi(since = "1.2.0", owner = "world", status = FrozenApi.Status.DRAFT,
        note = "P53; locality section rendering (entity state + macro events, curated)")
public interface WorldLocalityPort {

    /**
     * Section 2F header. Callers check {@code situation.contains(header)} to avoid injecting the
     * section twice, so the string lives here: two copies would drift and the dedupe would fail
     * silently.
     */
    String SEGMENT_HEADER = "【Where you are】";

    /**
     * Multi-line section: here and now, what just changed, what is moving nearby, town-wide news.
     * A null location name means no place perspective; a null or non-positive gameSecond renders
     * the static form only; a non-positive budget takes the implementation default. Never null.
     */
    String localitySegment(long projectId, String locationName, Long selfCharacterId,
                           String selfName, Long gameSecond, int budgetChars);

    /**
     * One-line form for the fast decision path, about 80 characters at most: the place's latest
     * change, else the newest macro event of importance 3 or above. Empty when nothing changed.
     */
    String localityHint(long projectId, String locationName, Long selfCharacterId,
                        String selfName, Long gameSecond);
}
