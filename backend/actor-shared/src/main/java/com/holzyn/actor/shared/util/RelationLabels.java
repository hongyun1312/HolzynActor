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

import com.holzyn.actor.shared.i18n.LocalizedText;
import com.holzyn.actor.shared.view.ContentLanguage;

import java.util.Map;

/**
 * Words a player reads for a relation code.
 *
 * <p>The relation table's type column is display text, so a row must never carry the bare code:
 * "FRIEND" is an identifier, not a word anyone should read in a village, and mixing the two spellings
 * in one column is what made type icons and type searches miss rows. Every writer that turns a code
 * into a stored type goes through here, so the spelling for a code exists once per language.</p>
 *
 * <p>The language is the world's own, not the interface's: a Chinese player opening an English world
 * still reads "friend". Callers inside world initialisation already run in that scope, so the
 * no-argument form reads the scope and the explicit form exists for callers that resolve the world
 * language themselves.</p>
 *
 * <p>Machine facts keep their machine spelling on purpose: lineage writes {@code PARENT_CHILD} and
 * romance writes {@code MARRIAGE}/{@code ROMANTIC}, and those values are read back by code rather
 * than shown. Only the social edges this class names are display text.</p>
 */
public final class RelationLabels {

    private static final Map<String, String> CHINESE = Map.of(
            RelationCodes.PARENT, "父母",
            RelationCodes.CHILD, "子女",
            RelationCodes.SIBLING, "兄妹",
            RelationCodes.SPOUSE, "配偶",
            RelationCodes.MENTOR, "师父",
            RelationCodes.DISCIPLE, "徒弟",
            RelationCodes.FRIEND, "朋友",
            RelationCodes.RIVAL, "对手",
            RelationCodes.KIN_COLLATERAL, "远亲");

    private static final Map<String, String> ENGLISH = Map.of(
            RelationCodes.PARENT, "parent",
            RelationCodes.CHILD, "child",
            RelationCodes.SIBLING, "sibling",
            RelationCodes.SPOUSE, "spouse",
            RelationCodes.MENTOR, "mentor",
            RelationCodes.DISCIPLE, "apprentice",
            RelationCodes.FRIEND, "friend",
            RelationCodes.RIVAL, "rival",
            RelationCodes.KIN_COLLATERAL, "distant kin");

    private RelationLabels() {
    }

    /**
     * Label for a code in the language currently in scope.
     *
     * @param code relation code, may be null or unknown
     *
     * @return the label, or null when the code is not in the catalog
     */
    public static String label(String code) {
        String known = RelationCodes.normalize(code);
        if (known == null) {
            return null;
        }
        return LocalizedText.current(CHINESE.get(known), ENGLISH.get(known));
    }

    /**
     * Label for a code in one language.
     *
     * @param code     relation code, may be null or unknown
     *
     * @param language language to render, null means the default (Chinese)
     *
     * @return the label, or null when the code is not in the catalog
     */
    public static String label(String code, ContentLanguage language) {
        String known = RelationCodes.normalize(code);
        if (known == null) {
            return null;
        }
        return LocalizedText.isEnglish(LocalizedText.resolve(language))
                ? ENGLISH.get(known) : CHINESE.get(known);
    }

    /**
     * Type to store for a code, preferring the world-language word the caller already holds.
     *
     * @param code         relation code
     *
     * @param displayLabel word produced for this edge, may be null or blank
     *
     * @return the word to store, or null when the code is not in the catalog
     */
    public static String stored(String code, String displayLabel) {
        if (RelationCodes.normalize(code) == null) {
            return null;
        }
        if (displayLabel != null && !displayLabel.isBlank()) {
            return displayLabel.trim();
        }
        return label(code);
    }
}
