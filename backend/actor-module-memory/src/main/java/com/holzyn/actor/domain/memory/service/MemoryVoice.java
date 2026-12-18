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

package com.holzyn.actor.domain.memory.service;

import com.holzyn.actor.shared.util.PromptSections;

import java.util.regex.Pattern;

/**
 * First-person normalisation and the section headers of memory injection.
 *
 * A memory answers "what did I live through", never "what does someone think of me". The session
 * summariser used to produce third-person character analysis ("the innkeeper is a cautious man"),
 * which a character then remembers as an observation about a stranger rather than as its own past;
 * worse, the same sentence was written into two characters' memories in one tick, which proves the
 * model was handed "the people present" instead of "yourself".
 *
 * The template that produces the text lives in the database, so this class only fixes the leak
 * that survives a better prompt: a sentence that still opens with a third-person subject gets that
 * subject replaced by "I". Only the head of the sentence is touched, and only when the subject is
 * followed by an appraisal word, so a story's "he said he would help" is left alone.
 *
 * The header constants live here because the same wording is rendered on two injection paths;
 * two copies drift, and drift here is what made the model read memory back as the other person's
 * line.
 *
 * Module: memory (prompt text + pure text utility)
 */
public final class MemoryVoice {

    /** Long-term memory header used by the character-level section of the dialogue context. */
    public static final String SECTION_LONG_TERM =
            PromptSections.LONG_TERM_MEMORY
                    + "What you yourself lived through, said out loud or heard first-hand (first person;"
                    + " not what the other person just said, and not anyone's appraisal of you)."
                    + " Draw on it naturally: never forget it and never contradict it:\n";

    /** Short-term memory header, shared by the L1 buffer and the character-level section. */
    public static final String SECTION_SHORT_TERM =
            PromptSections.SHORT_TERM_MEMORY
                    + "Your own recent experience (first person, not what the other person said;"
                    + " fuzzy memories carry a \"not remembered clearly\" mark and details may be off):";

    /** Long-term memory header used by the injector's L2 section (same first-person framing). */
    public static final String SECTION_LONG_TERM_INJECT =
            PromptSections.LONG_TERM_MEMORY
                    + "Past experience of yours worth keeping (first person, not what the other person"
                    + " said, and not anyone's appraisal of you). Draw on it naturally: never forget it"
                    + " and never contradict it:";

    /** Third-person subject at the head of a sentence, only when an appraisal word follows. */
    private static final Pattern THIRD_PERSON_SUBJECT_AT_HEAD = Pattern.compile(
            "^\\s*(他|她|该角色|这个角色|此人)(?=是|为人|性格|这个人|一向|向来|平素|素来)");

    private MemoryVoice() {
    }

    /**
     * Replace a third-person subject at the head of the text with the first person.
     *
     * @param text     source text (nullable)
     *
     * @param selfName the character's own name (nullable; when present, "Mr Zhou is cautious" is
     *                 rewritten too)
     *
     * @return normalised text, or the input unchanged when nothing matched
     */
    public static String normalizeFirstPerson(String text, String selfName) {
        if (text == null || text.isBlank()) {
            return text;
        }
        String out = THIRD_PERSON_SUBJECT_AT_HEAD.matcher(text).replaceFirst("我");
        if (selfName != null && !selfName.isBlank()) {
            String name = Pattern.quote(selfName.trim());
            out = out.replaceFirst("^\\s*" + name + "(?=是|为人|性格|这个人|一向|向来|平素|素来)", "我");
        }
        return out;
    }

    /**
     * Whether the text still opens with a third-person subject (diagnostics and logging only).
     *
     * @param text     source text (nullable)
     *
     * @param selfName the character's own name (nullable)
     *
     * @return true when the head is still third person
     */
    public static boolean looksThirdPerson(String text, String selfName) {
        if (text == null || text.isBlank()) {
            return false;
        }
        if (THIRD_PERSON_SUBJECT_AT_HEAD.matcher(text).find()) {
            return true;
        }
        return selfName != null && !selfName.isBlank()
                && Pattern.compile("^\\s*" + Pattern.quote(selfName.trim()) + "(?=是|为人|性格)")
                .matcher(text).find();
    }
}
