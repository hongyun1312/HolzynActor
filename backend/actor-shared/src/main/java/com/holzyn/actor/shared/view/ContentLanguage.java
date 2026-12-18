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

package com.holzyn.actor.shared.view;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Output language of a world's generated content.
 *
 * <p>One world owns exactly one content language. It is snapshotted from the UI locale when the
 * world is created, stays fixed for the lifetime of the world unless the user changes it in the
 * project settings, and is declared once at the head of the world's stable prefix. Everything the
 * model writes as prose follows it; JSON keys, enum values and numeric formats never do.</p>
 *
 * <p>The instruction layer (shared system prompt, contract, requirements, templates) is English for
 * every world, so a Chinese world and an English world still share the same cacheable prefix. Only
 * the injected content and the declared output language differ.</p>
 *
 * <p>Lives in {@code shared.view} because project (settings API), world (persistence), agent
 * (prompt assembly) and worldgen (generation inputs) all consume it; letting any one module own it
 * would create a cross-module dependency.</p>
 *
 * <p>Module: shared (cross-module vocabulary)</p>
 */
public enum ContentLanguage {

    /** Chinese (Simplified): the historical default, kept for every world created before this existed */
    ZH_CN("zh-CN", "Simplified Chinese", "中文"),

    /** English: drives both English UI worlds and English content in Chinese UI worlds */
    EN_US("en-US", "English", "English");

    /** Default for legacy worlds, unknown values and callers that pass nothing */
    public static final ContentLanguage DEFAULT = ZH_CN;

    private final String code;

    private final String promptLabel;

    private final String uiLabel;

    ContentLanguage(String code, String promptLabel, String uiLabel) {
        this.code = code;
        this.promptLabel = promptLabel;
        this.uiLabel = uiLabel;
    }

    /**
     * Stable code used by the API and the database (never derived from the display text).
     *
     * @return {@code zh-CN} or {@code en-US}
     */
    public String code() {
        return code;
    }

    /**
     * English name handed to the model in {@code Output language: ...} and worldgen placeholders.
     *
     * <p>Deliberately English even for the Chinese language: the instruction layer is English, and a
     * native-script label such as {@code 简体中文} inside an English sentence tokenizes worse and is
     * the exact string an English-only model is most likely to misread as content to copy.</p>
     *
     * @return human readable English language name
     */
    public String promptLabel() {
        return promptLabel;
    }

    /**
     * The full language directive handed to the model, byte-identical wherever it appears.
     *
     * <p>Two call sites need this sentence and they must never drift: the gateway prepends it at the
     * head of every request's stable prefix, and worlds that deliberately skip that prefix - the
     * per-dimension persona builder, whose template is already ~43k characters - still receive this
     * one line, otherwise their archive prose is produced in whatever language the model defaults
     * to rather than the world's.</p>
     *
     * <p>Phrased as a rule about which <em>values</em> follow it, never as a bare "answer in X": a
     * bare instruction invites the model to also translate JSON keys and enum values, which breaks
     * every parser downstream.</p>
     *
     * @return one-line directive ending with a period
     */
    public String promptDirective() {
        return "Output language: " + promptLabel
                + ". Write every prose value - narration, dialogue, JSON string values - in that"
                + " language; keep JSON keys, enum values and numeric formats exactly as specified.";
    }

    /**
     * Label shown in the settings UI.
     *
     * @return display text in the UI locale sense (each language named in its own script)
     */
    public String uiLabel() {
        return uiLabel;
    }

    /**
     * All valid codes, in display order.
     *
     * @return immutable list of codes
     */
    public static List<String> codes() {
        List<String> out = new ArrayList<>(values().length);
        for (ContentLanguage l : values()) {
            out.add(l.code);
        }
        return List.copyOf(out);
    }

    /**
     * Resolve a language, tolerating historical spellings.
     *
     * <p>Accepts the code, the English label, the Chinese label, and loose locale-looking values
     * ({@code zh}, {@code zh-Hans}, {@code en}, {@code en-US-x}). Unknown or blank input resolves to
     * {@link #DEFAULT} so legacy worlds keep behaving exactly as before.</p>
     *
     * @param code raw value from an API call, the database or an import package
     *
     * @return resolved language (never null)
     */
    public static ContentLanguage ofCode(String code) {
        return find(code).orElse(DEFAULT);
    }

    /**
     * Same as {@link #ofCode} but reports whether the value was recognised at all.
     *
     * <p>Used by the write path to reject garbage instead of silently re-labelling a world: a
     * silently ignored language would keep producing content in the wrong language with no error
     * anywhere in the logs.</p>
     *
     * @param code raw value
     *
     * @return matched language, or empty when unknown/blank
     */
    public static Optional<ContentLanguage> find(String code) {
        if (code == null || code.isBlank()) {
            return Optional.empty();
        }
        String token = code.trim();
        for (ContentLanguage l : values()) {
            if (l.code.equalsIgnoreCase(token) || l.promptLabel.equalsIgnoreCase(token)
                    || l.uiLabel.equalsIgnoreCase(token)) {
                return Optional.of(l);
            }
        }
        String lower = token.toLowerCase(java.util.Locale.ROOT);
        if (lower.startsWith("zh")) {
            return Optional.of(ZH_CN);
        }
        if (lower.startsWith("en")) {
            return Optional.of(EN_US);
        }
        return Optional.empty();
    }

    /**
     * Strict validation used by write APIs.
     *
     * @param code raw value
     *
     * @return true when the value maps to a known language
     */
    public static boolean isValid(String code) {
        return find(code).isPresent();
    }
}
