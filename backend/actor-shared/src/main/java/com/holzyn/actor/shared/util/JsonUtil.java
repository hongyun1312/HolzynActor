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

import java.util.ArrayList;
import java.util.List;

/**
 * JSON text helpers for model output.
 *
 * Two jobs, both about replies that are not clean JSON. {@link #extractJson} strips code fences and
 * surrounding prose so the payload can be parsed. {@link #completeObjects} recovers the objects that
 * finished before a reply was cut off at the output ceiling, which is what a batch prompt hits when
 * the model writes more per item than the request budgeted for.
 *
 * The class stays free of Jackson on purpose: callers already own a mapper, and keeping this pure
 * text lets the contract module depend on nothing.
 */
public final class JsonUtil {

    private JsonUtil() {
    }

    /**
     * Extracts the JSON text from a model reply: trims, strips a fenced block, then cuts from the
     * first bracket to its matching last one.
     *
     * @param content model reply
     *
     * @return the extracted text, or null when nothing JSON-like is present
     */
    public static String extractJson(String content) {
        if (content == null) return null;
        String text = content.trim();
        if (text.isEmpty()) return null;
        if (text.startsWith("```")) {
            int firstNewline = text.indexOf('\n');
            if (firstNewline > 0) text = text.substring(firstNewline + 1);
            if (text.endsWith("```")) text = text.substring(0, text.length() - 3);
            text = text.trim();
        }
        // A reply that opens with an array is cut between the first '[' and the last ']'; anything
        // else is cut between the first '{' and the last '}', falling back to the array bounds.
        if (text.startsWith("[")) {
            int start = text.indexOf('[');
            int end = text.lastIndexOf(']');
            if (start >= 0 && end > start) {
                text = text.substring(start, end + 1);
            }
        } else {
            int start = text.indexOf('{');
            int end = text.lastIndexOf('}');
            if (start >= 0 && end > start) {
                text = text.substring(start, end + 1);
            } else {
                int s2 = text.indexOf('[');
                int e2 = text.lastIndexOf(']');
                if (s2 >= 0 && e2 > s2) {
                    text = text.substring(s2, e2 + 1);
                }
            }
        }
        return text;
    }

    /**
     * Collects every complete top-level object in a reply, in order, ignoring a truncated tail.
     *
     * Brace depth is tracked outside string literals only, so braces inside prose cannot split an
     * object and a nested object is kept inside its parent. Fragments that never close are dropped:
     * this method recovers what the model finished writing, it never repairs half an object.
     *
     * @param content model reply, possibly cut off mid-object
     *
     * @return the complete object texts, empty when the reply carries none
     */
    public static List<String> completeObjects(String content) {
        List<String> out = new ArrayList<>();
        if (content == null || content.isBlank()) {
            return out;
        }
        int depth = 0;
        int start = -1;
        boolean inString = false;
        boolean escaped = false;
        for (int i = 0; i < content.length(); i++) {
            char c = content.charAt(i);
            if (inString) {
                if (escaped) {
                    escaped = false;
                } else if (c == '\\') {
                    escaped = true;
                } else if (c == '"') {
                    inString = false;
                }
                continue;
            }
            if (c == '"') {
                inString = true;
            } else if (c == '{') {
                if (depth == 0) {
                    start = i;
                }
                depth++;
            } else if (c == '}' && depth > 0) {
                depth--;
                if (depth == 0 && start >= 0) {
                    out.add(content.substring(start, i + 1));
                    start = -1;
                }
            }
        }
        return out;
    }
}
