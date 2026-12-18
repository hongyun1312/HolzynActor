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
 * What the home page needs to show "what happened today".
 *
 * <p>{@code storyDay} is separate from {@code day} on purpose: the current day has not happened
 * yet at the moment the user opens the page, so the story always belongs to the day that just
 * ended. Hiding that difference would make the card look like a prediction.</p>
 *
 * @param day current game day (0-based)
 * @param storyDay the day the story describes (null when nothing was written yet)
 * @param story the day's story (empty when none)
 * @param source ai / template / none
 * @param hooks unresolved lines, most salient first
 * @param threads today's lines (brief)
 */
public record NarrativeTodayVO(
        Long day,
        Long storyDay,
        String story,
        String source,
        List<NarrativeHookVO> hooks,
        List<NarrativeThreadBriefVO> threads
) {
}
