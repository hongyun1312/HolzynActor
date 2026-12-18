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
 * One day of narrative health, mirrored from {@code sct.narrative_health}.
 *
 * @param gameDay the day
 * @param threads lines that carried a beat
 * @param beats beats recorded
 * @param closedThreads lines that paid off
 * @param goalsClosed goals finished
 * @param hooks lines still open at the end of the day
 * @param relationShare share of relation events
 * @param templateShare share of repeated-title events
 * @param causalityRate share of events with a cause
 * @param storySource ai / template / none
 */
public record NarrativeHealthVO(
        Long gameDay,
        Integer threads,
        Integer beats,
        Integer closedThreads,
        Integer goalsClosed,
        Integer hooks,
        Double relationShare,
        Double templateShare,
        Double causalityRate,
        String storySource
) {
}
