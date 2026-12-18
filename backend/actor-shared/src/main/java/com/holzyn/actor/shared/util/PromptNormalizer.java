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

import java.util.regex.Pattern;

/**
 * Render-time normaliser for prompt text.
 *
 * <p>Two jobs, both purely textual:</p>
 * <ul>
 *   <li><b>One output rule.</b> Historical templates phrase the "JSON only" instruction in a dozen
 *       slightly different ways. Each variant maps to {@link PromptPhrases#JSON_ONLY}, and a
 *       variant that already says "no other text" without the all-caps clause gets the clause
 *       appended. Same meaning, same bytes — which is what the cache compares.</li>
 *   <li><b>One section separator.</b> {@code ── X ──}, {@code -- X --} and standalone
 *       {@code 【X】} title lines become {@code —— X ——}. Markdown headings are left alone.</li>
 * </ul>
 *
 * <p>The Chinese variant table is kept on purpose: templates overridden by users (and every world
 * created before the instruction layer was translated) still contain Chinese wording, and they must
 * keep converging on the same rule. Only the replacement target is English.</p>
 *
 * <p>Applied to the rendered body in {@code PromptTemplateService}, so existing database rows pick
 * the change up without a data migration.</p>
 *
 * <p>Module: shared (pure text utility)</p>
 */
public final class PromptNormalizer {

    /** The one output rule every template converges on. */
    private static final String CANONICAL_OUTPUT_RULE = PromptPhrases.JSON_ONLY;

    /** Legacy output-rule variants, replaced in order. */
    private static final String[][] OUTPUT_RULE_VARIANTS = {
            // Historical Chinese wording (still present in overridden and pre-translation rows)
            {"请严格输出一个 JSON 对象，禁止输出任何其他文字。", CANONICAL_OUTPUT_RULE},
            {"请严格输出符合上述 Schema 的 JSON 对象，禁止输出任何其他文字。", CANONICAL_OUTPUT_RULE},
            {"请严格输出符合下方 Schema 的 JSON 对象，禁止输出任何其他文字。", CANONICAL_OUTPUT_RULE},
            {"请严格输出符合上方 Schema 的 JSON 对象，禁止输出任何其他文字。", CANONICAL_OUTPUT_RULE},
            {"请严格输出符合 Schema 的 JSON 对象，禁止输出任何其他文字。", CANONICAL_OUTPUT_RULE},
            {"输出一个 JSON 对象，禁止输出 JSON 以外的任何文字。", CANONICAL_OUTPUT_RULE},
            {"输出为一个 JSON 对象，禁止输出 JSON 以外的任何文字。", CANONICAL_OUTPUT_RULE},
            {"只输出一个 JSON 对象，禁止输出 JSON 以外的任何文字。", CANONICAL_OUTPUT_RULE},
            {"只输出一个 JSON 对象，禁止输出任何其他文字。", CANONICAL_OUTPUT_RULE},
            {"请严格输出一个 JSON 对象，禁止输出 JSON 以外的任何文字。", CANONICAL_OUTPUT_RULE},
            {"输出严格的 JSON 对象，禁止输出任何其他文字。", CANONICAL_OUTPUT_RULE},
            {"只输出严格的 JSON 对象，禁止输出任何其他文字。", CANONICAL_OUTPUT_RULE},
            {"请输出一个 JSON 对象，禁止输出任何其他文字。", CANONICAL_OUTPUT_RULE},
            {"输出一个 JSON 对象，不要输出任何其他文字。", CANONICAL_OUTPUT_RULE},
            {"只输出 JSON，不要输出任何其他文字。", CANONICAL_OUTPUT_RULE},
            // Historical English wording produced by hand-built prompts
            {"Output only the JSON object. Do not output anything else.", CANONICAL_OUTPUT_RULE},
            {"Output only JSON. Do not output anything else.", CANONICAL_OUTPUT_RULE},
            {"Output only a JSON object, nothing else.", CANONICAL_OUTPUT_RULE},
    };

    /** Legacy section titles ({@code ── X ──} / {@code -- X --} / standalone {@code 【X】}). */
    private static final Pattern LEGACY_TITLE_EM = Pattern.compile("^\\s*──\\s*([^─\\n]{1,20}?)\\s*──\\s*$");
    private static final Pattern LEGACY_TITLE_DASH = Pattern.compile("^\\s*--\\s*([^\\-\\n]{1,20}?)\\s*--\\s*$");
    private static final Pattern LEGACY_TITLE_BRACKET = Pattern.compile("^\\s*【([^】\\n]{1,20})】\\s*$");

    /** Presence of this clause means the rule is already explicit — never append it twice. */
    private static final String FORCE_CLAUSE = PromptPhrases.JSON_FORCE_CLAUSE;

    /** Wording that claims "nothing else" without the force clause. */
    private static final String[] FORCE_CLAUSE_TRIGGERS = {
            "禁止输出任何其他文字", "禁止输出 JSON 以外的任何文字", "不要输出任何其他文字",
            "do not output anything else", "output nothing else", "no other text",
    };

    private PromptNormalizer() {
    }

    /**
     * Normalise a rendered prompt.
     *
     * @param text rendered text
     *
     * @return normalised text (null/blank returned unchanged)
     */
    public static String normalize(String text) {
        if (text == null || text.isBlank()) {
            return text;
        }
        String out = normalizeTitles(text);
        for (String[] variant : OUTPUT_RULE_VARIANTS) {
            if (out.contains(variant[0])) {
                out = out.replace(variant[0], variant[1]);
            }
        }
        if (!out.contains(FORCE_CLAUSE)) {
            for (String trigger : FORCE_CLAUSE_TRIGGERS) {
                if (out.contains(trigger)) {
                    out = out + "\n" + FORCE_CLAUSE;
                    break;
                }
            }
        }
        return out;
    }

    /**
     * Unify section titles to {@code —— X ——} (title line only, content untouched).
     *
     * @param text text to scan
     *
     * @return text with unified titles
     */
    static String normalizeTitles(String text) {
        if (text == null || text.isBlank()) {
            return text;
        }
        StringBuilder sb = new StringBuilder(text.length() + 16);
        String[] lines = text.split("\n", -1);
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            String normalized = null;
            java.util.regex.Matcher m = LEGACY_TITLE_EM.matcher(line);
            if (m.matches()) {
                normalized = "—— " + m.group(1).trim() + " ——";
            } else {
                m = LEGACY_TITLE_DASH.matcher(line);
                if (m.matches()) {
                    normalized = "—— " + m.group(1).trim() + " ——";
                } else {
                    m = LEGACY_TITLE_BRACKET.matcher(line);
                    if (m.matches() && isTitleLike(m.group(1))) {
                        normalized = "—— " + m.group(1).trim() + " ——";
                    }
                }
            }
            sb.append(normalized == null ? line : normalized);
            if (i < lines.length - 1) {
                sb.append('\n');
            }
        }
        return sb.toString();
    }

    /**
     * Whether a bracketed fragment looks like a section title rather than prose.
     *
     * @param s bracketed content
     *
     * @return true when short and free of sentence punctuation
     */
    private static boolean isTitleLike(String s) {
        if (s == null || s.isBlank() || s.length() > 20) {
            return false;
        }
        return !s.contains("。") && !s.contains("，") && !s.contains("：") && !s.contains("！") && !s.contains("？");
    }
}
