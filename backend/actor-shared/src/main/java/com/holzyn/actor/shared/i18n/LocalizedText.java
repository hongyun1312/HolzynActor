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

/**
 * Renders user-visible text in a world or interface language.
 *
 * <p>Everything the backend produces for the user used to be a Chinese literal: init console lines,
 * engine summaries, archive labels, clock text. Those literals are correct for a Chinese world and
 * wrong for an English one, and the frontend cannot translate text that arrives already rendered.
 * Keeping both spellings side by side at the call site is the smallest form that cannot drift: the
 * two strings live in one expression, so renaming one is impossible without seeing the other.</p>
 *
 * <p>Pure JDK by design: the shared module is dependency-free, so this only picks between strings.</p>
 *
 * <p>Module: shared (vocabulary)</p>
 */
public final class LocalizedText {

    private LocalizedText() {
    }

    /**
     * Picks the spelling for a language.
     *
     * @param language resolved language, null treated as the default (Chinese)
     *
     * @param chinese text for Chinese worlds
     *
     * @param english text for English worlds
     *
     * @return the matching text; never null
     */
    public static String of(ContentLanguage language, String chinese, String english) {
        return isEnglish(language) ? english : chinese;
    }

    /**
     * Same as {@link #of} for templates that carry values.
     *
     * <p>{@code String.format} is applied after the language is picked, so a value containing a
     * percent sign can never be read as a placeholder.</p>
     *
     * @param language resolved language
     *
     * @param chineseFormat Chinese pattern using {@code %s}/{@code %d}
     *
     * @param englishFormat English pattern using {@code %s}/{@code %d}
     *
     * @param args values for the placeholders
     *
     * @return the formatted text
     */
    public static String format(ContentLanguage language, String chineseFormat, String englishFormat,
                                Object... args) {
        return String.format(isEnglish(language) ? englishFormat : chineseFormat, args);
    }

    /**
     * Picks the text for the language currently in scope.
     *
     * <p>The scope is the world's own language during long running work and the interface language
     * during a request; both are published through {@link RequestLanguage}.</p>
     *
     * @param chinese text for Chinese
     *
     * @param english text for English
     *
     * @return the matching text; Chinese when nothing is in scope
     */
    public static String current(String chinese, String english) {
        return of(RequestLanguage.current(), chinese, english);
    }

    /**
     * Whether a language renders its English spelling.
     *
     * @param language resolved language, null treated as the default
     *
     * @return true for {@code en-US}
     */
    public static boolean isEnglish(ContentLanguage language) {
        return language == ContentLanguage.EN_US;
    }

    /**
     * Language of a nullable setting, falling back to the default.
     *
     * <p>Legacy worlds have no stored value at all and must keep rendering exactly as before.</p>
     *
     * @param language stored language, may be null
     *
     * @return the resolved language, never null
     */
    public static ContentLanguage resolve(ContentLanguage language) {
        return language == null ? ContentLanguage.DEFAULT : language;
    }
}
