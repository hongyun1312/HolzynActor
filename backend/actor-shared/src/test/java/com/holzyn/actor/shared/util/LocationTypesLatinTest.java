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

package com.holzyn.actor.shared.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Latin-script half of the location type normaliser.
 *
 * <p>An English world previously stored the Chinese fallback beside English place names, because
 * every keyword table was Chinese. These cases pin the English vocabulary, the name-before-terrain
 * rule, whole-word matching (a substring would fire "port" inside "support") and the English
 * fallback. The Chinese cases stay in {@link LocationTypesTest} and must not move.</p>
 *
 * <p>Module: shared/util (test).</p>
 */
class LocationTypesLatinTest {

    @Test
    @DisplayName("Name decides before the terrain sentence")
    void nameBeatsTerrain() {
        assertEquals("Tower", LocationTypes.normalize("The Drowned Tower",
                "Half-submerged stone structure at the marsh's outer edge"));
        assertEquals("Harbour", LocationTypes.normalize("The Old Wharf",
                "A crumbling landing over deep water"));
    }

    @Test
    @DisplayName("Terrain decides when the name says nothing")
    void terrainDecidesWhenNameIsOpaque() {
        assertEquals("Channel", LocationTypes.normalize("The Slack",
                "Central tidal channel cutting through the marsh"));
        assertEquals("Path", LocationTypes.normalize("The Ribwalk",
                "Elevated bone-arch corridors above the marsh mud"));
    }

    @Test
    @DisplayName("Plural keywords resolve to their singular type")
    void pluralKeywordsResolve() {
        assertEquals("Field", LocationTypes.normalize("Lower Paddock", "Barley fields behind the wall"));
    }

    @Test
    @DisplayName("Whole words only: a keyword inside another word is not a hit")
    void substringIsNotAHit() {
        assertEquals(LocationTypes.FALLBACK_EN, LocationTypes.normalize("Support Yard", "support beams"));
        assertEquals(LocationTypes.FALLBACK_EN, LocationTypes.normalize("Marshalsea", "a holding cell"));
    }

    @Test
    @DisplayName("Unidentifiable English text falls back to the English word, never to 地区")
    void fallbackIsEnglish() {
        assertEquals("Area", LocationTypes.normalize("Some spot", "nothing in particular worth naming"));
        assertEquals("Area", LocationTypes.normalize("The Place", "area"));
        // No text at all means no language either; the historical Chinese fallback stays.
        assertEquals(LocationTypes.FALLBACK, LocationTypes.normalize(null, null));
    }

    @Test
    @DisplayName("A raw value that already reads as a category word is kept, capitalised")
    void shortRawValueIsKept() {
        assertEquals("Moor", LocationTypes.normalize(null, "moor"));
    }

    @Test
    @DisplayName("A keyword in the raw value wins over keeping it verbatim")
    void keywordWinsOverVerbatim() {
        assertEquals("Coast", LocationTypes.normalize(null, "promontory"));
        assertEquals("Marsh", LocationTypes.normalize(null, "salt marsh"));
    }

    @Test
    @DisplayName("A description with sentences is never stored as a type")
    void descriptionIsNotAType() {
        assertEquals(LocationTypes.FALLBACK_EN,
                LocationTypes.normalize(null, "Wind comes off the water; gulls cry overhead"));
    }

    @Test
    @DisplayName("Chinese text keeps the Chinese rules and the Chinese fallback")
    void chineseTextIsUntouched() {
        assertEquals("渔村", LocationTypes.normalize("半月港", "渔村"));
        assertEquals("港口", LocationTypes.normalize("半月港", "南岸深水湾，三面环山"));
        assertEquals(LocationTypes.FALLBACK, LocationTypes.normalize("无名之地", "一块说不清的坡地"));
    }
}
