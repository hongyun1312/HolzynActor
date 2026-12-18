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

package com.holzyn.actor.domain.world.narrative.vo;

import java.util.List;

/**
 * One day's push on a line, with the evidence it collected.
 *
 * @param id beat id
 * @param gameDay the day
 * @param beatType setup / escalate / turn / payoff
 * @param intent who wants what
 * @param obstacle what is in the way
 * @param turnHint the new fact or cost
 * @param payoffCondition keywords that mark the payoff
 * @param status planned / injected / landed / failed
 * @param eventId world event created for this beat
 * @param evidenceEventIds events that landed on this beat
 */
public record NarrativeBeatVO(
        Long id,
        Long gameDay,
        String beatType,
        String intent,
        String obstacle,
        String turnHint,
        String payoffCondition,
        String status,
        Long eventId,
        List<Long> evidenceEventIds
) {
}
