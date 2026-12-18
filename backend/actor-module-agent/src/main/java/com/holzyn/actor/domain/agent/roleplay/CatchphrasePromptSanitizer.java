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

package com.holzyn.actor.domain.agent.roleplay;

import com.holzyn.actor.shared.dto.ai.AiChatRequest;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Removes catchphrase metadata from prompt text before the single quota marker is added.
 *
 * <p>Persona shards, memory cards and knowledge cards may each repeat a raw catchphrase list.
 * Those copies conflict with the scene quota, so the whole metadata clause is removed rather
 * than leaking a second instruction into the request.</p>
 */
public final class CatchphrasePromptSanitizer {

    private static final String TERM = "口头禅";
    private static final Pattern CLAUSE = Pattern.compile(
            "[^。；;\\r\\n]*" + TERM + "[^。；;\\r\\n]*[。；;]?");

    private CatchphrasePromptSanitizer() {
    }

    /**
     * Drops every sentence or semicolon-delimited clause that carries catchphrase metadata.
     *
     * @param text prompt or context text, nullable
     * @return text without the metadata term, or null when the input is null
     */
    public static String sanitize(String text) {
        if (text == null || !text.contains(TERM)) {
            return text;
        }
        return CLAUSE.matcher(text).replaceAll("");
    }

    /**
     * Sanitizes every message after assembly, preserving roles and the English quota marker.
     *
     * @param messages assembled model messages, nullable
     * @return a sanitized copy, or null when the input is null
     */
    public static List<AiChatRequest.ChatMessage> sanitizeMessages(
            List<AiChatRequest.ChatMessage> messages) {
        if (messages == null) {
            return null;
        }
        List<AiChatRequest.ChatMessage> out = new ArrayList<>(messages.size());
        for (AiChatRequest.ChatMessage message : messages) {
            if (message == null) {
                out.add(null);
            } else {
                out.add(new AiChatRequest.ChatMessage(message.role(), sanitize(message.content())));
            }
        }
        return out;
    }
}
