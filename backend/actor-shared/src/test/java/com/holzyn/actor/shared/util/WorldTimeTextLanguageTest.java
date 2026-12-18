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

import com.holzyn.actor.shared.view.ContentLanguage;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Calendar text per language.
 *
 * <p>The Chinese rendering is stored data: chronicles, summaries and prompt inputs of existing worlds
 * contain it, so it must stay byte-identical. The English rendering is the fix for an English world
 * that used to show a Chinese calendar around English numbers.</p>
 */
class WorldTimeTextLanguageTest {

    /** 0002-03-04 05:06:07 expressed in game seconds. */
    private static final long MOMENT = WorldTimeText.calendarToGameSecond(2, 3, 4, 5, 6, 7);

    @Test
    @DisplayName("Chinese rendering is unchanged, character for character")
    void chineseRenderingUnchanged() {
        assertEquals("暖绒市历 0002年03月04日 05时06分07秒",
                WorldTimeText.formatWorldTime(MOMENT, "暖绒市历"));
        assertEquals("暖绒市历 0002年03月04日 05时06分",
                WorldTimeText.formatWorldTimeMinute(MOMENT, "暖绒市历"));
        assertEquals("世界历 0002年03月04日 05时06分07秒",
                WorldTimeText.formatWorldTime(MOMENT, ""));
    }

    @Test
    @DisplayName("English world renders an English calendar with no CJK")
    void englishRenderingHasNoChinese() {
        String full = WorldTimeText.formatWorldTime(MOMENT, "Saltmere", ContentLanguage.EN_US);
        String minute = WorldTimeText.formatWorldTimeMinute(MOMENT, "Saltmere", ContentLanguage.EN_US);

        assertTrue(full.startsWith("Saltmere, year 0002"), full);
        assertTrue(full.endsWith("05:06:07"), full);
        assertTrue(minute.endsWith("05:06"), minute);
        assertFalse(hasCjk(full), "English calendar text must not contain CJK: " + full);
        assertFalse(hasCjk(minute), "English calendar text must not contain CJK: " + minute);
    }

    @Test
    @DisplayName("A world with no name still gets a language-appropriate default calendar")
    void defaultCalendarFollowsLanguage() {
        assertEquals("世界历 0002年03月04日 05时06分07秒",
                WorldTimeText.formatWorldTime(MOMENT, "", ContentLanguage.ZH_CN));
        String english = WorldTimeText.formatWorldTime(MOMENT, null, ContentLanguage.EN_US);
        assertTrue(english.startsWith(WorldTimeText.DEFAULT_CALENDAR_EN + ", year 0002"), english);
        assertFalse(hasCjk(english), english);
    }

    @Test
    @DisplayName("Day and time of day follow the language")
    void dayAndPeriodFollowLanguage() {
        assertEquals("第 1 日·清晨", WorldTimeText.formatGameTime(6));
        assertEquals("day 1 · early morning", WorldTimeText.formatGameTime(6, ContentLanguage.EN_US));
        assertEquals("第 2 日·深夜", WorldTimeText.formatGameTime(24 + 23));
        assertEquals("day 2 · deep night", WorldTimeText.formatGameTime(24 + 23, ContentLanguage.EN_US));

        assertEquals("正午", WorldTimeText.periodText(12));
        assertEquals("midday", WorldTimeText.periodText(12, ContentLanguage.EN_US));
    }

    @Test
    @DisplayName("Weekday names follow the language")
    void weekdayFollowsLanguage() {
        assertEquals("周一", WorldTimeText.weekdayLabel(1));
        assertEquals("Mon", WorldTimeText.weekdayLabel(1, ContentLanguage.EN_US));
        assertEquals("周日", WorldTimeText.weekdayLabel(7));
        assertEquals("Sun", WorldTimeText.weekdayLabel(7, ContentLanguage.EN_US));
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
