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

package com.holzyn.actor.domain.project.service;

import com.holzyn.actor.shared.i18n.RequestLanguage;
import com.holzyn.actor.shared.view.ContentLanguage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verdict of the places step when the extraction itself failed.
 *
 * <p>An invalid JSON answer from the model used to be caught, degraded to an empty list and reported
 * as "generated 0 places", which looked exactly like a world that genuinely has no places. The step is
 * required, so a failed extraction has to fail the step and say why.</p>
 */
class WorldInitLocationsStepTest {

    @AfterEach
    void clear() {
        RequestLanguage.clear();
    }

    @Test
    @DisplayName("A failed extraction fails the step even when older places still exist")
    void failedExtractionIsNotSuccess() {
        WorldInitService.StepOutcome outcome = WorldInitService.describeLocationsStep(
                WorldInitService.locationsExtracted(0, "Unexpected character ('\"')"), true);

        assertFalse(outcome.ok(), "a broken run must not look healthy because old data exists");
        assertTrue(outcome.message().contains("失败"), outcome.message());
        assertTrue(outcome.message().contains("Unexpected character"), outcome.message());
    }

    @Test
    @DisplayName("A valid empty answer is not a failure: the world simply has no places yet")
    void emptyButValidAnswerKeepsExistingVerdict() {
        WorldInitService.StepOutcome withoutExisting = WorldInitService.describeLocationsStep(
                WorldInitService.locationsExtracted(0, null), false);
        WorldInitService.StepOutcome withExisting = WorldInitService.describeLocationsStep(
                WorldInitService.locationsExtracted(0, null), true);

        assertFalse(withoutExisting.ok());
        assertTrue(withExisting.ok(), "places from an earlier run still satisfy the step");
    }

    @Test
    @DisplayName("Extracted places report success and their count")
    void placesReportSuccess() {
        WorldInitService.StepOutcome outcome = WorldInitService.describeLocationsStep(
                WorldInitService.locationsExtracted(9, null), false);

        assertTrue(outcome.ok());
        assertTrue(outcome.message().contains("9"), outcome.message());
    }

    @Test
    @DisplayName("English world gets the English verdict")
    void englishVerdict() {
        try (RequestLanguage.Scope ignored = RequestLanguage.scope(ContentLanguage.EN_US)) {
            WorldInitService.StepOutcome outcome = WorldInitService.describeLocationsStep(
                    WorldInitService.locationsExtracted(0, "bad json"), false);
            assertTrue(outcome.message().startsWith("Place extraction failed"), outcome.message());
        }
    }
}
