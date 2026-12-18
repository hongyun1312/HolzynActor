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

import java.util.List;
import java.util.Locale;

/**
 * The era and mood profile a world declares, written into the world setting's rules section.
 *
 * What a world may contain - mains electricity or none, cars or ox carts, phones or letters, four
 * storeys or forty - is a property of its age, and every stage downstream has to agree on one answer.
 * The profile is the single place that answer lives: world generation writes it, and the map, the
 * character sheets and the narration read it instead of each guessing from the genre.
 *
 * The block is plain text with fixed keys on purpose. The write path of the world setting is the
 * frozen {@code WorldSettingCommand} contract, and the rules section is already the field every prompt
 * reads, so a delimited text block gives a structured, readable profile without widening a contract
 * for one optional field. The keys stay machine-readable, so a dedicated column can be filled from
 * exactly this text later without re-reading the model output.
 */
public final class WorldProfile {

    /** Opening marker of the profile block. */
    public static final String HEADER = "[World profile]";

    /** Closing marker of the profile block. */
    public static final String FOOTER = "[/World profile]";

    /** Key of the technology level line. */
    public static final String KEY_TECH_LEVEL = "tech_level";

    /** Key of the mood line. */
    public static final String KEY_TONE = "tone";

    /** Key of the technology prose line. */
    public static final String KEY_TECHNOLOGY = "technology";

    /** Levels a world may declare, oldest first. */
    public static final List<String> LEVELS = List.of("premodern", "industrial", "modern", "future", "fantasy");

    /** Moods a world may declare. */
    public static final List<String> TONES = List.of("warm", "plain", "hardship", "dark");

    /** Level assumed when a world declares none: no mains power, no motor vehicles, no telephone. */
    public static final String LEVEL_PREMODERN = "premodern";

    /** Level of a world with industry, railways and early electrical light, but no modern skyline. */
    public static final String LEVEL_INDUSTRIAL = "industrial";

    /** Level a modern present-day world declares. */
    public static final String LEVEL_MODERN = "modern";

    /** Level of a world whose ordinary life already includes technology this age does not have. */
    public static final String LEVEL_FUTURE = "future";

    /** Level of a world whose technology is magic rather than engineering. */
    public static final String LEVEL_FANTASY = "fantasy";

    /**
     * Levels whose worlds are expected to carry mains power, motor vehicles, telephones, the internet,
     * hospitals and multi-storey buildings as ordinary facts of life.
     */
    private static final List<String> UTILITY_LEVELS = List.of("modern", "future");

    /**
     * Levels that may have industry, railways and early electric light but not a modern skyline.
     */
    private static final List<String> INDUSTRIAL_LEVELS = List.of("industrial");

    private WorldProfile() {
    }

    /**
     * Normalises a declared level to one of {@link #LEVELS}; an empty string means nothing usable was
     * declared. Accepts any case and punctuation the model added.
     */
    public static String normaliseLevel(String raw) {
        return pick(raw, LEVELS);
    }

    /**
     * Normalises a declared mood to one of {@link #TONES}; an empty string means nothing usable was
     * declared.
     */
    public static String normaliseTone(String raw) {
        return pick(raw, TONES);
    }

    /**
     * Reads the declared level out of any text carrying the world setting; an empty string means the
     * text carries no profile. The argument may be null.
     */
    public static String levelOf(String worldText) {
        return lineValue(worldText, KEY_TECH_LEVEL).map(WorldProfile::normaliseLevel).orElse("");
    }

    /**
     * Reads the declared mood out of any text carrying the world setting; an empty string means the
     * text carries no profile. The argument may be null.
     */
    public static String toneOf(String worldText) {
        return lineValue(worldText, KEY_TONE).map(WorldProfile::normaliseTone).orElse("");
    }

    /**
     * Whether a level is expected to have modern utilities and a modern skyline. Null or unknown
     * levels answer false, so an undeclared world is never treated as modern by accident.
     */
    public static boolean hasModernUtilities(String level) {
        return level != null && UTILITY_LEVELS.contains(level.toLowerCase(Locale.ROOT));
    }

    /**
     * Whether a level may have industry and early electrical infrastructure. Null or unknown levels
     * answer false.
     */
    public static boolean hasIndustry(String level) {
        return level != null
                && (INDUSTRIAL_LEVELS.contains(level.toLowerCase(Locale.ROOT))
                || UTILITY_LEVELS.contains(level.toLowerCase(Locale.ROOT)));
    }

    /**
     * Builds the profile block; an empty string when nothing was declared, never a block with no keys
     * inside it. Empty arguments are allowed.
     */
    public static String block(String level, String tone, String technology) {
        String lv = normaliseLevel(level);
        String tn = normaliseTone(tone);
        String tech = technology == null ? "" : technology.replace('\n', ' ').trim();
        if (lv.isEmpty() && tn.isEmpty() && tech.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder(HEADER).append('\n');
        if (!lv.isEmpty()) {
            sb.append(KEY_TECH_LEVEL).append(": ").append(lv).append('\n');
        }
        if (!tn.isEmpty()) {
            sb.append(KEY_TONE).append(": ").append(tn).append('\n');
        }
        if (!tech.isEmpty()) {
            sb.append(KEY_TECHNOLOGY).append(": ").append(tech).append('\n');
        }
        return sb.append(FOOTER).toString();
    }

    /**
     * Returns the profile block a text carries, markers included, verbatim; an empty string when there
     * is none. The argument may be null.
     */
    public static String blockOf(String text) {
        if (text == null) {
            return "";
        }
        int from = text.indexOf(HEADER);
        if (from < 0) {
            return "";
        }
        int to = text.indexOf(FOOTER, from + HEADER.length());
        if (to < 0) {
            return "";
        }
        return text.substring(from, to + FOOTER.length());
    }

    /**
     * Removes the profile block from a text and collapses the gap it leaves.
     *
     * Readers that render the profile as its own section need the surrounding prose without it, or the
     * same facts appear twice in one prompt and the model starts treating them as two rules. The
     * argument may be null.
     */
    public static String stripBlock(String text) {
        if (text == null) {
            return "";
        }
        int from = text.indexOf(HEADER);
        int to = from < 0 ? -1 : text.indexOf(FOOTER, from + HEADER.length());
        if (from < 0 || to < 0) {
            return text;
        }
        String rest = text.substring(0, from) + text.substring(to + FOOTER.length());
        return rest.replaceAll("(\\r?\\n){3,}", "\n\n").trim();
    }

    /** Matches the first spelling of a known value inside free text. */
    private static String pick(String raw, List<String> allowed) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String lower = raw.toLowerCase(Locale.ROOT);
        for (String value : allowed) {
            if (lower.contains(value)) {
                return value;
            }
        }
        return "";
    }

    /** Value of {@code key: value} anywhere in a text, tolerant of markdown and case. */
    private static java.util.Optional<String> lineValue(String text, String key) {
        if (text == null || text.isBlank()) {
            return java.util.Optional.empty();
        }
        String lower = text.toLowerCase(Locale.ROOT);
        int from = 0;
        while (true) {
            int at = lower.indexOf(key, from);
            if (at < 0) {
                return java.util.Optional.empty();
            }
            int colon = lower.indexOf(':', at + key.length());
            int newline = lower.indexOf('\n', at + key.length());
            if (colon >= 0 && (newline < 0 || colon < newline)) {
                int end = lower.indexOf('\n', colon);
                String value = text.substring(colon + 1, end < 0 ? text.length() : end).trim();
                if (!value.isEmpty()) {
                    return java.util.Optional.of(value);
                }
            }
            from = at + key.length();
        }
    }
}
