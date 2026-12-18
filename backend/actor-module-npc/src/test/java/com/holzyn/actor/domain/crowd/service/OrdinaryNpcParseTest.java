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

package com.holzyn.actor.domain.crowd.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Batch-reply parsing: what reaches the persona stash for each resident.
 *
 * <p>The stash is read back by {@code PersonaPort.hasAnyDimContent}, which parses a single
 * {@code PersonaProfile}; a batch envelope stored as one value makes every resident look empty and
 * silently drops their 11-dimension archive.</p>
 *
 * <p>The recovery cases below are the shapes a batch reply actually arrives in. Strict parsing used to
 * score them as zero residents and the required initialisation step then failed, even though every
 * object in the reply was complete.</p>
 */
class OrdinaryNpcParseTest {

    private static final String BATCH = """
            [
              {"name":"甲","gender":"male","age":30,"affiliation":"医院","location":"东街","occupation":"医生",
               "detail":"甲的一天",
               "dims":{"identity":{"status_tags":["独子"]},"appearance":{"height_cm":170}}},
              {"name":"乙","gender":"female","age":24,"affiliation":"小学","location":"南街","occupation":"教师",
               "detail":"乙的一天",
               "dims":{"identity":{"status_tags":["租房族"]},"appearance":{"height_cm":160}}}
            ]
            """;

    private static final String DIMS = "\"dims\":{\"identity\":{\"status_tags\":[\"独子\"]}}";

    @Test
    @DisplayName("Batch array: each resident stashes its own single object, not the batch envelope")
    void eachResidentStashesItsOwnObject() {
        List<OrdinaryNpcService.GeneratedResident> parsed = OrdinaryNpcService.parseGeneratedResidents(BATCH);

        assertEquals(2, parsed.size(), "both residents have to be recognised");
        for (OrdinaryNpcService.GeneratedResident r : parsed) {
            String json = r.personaJson();
            assertTrue(json != null && json.startsWith("{"), "archive must be one object: " + json);
            assertTrue(json.contains("\"dims\""), "archive must carry dims: " + json);
            assertTrue(json.contains(r.draft().name()), "archive must belong to its resident: " + json);
        }
    }

    @Test
    @DisplayName("A resident without dims keeps its structure columns and stashes no archive")
    void residentWithoutDimsHasNoPersona() {
        List<OrdinaryNpcService.GeneratedResident> parsed = OrdinaryNpcService.parseGeneratedResidents(
                "[{\"name\":\"丙\",\"gender\":\"male\",\"age\":40}]");

        assertEquals(1, parsed.size());
        assertTrue(parsed.get(0).personaJson() == null);
    }

    @Test
    @DisplayName("A literal newline inside a text value still yields the whole batch")
    void literalNewlineInsideAValueIsRecovered() {
        // Long Chinese details arrive with real line breaks; strict JSON rejects them and the batch
        // used to come back as zero residents.
        String reply = "[{\"name\":\"丁\",\"detail\":\"第一段\n第二段\"," + DIMS + "}]";

        List<OrdinaryNpcService.GeneratedResident> parsed = OrdinaryNpcService.parseGeneratedResidents(reply);

        assertEquals(1, parsed.size(), "a raw newline must not cost the batch");
        assertNotNull(parsed.get(0).personaJson(), "the archive still has to be stashed");
    }

    @Test
    @DisplayName("A trailing comma before the closing bracket still yields the whole batch")
    void trailingCommaIsRecovered() {
        String reply = "[{\"name\":\"戊\"," + DIMS + "},]";

        List<OrdinaryNpcService.GeneratedResident> parsed = OrdinaryNpcService.parseGeneratedResidents(reply);

        assertEquals(1, parsed.size());
        assertNotNull(parsed.get(0).personaJson());
    }

    @Test
    @DisplayName("dims written as an array is still an archive, not a missing one")
    void dimsAsArrayStillStashesAnArchive() {
        String reply = "{\"residents\":[{\"name\":\"己\",\"dims\":[{\"identity\":{\"status_tags\":[\"学徒\"]}}]}]}";

        List<OrdinaryNpcService.GeneratedResident> parsed = OrdinaryNpcService.parseGeneratedResidents(reply);

        assertEquals(1, parsed.size());
        assertNotNull(parsed.get(0).personaJson(), "an array-shaped dims block must not drop the archive");
    }

    @Test
    @DisplayName("A truncated tail keeps the objects that closed")
    void truncatedTailKeepsCompleteObjects() {
        String reply = "[{\"name\":\"庚\"," + DIMS + "},{\"name\":\"辛\",\"detail\":\"写到一半";

        List<OrdinaryNpcService.GeneratedResident> parsed = OrdinaryNpcService.parseGeneratedResidents(reply);

        assertEquals(1, parsed.size(), "the finished resident survives, the half-written one does not");
        assertEquals("庚", parsed.get(0).draft().name());
    }

    @Test
    @DisplayName("JSON Lines reply without array brackets is read resident by resident")
    void jsonLinesReplyIsRead() {
        String reply = "{\"name\":\"壬\"," + DIMS + "}\n{\"name\":\"癸\"," + DIMS + "}";

        List<OrdinaryNpcService.GeneratedResident> parsed = OrdinaryNpcService.parseGeneratedResidents(reply);

        assertEquals(2, parsed.size());
        assertEquals("壬", parsed.get(0).draft().name());
        assertEquals("癸", parsed.get(1).draft().name());
    }

    @Test
    @DisplayName("A stray brace costs its own resident only, the following ones still land")
    void strayBraceCostsItsOwnLineOnly() {
        // The model opened a second object inside the second resident (the recorded failure:
        // "was expecting double-quote to start property name"). One document would lose all three.
        String reply = "{\"name\":\"子\"," + DIMS + "}\n"
                + "{\"name\":\"丑\",{\"gender\":\"female\"," + DIMS + "}\n"
                + "{\"name\":\"寅\"," + DIMS + "}";

        List<OrdinaryNpcService.GeneratedResident> parsed = OrdinaryNpcService.parseGeneratedResidents(reply);

        assertEquals(2, parsed.size(), "the two sound residents have to survive a broken neighbour");
        assertEquals("子", parsed.get(0).draft().name());
        assertEquals("寅", parsed.get(1).draft().name());
    }

    @Test
    @DisplayName("An object closed with a square bracket is repaired, not discarded")
    void bracketClosedAsBraceIsRepaired() {
        // Second recorded failure: "Unexpected close marker ']': expected '}'". The resident itself is
        // complete, only the closing glyph is wrong, so the framing rewrites that one character.
        String reply = "[{\"name\":\"卯\"," + DIMS + "},{\"name\":\"辰\"," + DIMS + "],{\"name\":\"巳\"," + DIMS + "}]";

        List<OrdinaryNpcService.GeneratedResident> parsed = OrdinaryNpcService.parseGeneratedResidents(reply);

        assertEquals(3, parsed.size(), "a wrong closing glyph must not cost the batch");
        assertEquals("辰", parsed.get(1).draft().name());
    }
}
