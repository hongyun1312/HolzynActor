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

package com.holzyn.actor.domain.worldgen.model;

import com.holzyn.actor.shared.view.ContentLanguage;

import java.util.List;

/**
 * Labels of the character depth archive written into {@code actor_profile.detail}.
 *
 * <p>The archive is a label-value document: the values are written by the model in the world's
 * content language, but every label used to be a Chinese literal. An English world therefore stored
 * entries that read {@code 身份：Oil-renderer's apprentice}, which then travelled into the profile
 * page and every prompt that injects the archive.</p>
 *
 * <p>One table holds both spellings so a language is a lookup. Keys are stable identifiers: renaming
 * an English label never renames a JSON field of the generated depth product.</p>
 *
 * <p>The Chinese rendering is byte-identical to the historical one, because archives are stored
 * data - re-rendering an existing Chinese world must not rewrite its text.</p>
 *
 * <p>Module: worldgen</p>
 */
public final class CharacterArchiveText {

    /** Archive heading, followed by the character name. */
    private static final String HEADER_ZH = "【角色档案锚定】";

    private static final String HEADER_EN = "[Character archive] ";

    /** Separator between a label and its value. */
    private static final String SEPARATOR_ZH = "：";

    private static final String SEPARATOR_EN = ": ";

    /** Separator between two values of one field. */
    private static final String LIST_SEPARATOR_ZH = "、";

    private static final String LIST_SEPARATOR_EN = ", ";

    /**
     * Key, Chinese label, English label.
     *
     * <p>Order follows the rendered archive: identity block, beliefs, the deep layer, then voice.</p>
     */
    private static final String[][] TABLE = {
            {"identity", "身份", "Identity"},
            {"gender", "性别", "Gender"},
            {"race", "种族", "People"},
            {"age", "年龄", "Age"},
            {"origin", "出身", "Background"},
            {"background", "背景", "History"},
            {"appearance", "外貌", "Looks"},
            {"core_values", "核心价值", "Core values"},
            {"desires", "欲望", "Wants"},
            {"fears", "恐惧", "Fears"},
            {"creed", "处世信条", "Creed"},
            {"secret", "秘密", "Secret"},
            {"trauma", "创伤", "Wound"},
            {"moral_boundary", "道德边界", "Moral line"},
            {"growth_arc", "成长弧线", "Arc"},
            {"speech_style", "说话风格", "Speech style"},
            {"catchphrases", "口头禅", "Catchphrases"},
            {"tone", "语气基调", "Tone"},
            {"language_habits", "用词习惯", "Word habits"},
    };

    private CharacterArchiveText() {
    }

    /**
     * Archive heading line: {@code 【角色档案锚定】Name（role）}.
     *
     * @param language world content language
     *
     * @param name character name
     *
     * @param role roster role, blank to omit the parenthetical
     *
     * @return heading line without a trailing newline
     */
    public static String heading(ContentLanguage language, String name, String role) {
        boolean english = language == ContentLanguage.EN_US;
        StringBuilder sb = new StringBuilder(english ? HEADER_EN : HEADER_ZH).append(name);
        if (role != null && !role.isBlank()) {
            sb.append(english ? " (" : "（").append(role).append(english ? ")" : "）");
        }
        return sb.toString();
    }

    /**
     * One label-value line.
     *
     * @param language world content language
     *
     * @param key label key from the table
     *
     * @param value rendered value
     *
     * @return the line including its trailing newline
     */
    public static String field(ContentLanguage language, String key, String value) {
        boolean english = language == ContentLanguage.EN_US;
        return label(language, key) + (english ? SEPARATOR_EN : SEPARATOR_ZH) + value + "\n";
    }

    /**
     * One label-value line whose value is a list.
     *
     * @param language world content language
     *
     * @param key label key from the table
     *
     * @param items rendered values, at least one
     *
     * @return the line including its trailing newline
     */
    public static String listField(ContentLanguage language, String key, List<String> items) {
        return field(language, key, String.join(
                language == ContentLanguage.EN_US ? LIST_SEPARATOR_EN : LIST_SEPARATOR_ZH, items));
    }

    /**
     * Localised label for a key.
     *
     * @param language world content language
     *
     * @param key label key
     *
     * @return the label, or the key itself when the table has no such entry
     */
    public static String label(ContentLanguage language, String key) {
        int column = language == ContentLanguage.EN_US ? 2 : 1;
        for (String[] row : TABLE) {
            if (row[0].equals(key)) {
                return row[column];
            }
        }
        return key;
    }
}
