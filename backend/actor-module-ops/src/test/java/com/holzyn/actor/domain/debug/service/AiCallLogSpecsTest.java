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

package com.holzyn.actor.domain.debug.service;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Date bounds of the shared AI call log filter.
 *
 * The end bound is the interesting half: it must cover the whole day, otherwise rows written
 * after midnight-shaped boundaries disappear from a same-day query. That behaviour lived in two
 * private copies before the filter was unified, so it is pinned here once.
 */
class AiCallLogSpecsTest {

    @Test
    void startOfDayIsMidnightOfThatDate() {
        LocalDateTime start = AiCallLogSpecs.parseDateStart("2026-12-07");
        assertNotNull(start);
        assertEquals(LocalDateTime.of(2026, 12, 7, 0, 0), start);
    }

    @Test
    void endOfDayCoversTheWholeDay() {
        LocalDateTime end = AiCallLogSpecs.parseDateEnd("2026-12-07");
        assertNotNull(end);
        assertEquals(LocalDateTime.of(2026, 12, 8, 0, 0).minusNanos(1), end);
    }

    @Test
    void blankOrNullBoundsAreUnbounded() {
        assertNull(AiCallLogSpecs.parseDateStart(null));
        assertNull(AiCallLogSpecs.parseDateStart("  "));
        assertNull(AiCallLogSpecs.parseDateEnd(null));
        assertNull(AiCallLogSpecs.parseDateEnd(""));
    }

    @Test
    void unparsableBoundsAreIgnoredInsteadOfFailingTheQuery() {
        assertNull(AiCallLogSpecs.parseDateStart("2026/12/07"));
        assertNull(AiCallLogSpecs.parseDateEnd("yesterday"));
    }

    @Test
    void surroundingWhitespaceIsTolerated() {
        assertEquals(LocalDateTime.of(2026, 1, 2, 0, 0), AiCallLogSpecs.parseDateStart(" 2026-01-02 "));
    }

    @Test
    void emptyFilterStillProducesASpecification() {
        assertNotNull(AiCallLogSpecs.filter(null, null, null, null, null, null, null));
        assertNotNull(AiCallLogSpecs.filter(1L, 2L, "npc_emotion_eval", "success", "kw",
                "2026-12-01", "2026-12-07"));
    }
}
