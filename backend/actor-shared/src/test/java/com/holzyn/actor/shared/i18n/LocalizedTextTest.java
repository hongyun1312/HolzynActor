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

package com.holzyn.actor.shared.i18n;

import com.holzyn.actor.shared.view.ContentLanguage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Request language scope and the text picker built on it.
 *
 * <p>Two things have to hold: a scope restores whatever was there before (so nesting cannot silently
 * drop an outer language), and nothing leaking between "requests" ever renders the previous request's
 * language.</p>
 */
class LocalizedTextTest {

    @AfterEach
    void clearScope() {
        RequestLanguage.clear();
    }

    @Test
    @DisplayName("Nothing in scope: Chinese, the historical default")
    void defaultsToChinese() {
        assertNull(RequestLanguage.current());
        assertEquals("中文", LocalizedText.current("中文", "English"));
        assertEquals(ContentLanguage.ZH_CN, RequestLanguage.resolve(null));
    }

    @Test
    @DisplayName("Scope picks English and is removed on close")
    void scopePicksEnglish() {
        try (RequestLanguage.Scope ignored = RequestLanguage.scope(ContentLanguage.EN_US)) {
            assertEquals("English", LocalizedText.current("中文", "English"));
            assertEquals(ContentLanguage.EN_US, RequestLanguage.resolve(null));
        }
        assertNull(RequestLanguage.current(), "the scope must be removed on close");
        assertEquals("中文", LocalizedText.current("中文", "English"));
    }

    @Test
    @DisplayName("Nested scopes restore the outer language instead of clearing it")
    void nestedScopeRestoresOuter() {
        try (RequestLanguage.Scope outer = RequestLanguage.scope(ContentLanguage.EN_US)) {
            try (RequestLanguage.Scope inner = RequestLanguage.scope(ContentLanguage.ZH_CN)) {
                assertEquals(ContentLanguage.ZH_CN, RequestLanguage.current());
            }
            assertEquals(ContentLanguage.EN_US, RequestLanguage.current(), "outer scope must survive");
        }
        assertNull(RequestLanguage.current());
    }

    @Test
    @DisplayName("Fallback language is used when no scope is published")
    void fallbackResolvesWhenUnscoped() {
        assertEquals(ContentLanguage.EN_US, RequestLanguage.resolve(ContentLanguage.EN_US));
        assertEquals(ContentLanguage.ZH_CN, RequestLanguage.resolve(null));
        try (RequestLanguage.Scope ignored = RequestLanguage.scope(ContentLanguage.ZH_CN)) {
            assertEquals(ContentLanguage.ZH_CN, RequestLanguage.resolve(ContentLanguage.EN_US),
                    "an explicit scope wins over the caller's fallback");
        }
    }

    @Test
    @DisplayName("Formatting applies the language before the values, so a percent sign stays literal")
    void formatKeepsPercentLiteral() {
        assertEquals("地点 100% / 3 个", LocalizedText.format(ContentLanguage.ZH_CN,
                "地点 %s / %d 个", "places %s / %d", "100%", 3));
        assertEquals("places 100% / 3", LocalizedText.format(ContentLanguage.EN_US,
                "地点 %s / %d 个", "places %s / %d", "100%", 3));
    }

    @Test
    @DisplayName("English check never treats an unknown language as English")
    void englishCheck() {
        assertTrue(LocalizedText.isEnglish(ContentLanguage.EN_US));
        assertEquals(false, LocalizedText.isEnglish(null));
        assertEquals(false, LocalizedText.isEnglish(ContentLanguage.ZH_CN));
    }
}
