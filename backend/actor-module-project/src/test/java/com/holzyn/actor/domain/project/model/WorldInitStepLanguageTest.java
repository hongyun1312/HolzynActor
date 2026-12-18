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

package com.holzyn.actor.domain.project.model;

import com.holzyn.actor.shared.view.ContentLanguage;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Step labels and guidance per language.
 *
 * <p>The wizard rail and every init console line embed the step label, so an English interface that
 * received the Chinese label showed it in both places - and the console cannot translate text the
 * backend already composed.</p>
 */
class WorldInitStepLanguageTest {

    @Test
    @DisplayName("English label and guidance carry no Chinese")
    void englishHasNoChinese() {
        for (WorldInitStep step : WorldInitStep.values()) {
            String label = step.label(ContentLanguage.EN_US);
            String desc = step.desc(ContentLanguage.EN_US);
            assertFalse(label.isBlank(), step.code() + " has no English label");
            assertTrue(desc.length() > 10, step.code() + " has no English guidance");
            assertFalse(hasCjk(label), step.code() + " English label still has CJK: " + label);
            assertFalse(hasCjk(desc), step.code() + " English guidance still has CJK: " + desc);
        }
    }

    @Test
    @DisplayName("Chinese label and guidance are unchanged")
    void chineseIsTheHistoricalText() {
        assertEquals("世界观地点", WorldInitStep.LOCATIONS.label());
        assertEquals("世界观地点", WorldInitStep.LOCATIONS.label(ContentLanguage.ZH_CN));
        assertEquals("世界观地点", WorldInitStep.LOCATIONS.label(null));
        assertEquals("World places", WorldInitStep.LOCATIONS.label(ContentLanguage.EN_US));
        assertTrue(WorldInitStep.LOCATIONS.desc().contains("地理设定"));
        assertTrue(WorldInitStep.LOCATIONS.desc(ContentLanguage.EN_US).contains("geography"));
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
