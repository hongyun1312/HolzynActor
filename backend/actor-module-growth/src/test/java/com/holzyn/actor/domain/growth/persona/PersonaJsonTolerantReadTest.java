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

package com.holzyn.actor.domain.growth.persona;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Reading model-written archives that do not bind as a whole.
 *
 * <p>Every consumer reads an archive through {@link PersonaJson#readQuietly}, so one field the model
 * wrote in the wrong shape used to make all eleven dimensions look empty. The resident pipeline then
 * stored a fallback archive of about 1.4 KB instead of the full one — 13 of 32 archives in one sampled
 * world came out that way. These cases pin the rule that one bad value costs one dimension, not the
 * archive.</p>
 */
class PersonaJsonTolerantReadTest {

    /** A single alias written as a string where the schema wants a list: the shape models get wrong. */
    private static final String BAD_SHAPE = """
            {"schema_version":2,
             "dims":{
               "identity":{"aliases":"赖姐","identity_title":"粉面馆老板娘"},
               "voice":{"register":"市井","catchphrases":["吃了吗"]},
               "habits":{"food_preferences":"嗜辣"}}}
            """;

    @Test
    @DisplayName("One unbindable dimension does not empty the other ten")
    void oneBadDimensionKeepsTheRest() {
        PersonaProfile profile = PersonaJson.readQuietly(BAD_SHAPE);

        assertNotNull(profile, "the archive must survive one wrong shape");
        assertNull(profile.getDims().getIdentity(), "the dimension that could not bind is dropped");
        assertNotNull(profile.getDims().getVoice(), "every other dimension is kept");
        assertNotNull(profile.getDims().getHabits());
        assertTrue(profile.getDims().getVoice().getCatchphrases().contains("吃了吗"));
    }

    @Test
    @DisplayName("A number written as text is read, not thrown away with its dimension")
    void textNumberKeepsTheDimension() {
        String json = "{\"dims\":{\"identity\":{\"identity_title\":\"掌柜\","
                + "\"property\":{\"house\":\"街面两间\",\"land\":\"三亩\",\"cash\":\"约 40 贯\"}}}}";

        PersonaProfile profile = PersonaJson.readQuietly(json);

        assertNotNull(profile);
        assertNotNull(profile.getDims().getIdentity(), "one text number must not cost the dimension");
        assertNull(profile.getDims().getIdentity().getProperty().getLand(), "三亩 has no number to read");
    }

    @Test
    @DisplayName("A number with stray prose still yields its value")
    void textNumberWithProseYieldsTheValue() {
        String json = "{\"dims\":{\"appearance\":{\"height_cm\":\"约172\",\"strength\":\"7\"}}}";

        PersonaProfile profile = PersonaJson.readQuietly(json);

        assertNotNull(profile);
        assertNotNull(profile.getDims().getAppearance());
        assertTrue(profile.getDims().getAppearance().getHeightCm() == 172.0);
        assertTrue(profile.getDims().getAppearance().getStrength() == 7);
    }

    @Test
    @DisplayName("A raw newline inside a text value is read, not rejected")
    void literalNewlineInsideAValueIsRead() {
        String json = "{\"dims\":{\"experience\":{\"origin\":\"城郊渔村\n祖上打鱼\"}}}";

        PersonaProfile profile = PersonaJson.readQuietly(json);

        assertNotNull(profile);
        assertNotNull(profile.getDims().getExperience());
    }

    @Test
    @DisplayName("dims written as a one-element array is still the same archive")
    void dimsWrappedInAnArrayIsUnwrapped() {
        String json = "{\"dims\":[{\"voice\":{\"register\":\"市井\"},\"habits\":{\"quirks\":[\"爱算账\"]}}]}";

        PersonaProfile profile = PersonaJson.readQuietly(json);

        assertNotNull(profile);
        assertNotNull(profile.getDims().getVoice());
        assertNotNull(profile.getDims().getHabits());
    }

    @Test
    @DisplayName("An archive wrapped in an array is unwrapped as well")
    void rootWrappedInAnArrayIsUnwrapped() {
        String json = "[{\"dims\":{\"voice\":{\"register\":\"半文半白\"}}}]";

        PersonaProfile profile = PersonaJson.readQuietly(json);

        assertNotNull(profile);
        assertNotNull(profile.getDims().getVoice());
    }

    @Test
    @DisplayName("Nothing usable stays nothing: an archive without dimensions carries no content")
    void noDimensionsNoArchive() {
        assertNoContent(PersonaJson.readQuietly("{\"schema_version\":2}"));
        assertNoContent(PersonaJson.readQuietly("{\"dims\":{}}"));
        assertNull(PersonaJson.readQuietly("not json at all"));
        assertNull(PersonaJson.readQuietly(null));
    }

    /** Whether any dimension carries an object; this is what the port's content check reads. */
    private static void assertNoContent(PersonaProfile profile) {
        if (profile == null) {
            return;
        }
        for (String dim : PersonaSchema.ALL_DIMS) {
            assertNull(profile.getDims().byKey(dim), "dimension " + dim + " must stay empty");
        }
    }

    @Test
    @DisplayName("A well-formed archive is unchanged by the recovery path")
    void wellFormedArchiveStillReads() {
        String json = """
                {"schema_version":2,"persona_version":3,
                 "dims":{"voice":{"register":"市井"},"identity":{"identity_title":"掌柜"}},
                 "_sources":{"voice":{"kind":"PERSONA","module":"","shards":["S3"]}}}
                """;

        PersonaProfile profile = PersonaJson.readQuietly(json);

        assertNotNull(profile);
        assertNotNull(profile.getDims().getVoice());
        assertNotNull(profile.getDims().getIdentity());
        assertNotNull(profile.getSources().get("voice"), "the source declaration is kept");
        assertTrue(profile.getPersonaVersion() == 3);
    }
}
