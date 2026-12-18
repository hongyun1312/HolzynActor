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

package com.holzyn.actor.shared.port.agent;

import com.holzyn.actor.shared.contract.FrozenApi;
import com.holzyn.actor.shared.dto.agent.StimulusLogView;

import java.util.List;

/**
 * Read-only perception view of one character: the snapshot it currently holds plus the stimulus
 * stream it received.
 *
 * Both halves answer the same debugging question -- what reached this NPC, and what did it make of
 * it -- and both are read-only, so observing an NPC cannot change the world being observed. The
 * decision path uses {@code PerceptionTextPort} instead: that one publishes a sandbox thought
 * bubble, which is exactly why it must stay out of every read-only caller.
 *
 * The snapshot travels as JSON because its shape is prompt input (nested event and relation lists
 * that move with prompt design). The stimulus stream is a flat projection of an in-process ring
 * buffer that never reaches the database, so it is a plain list of records.
 */
@FrozenApi(since = "1.3.0", owner = "agent", status = FrozenApi.Status.DRAFT,
        note = "P140 + P141; ops hologram perception and stimulus blocks, read-only, no sandbox side effect")
public interface PerceptionSnapshotPort {

    /**
     * Snapshot of what the character perceives right now (JSON object).
     *
     * @param projectId    project id
     * @param characterRef character reference ({@code npc:{id}})
     * @param gameSecond   game second ({@code null} = current world clock)
     * @return perception view JSON; {@code null} when the project or the reference is invalid
     */
    String perceptionJson(long projectId, String characterRef, Long gameSecond);

    /**
     * Most recent stimuli for the project, newest first, truncated by {@code limit}.
     *
     * The buffer is diagnostics only: it is empty after a restart and must not be read as an audit
     * trail. Callers filter by character themselves; one pass over a small result set is cheaper
     * than a second index maintained for a debug page.
     *
     * @param projectId project id
     * @param limit     maximum rows ({@code <= 0} lets the implementation pick its default)
     * @return stimulus rows, never {@code null}
     */
    List<StimulusLogView> recentStimuli(long projectId, int limit);
}
