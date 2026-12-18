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
 * Shared instruction phrases for code that builds prompts by hand.
 *
 * Every service that assembles its own messages used to phrase the same instruction slightly
 * differently ("only output JSON", "output strictly valid JSON, nothing else", ...). Same meaning
 * with different bytes is the worst case for prefix caching: the divergence usually lands in the
 * first few hundred tokens, so the cached prefix is cut short for every scene that phrases it
 * differently. Holding the sentences in one place makes the wording identical by construction.
 *
 * Constants only — not a service and not a facade. Instruction text is English for every world;
 * the output language is declared once by the world's stable prefix and never restated here.
 *
 * Module: shared (text constants)
 */
public final class PromptPhrases {

    /** Single JSON object, nothing else. */
    public static final String JSON_ONLY =
            "Output the JSON object only. DO NOT OUTPUT ANYTHING OTHER THAN VALID JSON.";

    /** JSON array, nothing else. */
    public static final String JSON_ARRAY_ONLY =
            "Output the JSON array only. DO NOT OUTPUT ANYTHING OTHER THAN VALID JSON.";

    /** JSON without prose, preamble or fenced block. */
    public static final String JSON_NO_PROSE =
            "Output JSON only, with no explanation, preamble or code fence.";

    /** Plain prose, nothing else. */
    public static final String TEXT_ONLY =
            "Output the text only. Do not add any other text.";

    /** The all-caps anchor kept from the historical prompts: unambiguous in every language. */
    public static final String JSON_FORCE_CLAUSE = "DO NOT OUTPUT ANYTHING OTHER THAN VALID JSON.";

    private PromptPhrases() {
    }

    /**
     * Character lock for single-character scenes. The name goes in exactly as the world writes it,
     * so a Chinese world keeps its names inside an otherwise English instruction.
     */
    public static String stayInCharacter(String name) {
        return "You are " + name + ". Never break character.";
    }
}
