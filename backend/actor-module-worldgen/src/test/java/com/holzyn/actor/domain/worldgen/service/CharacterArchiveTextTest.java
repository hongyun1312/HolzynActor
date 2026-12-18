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

package com.holzyn.actor.domain.worldgen.service;

import com.holzyn.actor.domain.worldgen.model.CharacterArchiveText;
import com.holzyn.actor.shared.view.ContentLanguage;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Character archive labels per language.
 *
 * <p>The archive is label-value text stored in {@code actor_profile.detail} and injected into every
 * prompt that reads the character. Its values are written by the model in the world's language, so
 * Chinese labels around English values left a half-translated archive - and the Chinese rendering has
 * to stay byte-identical because archives are stored data.</p>
 */
class CharacterArchiveTextTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static final String DEPTH_JSON = """
            {
              "skeleton": {
                "title": "Oil-renderer's apprentice",
                "gender": "female",
                "race": "Saltfolk",
                "age": 19,
                "origin": "born in the salt quarter",
                "background": "apprenticed at nine",
                "appearance": "salt-burnt hands"
              },
              "beliefs": {
                "core_values": ["craft", "silence"],
                "desires": ["her own workshop"],
                "fears": ["the tide"],
                "beliefs": ["measure twice"]
              },
              "deep": {
                "secret": "she reads the ledgers",
                "trauma": "the flood",
                "moral_boundary": "never cheats a customer",
                "growth_arc": "from hand to master"
              },
              "voice": {
                "speech_style": "short, dry",
                "catchphrases": ["we'll see", "mind the salt"],
                "tone": "flat",
                "language_habits": "counts aloud"
              }
            }
            """;

    @Test
    @DisplayName("English world: English labels and separators, no CJK in the archive")
    void englishArchiveHasNoChinese() {
        JsonNode depth = MAPPER.readTree(DEPTH_JSON);

        String archive = WorldGenCharacterService.renderDepthDetail(
                "Mira", null, depth, ContentLanguage.EN_US);

        assertTrue(archive.startsWith("[Character archive] Mira"), archive);
        assertTrue(archive.contains("Identity: Oil-renderer's apprentice"), archive);
        assertTrue(archive.contains("Core values: craft, silence"), archive);
        assertTrue(archive.contains("Catchphrases: we'll see, mind the salt"), archive);
        assertTrue(archive.contains("Word habits: counts aloud"), archive);
        assertFalse(hasCjk(archive), "an English archive must not carry Chinese labels: " + archive);
    }

    @Test
    @DisplayName("Chinese world: the historical rendering, character for character")
    void chineseArchiveUnchanged() {
        JsonNode depth = MAPPER.readTree(DEPTH_JSON);

        String archive = WorldGenCharacterService.renderDepthDetail(
                "沈大有", null, depth, ContentLanguage.ZH_CN);

        assertTrue(archive.startsWith("【角色档案锚定】沈大有"), archive);
        assertTrue(archive.contains("身份：Oil-renderer's apprentice"), archive);
        assertTrue(archive.contains("核心价值：craft、silence"), archive);
    }

    @Test
    @DisplayName("Roster role is rendered in the heading in both languages")
    void headingCarriesRole() throws Exception {
        JsonNode roster = MAPPER.readTree("{\"role\":\"shopkeeper\"}");
        JsonNode depth = MAPPER.readTree(DEPTH_JSON);

        String chinese = WorldGenCharacterService.renderDepthDetail(
                "沈大有", roster, depth, ContentLanguage.ZH_CN);
        String english = WorldGenCharacterService.renderDepthDetail(
                "Mira", roster, depth, ContentLanguage.EN_US);

        assertTrue(chinese.startsWith("【角色档案锚定】沈大有（shopkeeper）"), chinese);
        assertTrue(english.startsWith("[Character archive] Mira (shopkeeper)"), english);
    }

    @Test
    @DisplayName("A null language falls back to Chinese instead of failing")
    void nullLanguageFallsBackToChinese() {
        String archive = WorldGenCharacterService.renderDepthDetail(
                "沈大有", null, MAPPER.readTree(DEPTH_JSON), null);
        assertTrue(archive.startsWith("【角色档案锚定】沈大有"), archive);
    }

    @Test
    @DisplayName("Labels are looked up per key, so a missing key renders itself")
    void unknownLabelKeyRendersItself() {
        assertEquals("unknown", CharacterArchiveText.label(ContentLanguage.EN_US, "unknown"));
        assertEquals("身份", CharacterArchiveText.label(ContentLanguage.ZH_CN, "identity"));
        assertEquals("Identity", CharacterArchiveText.label(ContentLanguage.EN_US, "identity"));
    }

    private static boolean hasCjk(String text) {
        for (int i = 0; i < text.length(); i++) {
            if (Character.UnicodeScript.of(text.charAt(i)) == Character.UnicodeScript.HAN) {
                return true;
            }
        }
        return false;
    }
}
