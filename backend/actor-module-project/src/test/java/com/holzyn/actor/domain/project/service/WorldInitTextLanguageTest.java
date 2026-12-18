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

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Date and duration text of the world init summary.
 *
 * <p>Both were built with Chinese units inside a sentence that already switched language, so an English
 * world printed {@code 1347 年 7 月 19 日 06 时} and {@code 1 分 54 秒} in the middle of English output. The
 * Chinese forms are asserted word for word because every Chinese world must keep reading exactly as before.</p>
 */
class WorldInitTextLanguageTest {

    @AfterEach
    void clear() {
        RequestLanguage.clear();
    }

    @Test
    @DisplayName("English init summary renders the date without Chinese units")
    void englishDateFormat() {
        int[] t = {1347, 7, 19, 6, 0};
        assertEquals("year 1347, month 7, day 19, 06:00", WorldInitService.formatWorldTimeText(t, true));
    }

    @Test
    @DisplayName("Chinese date text is unchanged")
    void chineseDateFormat() {
        int[] t = {1347, 7, 19, 6, 0};
        assertEquals("1347 年 7 月 19 日 06 时 00 分", WorldInitService.formatWorldTimeText(t, false));
        assertEquals("1347 年 7 月 19 日 06 时 00 分",
                WorldInitService.formatWorldTimeText(t, false), "同一输入重复调用结果一致");
    }

    @Test
    @DisplayName("Elapsed text follows the request language")
    void elapsedTextFollowsTheRequestLanguage() {
        try (RequestLanguage.Scope ignored = RequestLanguage.scope(ContentLanguage.EN_US)) {
            assertEquals("850ms", WorldInitService.elapsedTextOf(850L));
            assertEquals("45s", WorldInitService.elapsedTextOf(45_000L));
            assertEquals("1m 54s", WorldInitService.elapsedTextOf(114_000L));
        }
        assertEquals("850ms", WorldInitService.elapsedTextOf(850L));
        assertEquals("45 秒", WorldInitService.elapsedTextOf(45_000L));
        assertEquals("1 分 54 秒", WorldInitService.elapsedTextOf(114_000L));
    }
}
