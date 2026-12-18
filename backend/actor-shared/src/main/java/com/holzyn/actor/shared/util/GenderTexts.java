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

/**
 * Canonical gender values and the normalisation every generated profile passes through.
 *
 * The stored vocabulary is Chinese ({@code 男} / {@code 女} / {@code 无性}) because marriage,
 * pregnancy and the family graph compare against those exact literals. Prompts, however, ask for
 * {@code male / female / neuter}: the instruction layer is English for every world, and a Chinese
 * enum inside an English template is exactly the string an English-only model is most likely to
 * echo instead of translate.
 *
 * So the translation happens once, on the write path, instead of in every reader: any generated
 * profile is normalised to the stored vocabulary before it reaches a column or a command.
 *
 * Module: shared (pure text utility)
 */
public final class GenderTexts {

    /** Stored value for male. */
    public static final String MALE = "男";

    /** Stored value for female. */
    public static final String FEMALE = "女";

    /** Stored value for a being without sex or without a distinguishable one. */
    public static final String NEUTER = "无性";

    private GenderTexts() {
    }

    /**
     * Normalise a generated gender value to the stored vocabulary.
     *
     * Accepts the stored Chinese values, the English enum the prompts ask for, common loose
     * spellings (m, F, masculine, nonbinary) and any Chinese value containing the male or female
     * character, which models often answer as 男性 or 女孩.
     *
     * Returns 男 or 女 or 无性; null when the input is null; an empty string when the value is
     * blank or unrecognised, which callers treat as "nothing to write".
     */
    public static String normalize(String raw) {
        if (raw == null) {
            return null;
        }
        String token = raw.trim();
        if (token.isEmpty()) {
            return "";
        }
        String lower = token.toLowerCase(java.util.Locale.ROOT);
        // Chinese values first: they are what the column already holds, so they must survive a
        // rewrite untouched.
        if (token.contains(MALE)) {
            return MALE;
        }
        if (token.contains(FEMALE)) {
            return FEMALE;
        }
        if (token.contains(NEUTER) || token.contains("中性") || token.contains("无性别")) {
            return NEUTER;
        }
        if (lower.startsWith("male") || lower.startsWith("masc") || "m".equals(lower)) {
            return MALE;
        }
        if (lower.startsWith("female") || lower.startsWith("fem") || "f".equals(lower)) {
            return FEMALE;
        }
        if (lower.startsWith("neuter") || lower.startsWith("neut") || lower.startsWith("nonbinary")
                || lower.startsWith("non-binary") || lower.startsWith("agender")
                || lower.startsWith("androgyn") || lower.startsWith("none") || lower.startsWith("n/a")
                || lower.startsWith("sexless") || lower.startsWith("genderless")) {
            return NEUTER;
        }
        return "";
    }

    /** Whether a stored value denotes a male being; null-safe. */
    public static boolean isMale(String value) {
        return MALE.equals(normalize(value));
    }

    /** Whether a stored value denotes a female being; null-safe. */
    public static boolean isFemale(String value) {
        return FEMALE.equals(normalize(value));
    }
}
