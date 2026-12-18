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

package com.holzyn.actor.domain.agent.prompt;

import com.holzyn.actor.shared.util.DialogueFormat;
import com.holzyn.actor.shared.view.ContentLanguage;


/**
 * The TASK and OUTPUT_FORMAT layer texts shared by every scene, paired with {@link PromptLayers}.
 *
 * Assembly puts the stable prefix (system plus role profile) into the system message and the changing
 * layers (current state, memory, history, task, output format) into the user turn, so one character in
 * one conversation sends a byte-identical prefix and hits the server side prefix cache.
 *
 * Three shapes:
 * - single chat: answer one turn without speaking for the partner, and reply in plain streamed text so
 *   the main front end stays untouched;
 * - group chat per character: say the line that is yours and answer the previous speaker, in the
 *   DIALOG_JSON shape that {@link GroupReplyParse} reads back;
 * - decision: the foresight requirement paragraph.
 */
public final class PromptContract {

    private PromptContract() {
    }

    /** Single chat task: answer this one turn, never speak for the partner. */
    public static String singleChatTask(String name) {
        String who = name == null || name.isBlank() ? "you" : name;
        return "The player is talking with you (" + who + ") alone. Answer what the player just said the way a real person would.\n"
                + "1. Answer this one turn only; do not speak for the player, do not answer on their behalf, do not decide for them.\n"
                + "2. First person, in keeping with your identity, character and way of speaking; keep the length to the moment, no long speeches.";
    }

    /**
     * Auto-play task: the player handed over the scene and is not speaking, so keep the scene moving.
     *
     * It replaces {@link #singleChatTask} only for auto-play beats: a reply task would make the model answer
     * a line nobody said, and a plain "continue" hint makes it restate its own last line. The three clauses
     * below are what keep a long performance from turning into a loop.
     */
    public static String continuationChatTask(String name) {
        String who = name == null || name.isBlank() ? "you" : name;
        return "The player has handed the scene to you (" + who + ") and is not speaking right now, so keep it moving.\n"
                + "1. Take one beat forward: act, speak, or notice something that changes the situation; do not wait for the player and do not ask them what they will do.\n"
                + "2. Never answer a line the player did not say, and never repeat or rephrase what you already said this scene.\n"
                + "3. First person, in keeping with your identity, character and way of speaking; keep the length to the moment.";
    }

    /** Single chat output format: streamed plain text that keeps each kind of content on its own line. */
    public static String singleChatOutputFormat(String name) {
        return singleChatOutputFormat(name, ContentLanguage.DEFAULT);
    }

    /**
     * Same as above, with the bracket examples of a world language.
     *
     * @param name character name shown to the model
     *
     * @param language world output language; null means Chinese
     *
     * @return the output format block
     */
    public static String singleChatOutputFormat(String name, ContentLanguage language) {
        String who = name == null || name.isBlank() ? "you" : name;
        return "Output the reply " + who + " says, as plain text.\n"
                + DialogueFormat.rules(language) + "\n"
                + "No JSON wrapper, no Markdown, no name prefix and no \"name says:\" opener.";
    }

    /** Group chat task: whose turn it is, and the requirement to answer the previous speaker. */
    public static String groupReplyTask(String speaker) {
        String who = speaker == null || speaker.isBlank() ? "you" : speaker;
        return "It is now " + who + "'s turn to speak. Read the history first, especially the last line by the previous speaker"
                + " (or by the player), and answer it the way a real conversation goes: respond, ask back, disagree or add to it."
                + " Do not talk past the others and do not repeat a point already made. If nobody has spoken yet and you open the"
                + " scene, speak about the scene or the current topic instead of waiting for someone else.";
    }

    /** Group chat output format: the DIALOG_JSON shape read back by {@link GroupReplyParse}. */
    public static String groupReplyOutputFormat() {
        return "Output one JSON object and nothing else: no text outside the JSON, no Markdown code fence.\n"
                + "{\n"
                + "  \"dialogue\": \"what you say this time, in your own voice, in keeping with your character, 15-80 characters;"
                + " when others have already spoken you must answer their point; if you open the scene, speak about the scene or the topic\",\n"
                + "  \"action\": \"the small movement that goes with it (e.g. \\\"lifted the tea bowl and took a sip\\\"); empty string when there is none\",\n"
                + "  \"emotion_update\": { \"emotion\": \"the feeling right now (glad / angry / sad / afraid / startled / plain / shy ...)\","
                + " \"intensity\": integer from 1 to 5 },\n"
                + "  \"internal_thought\": \"what you think but do not say (one line, at most 25 characters)\"\n"
                + "}\n"
                + "DO NOT OUTPUT ANYTHING OTHER THAN VALID JSON.";
    }

    /** Foresight requirement for decisions: run two or three candidates and their consequences first. */
    public static String foresightRequirement() {
        return "\n-- foresight --\n"
                + "This situation holds an important change: work out two or three candidate actions and their short-term"
                + " consequences in your head first, then output the candidates together with the final decision"
                + " (a candidates array, each entry {\"action\": \"candidate action\", \"consequence\": \"short-term consequence\"}).";
    }

    /** The hard JSON sentence shared by every JSON contract (asserted in tests). */
    public static final String FORCE_CLAUSE = "DO NOT OUTPUT ANYTHING OTHER THAN VALID JSON.";
}
