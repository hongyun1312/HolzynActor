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

package com.holzyn.actor.ai.decision.ab;

import com.holzyn.actor.ai.decision.DecisionQuestion;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Decision model A/B evaluation: the question templates for the three measured scenarios.
 *
 * These are the instructions and criteria handed to the decision model, registered as three
 * scenarios in PromptSpecRegistry with a version bump on every wording change. Option descriptions
 * must stay self-contained: the option text is what the model scores, so rewording it moves the index
 * the model reports.
 *
 * The templates are deliberately narrow. A 0.6B model cannot follow long social reasoning, so each
 * question is a structured situation plus a handful of explicit criteria, never a paragraph of context.
 */
public final class DecisionAbTemplates {

    private DecisionAbTemplates() {
    }

    // ==================== 1 emotion (score, decision_emotion_eval v2) ====================

    /**
     * Which of three self-contained levels comes closest to how the character feels right now.
     *
     * Criteria: bodily and emotional state plus the nature of the event. The levels line up with
     * npc_emotion_eval padDelta: negative is level 0, plain is level 1, positive is level 2.
     */
    public static DecisionQuestion emotionQuestion() {
        return DecisionQuestion.score(
                "Judge which level comes closest to how the character feels right now:"
                        + " negative feeling (low / irritated / wronged / angry / afraid) -> level 0;"
                        + " plain, no clear swing either way -> level 1;"
                        + " positive feeling (glad / content / excited / reassured) -> level 2.",
                List.of(
                        "clearly negative (low, irritated, wronged)",
                        "plain, neither good nor bad, no clear swing",
                        "clearly positive (glad, content, interested)"));
    }

    // ==================== 2 candidate choice (choice, decision_crowd_decision v2) ====================

    /**
     * Fallback options always appended to the dynamic candidate set.
     *
     * They keep the set at five to eight options and guarantee one low-weight legal option: keeping
     * what she is already doing.
     */
    public static Map<String, String> commonChoiceCandidates() {
        Map<String, String> c = new LinkedHashMap<>();
        c.put("continue_current", "keep doing what she is doing now");
        c.put("rest", "stop and rest for a while, let her mind wander");
        c.put("chat", "find someone to talk to");
        return c;
    }

    /**
     * Which action the character is most likely to take right now, out of the dynamic options.
     *
     * Criteria: current action, bodily and emotional state, who is present, and the place.
     */
    public static DecisionQuestion crowdQuestion(Map<String, String> candidates) {
        return DecisionQuestion.choice(
                "Judge which action the character is most likely to take right now (pick one):"
                        + " weigh what she is doing, her bodily and emotional state, who is around and where she is;"
                        + " keeping the current action is the most common, resting or talking to someone happens now and then.",
                candidates);
    }

    // ==================== 3 social willingness (boolean, decision_social_willingness v2) ====================

    /**
     * Whether the character will stop what she is doing and answer right now.
     *
     * Criteria: tired, low, busy, stranger or cold relationship, wrong setting means no; energy,
     * interest, a warm relationship, a fitting setting means yes.
     */
    public static DecisionQuestion willingnessQuestion() {
        return DecisionQuestion.bool(
                "Judge whether the character is willing to stop what she is doing to answer or join in:"
                        + " tired / low mood / busy / the other one is a stranger or a cold acquaintance / the setting is wrong"
                        + " -> not willing;"
                        + " has energy / interested / on good terms / fitting setting -> willing.",
                "not willing (tired / low / busy / stranger or cold / wrong setting)",
                "willing (has energy / interested / on good terms / fitting setting)");
    }
}
