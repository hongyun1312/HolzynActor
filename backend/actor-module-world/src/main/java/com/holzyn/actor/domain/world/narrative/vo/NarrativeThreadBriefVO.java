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

/**
 * Brief thread row used by the home page and the thread list header.
 *
 * @param id thread id
 * @param title line title
 * @param status thread status
 * @param origin where the line came from
 * @param dueDay expected payoff day, null when open-ended
 * @param main true for today's main line
 */
public record NarrativeThreadBriefVO(
        Long id,
        String title,
        String status,
        String origin,
        Long dueDay,
        boolean main
) {
}
