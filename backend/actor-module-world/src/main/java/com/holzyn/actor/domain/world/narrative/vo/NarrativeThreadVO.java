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
 * One line with its beats, used by the thread list and the timeline grouping.
 *
 * @param id thread id
 * @param title line title
 * @param premise what is going on
 * @param stakes what is at risk
 * @param status thread status
 * @param origin where the line came from
 * @param startDay first day of the line
 * @param dueDay expected payoff day
 * @param main true for today's main line
 * @param salience selection score
 * @param beats beats, oldest first
 */
public record NarrativeThreadVO(
        Long id,
        String title,
        String premise,
        String stakes,
        String status,
        String origin,
        Long startDay,
        Long dueDay,
        boolean main,
        Double salience,
        List<NarrativeBeatVO> beats
) {
}
