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

/**
 * Partial write of the need columns of one character state row, the payload of
 * `NpcStatePort#applyNeeds`.
 *
 * These five columns are inputs: short-lived 0-100 gauges rewritten by the stage machine,
 * infant care and birth. They are written together so no reader observes a half-updated
 * set (hungry but fully rested). Emotion PAD, mask snapshots, pregnancy and stage code have
 * their own write semantics and are deliberately absent: packing a whole row into one patch
 * is the erase-style update this codebase forbids.
 *
 * Mood is intentionally not a component. Mood is derived from these gauges plus emotion by
 * `NpcStateService#deriveMood`; letting a caller supply it created a second rule for the
 * same column and left mood disagreeing with the needs that produced it. Callers push
 * inputs, the state service owns outputs.
 *
 * A null component means "leave this column alone", which is not the same as "follow the
 * default". Implementations must not fill nulls with defaults.
 *
 * @param hunger hunger 0-100 (null = untouched)
 *
 * @param thirst thirst 0-100 (null = untouched)
 *
 * @param energy energy 0-100 (null = untouched)
 *
 * @param bladder bladder 0-100 (null = untouched)
 *
 * @param health health 0-100 (null = untouched)
 */
public record NpcNeedDraft(
        Integer hunger,
        Integer thirst,
        Integer energy,
        Integer bladder,
        Integer health
) {
}
