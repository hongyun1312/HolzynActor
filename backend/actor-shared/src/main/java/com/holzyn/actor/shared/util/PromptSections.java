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
 * Section headers shared by the code that assembles prompts by hand.
 *
 * Two properties matter more than readability here, and both are load-bearing:
 *
 * - A header that two modules render must be byte-identical, or the stable prefix splits at that
 *   header and the server-side cache stops matching. One constant makes the wording identical by
 *   construction instead of by review.
 * - A header that {@code PromptSegments} must recognise has to stay inside the bracket pattern it
 *   matches: full-width brackets, at most 19 characters inside, no newline. Longer English names
 *   silently fall out of the dedupe and the same segment gets injected twice.
 *
 * Headers that appear at exactly one call site stay inline there: a constant nobody shares is just
 * an extra indirection to read through.
 *
 * Module: shared (text constants)
 */
public final class PromptSections {

    /** Header for the L1 hot buffer: what the character is in the middle of right now. */
    public static final String WORKING_FOCUS = "【Working focus】";

    /** Header for recalled long-term memories. */
    public static final String LONG_TERM_MEMORY = "【Long-term memory】";

    /** Header for the short-term buffer of a character's own recent experience. */
    public static final String SHORT_TERM_MEMORY = "【Short-term memory】";

    /** Header for traits that settled over time rather than being recalled as events. */
    public static final String SETTLED_PATTERNS = "【Settled patterns】";

    /** Header for the project-level chronicle every character knows. */
    public static final String WORLD_CHRONICLE = "【World chronicle】";

    /** Header for chronicle entries framed as rumour the character heard. */
    public static final String WORLD_NEWS = "【World news】";

    /** Header for recent changes of world entities around the character. */
    public static final String WORLD_CHANGES = "【World changes】";

    /** Header for the compressed summary of earlier conversations. */
    public static final String EARLIER_TALK = "【Earlier talk】";

    /** Header for the material handed to the reflection pass. */
    public static final String FOR_REFLECTION = "【For reflection】";

    /**
     * Transport marker carried by memory rows written from an experienced event.
     *
     * Rows written before the instruction layer was English still carry the Chinese marker, so
     * readers must accept both; {@link NarrativeTexts} owns that tolerance.
     */
    public static final String EXPERIENCE_MARK = "【Experience】";

    /** Transport marker carried by memory rows written from a world evolution event. */
    public static final String EVOLUTION_MARK = "【Evolution】";

    /** Transport marker carried by memory rows written from a world event. */
    public static final String WORLD_EVENT_MARK = "【World event】";

    /**
     * Prefix of the persisted character-detail anchor block.
     *
     * Written into the character {@code detail} column at generation time and parsed back by the
     * context injector, so the reader accepts the historical Chinese form as well.
     */
    public static final String CHARACTER_ANCHOR = "【Character anchor】";

    /** Header for the environment change of a staged scene. */
    public static final String ENVIRONMENT = "【Environment】";

    /** Header that closes a staged conversation. */
    public static final String CLOSING = "【Closing】";

    /** Header of a staged re-enactment of a world event. */
    public static final String STAGING = "【Staging】";

    /** Header that introduces the current world state inside a staged prompt. */
    public static final String WORLD_STATE = "【World state】";

    /** Decision input: the instruction block that frames the judgement. */
    public static final String DECISION_INSTRUCTIONS = "【Instructions】";

    /** Decision input: the acting character's card. */
    public static final String DECISION_CHARACTER = "【Character card】";

    /** Decision input: the situation being judged. */
    public static final String DECISION_SITUATION = "【This situation】";

    /** Decision input: the behaviour guardrails. */
    public static final String DECISION_GUARDRAILS = "【Guardrails】";

    /** Decision input: the output contract. */
    public static final String DECISION_CONTRACT = "【Output contract】";

    /** Compact decision input: the world line. */
    public static final String COMPACT_WORLD = "【World】";

    /** Compact decision input: the character line. */
    public static final String COMPACT_CHARACTER = "【Character】";

    /** Compact decision input: the situation. */
    public static final String COMPACT_SITUATION = "【Situation】";

    /** Compact decision input: the constraint line. */
    public static final String COMPACT_CONSTRAINT = "【Constraint】";

    /** Header of the character profile block injected before a decision. */
    public static final String CHARACTER_PROFILE = "【Character profile】";

    /** Header of the facts block the character currently knows. */
    public static final String WHAT_I_KNOW = "【What I know】";

    /** Header of the block listing what the character has just done. */
    public static final String WHAT_YOU_DID = "【What you just did】";

    /** Header of the goals the character is stuck on. */
    public static final String STALLED_GOALS = "【Stalled goals】";

    /** Header of the theory-of-mind inference block. */
    public static final String INFERENCE_DEPTH = "【Inference depth】";

    /** Header of the outlook block describing where the world is heading. */
    public static final String WORLD_OUTLOOK = "【World outlook】";

    /** Header of the commitments the character still owes someone. */
    public static final String OPEN_COMMITMENTS = "【Open commitments】";

    /** Header of the current goal in planning input. */
    public static final String CURRENT_GOAL = "【Current goal】";

    /** Header of the day's plan in planning input. */
    public static final String TODAYS_PLAN = "【Today's plan】";

    /** Header of the task requirements in a generation prompt. */
    public static final String TASK_REQUIREMENTS = "【Task requirements】";

    /** Header of a character's self-appraisal block. */
    public static final String SELF_APPRAISAL = "【Self-appraisal】";

    /** Header of a place-preference block. */
    public static final String PLACE_PREFERENCE = "【Place preference】";

    /** Header of an environment-constraint block. */
    public static final String ENV_CONSTRAINTS = "【Env constraints】";

    /** Header of the stimulus block that triggers a reaction. */
    public static final String STIMULUS = "【Stimulus】";

    /** Header of the request that frames what the model must decide. */
    public static final String DECISION_REQUEST = "【Decision request】";

    /** Header of a crowd member's inference block. */
    public static final String MEMBER_INFERENCE = "【Member inference】";

    /** Header of a short-lived behavioural noise block. */
    public static final String STATE_RIPPLE = "【State ripple】";

    /** Header of the membership and duty block of a meso-level group. */
    public static final String GROUP_STANDING = "【Group standing】";

    /** Header that separates genuine feeling from the feeling shown. */
    public static final String INSIDE_VS_SHOWN = "【Inside vs shown】";

    /** Header of the worldbook entries that matched the current exchange. */
    public static final String WORLDBOOK = "【Worldbook entry】";

    /** Header of the solitude block. */
    public static final String ALONE = "【Alone】";

    /** Header of knowledge that settled into durable facts. */
    public static final String LESSONS_KEPT = "【Lessons kept】";

    /** Header of the summary carried into a compression request. */
    public static final String EXISTING_SUMMARY = "【Existing summary】";

    /** Header of the messages queued for compression. */
    public static final String TO_COMPRESS = "【To compress】";

    /** Header of the account facts shown to the model. */
    public static final String ABOUT_USER = "【About the user】";

    /** Header of the current exchange inside a situation digest. */
    public static final String THIS_EXCHANGE = "【This exchange】";

    /** Header of the list of people present. */
    public static final String PRESENT = "【Present】";

    /** Header of the scene block in a dialogue context. */
    public static final String SCENE = "【Scene】";

    /** Header of the gist of what others just said. */
    public static final String JUST_NOW = "【Just now】";

    /** Header of the block that pins the current hour of the in-game day. */
    public static final String THIS_HOUR = "【This hour】";

    /** Header of the environment block in a perception injection. */
    public static final String CURRENT_ENV = "【Current environment】";

    /** Header of the macro-level climate block (prices, powers, public opinion). */
    public static final String MACRO_CLIMATE = "【Macro climate】";

    /** Header of the cost-of-living block. */
    public static final String COST_OF_LIVING = "【Cost of living】";

    /** Header of the behavioural hint derived from the weekday and the daypart. */
    public static final String TIME_RHYTHM = "【Time rhythm】";

    /** Header of the block describing what can plausibly happen to a character right now. */
    public static final String CAN_HAPPEN_NOW = "【Can happen now】";

    /** Header of the running summary of the conversation. */
    public static final String DIALOGUE_SUMMARY = "【Dialogue so far】";

    /** Header of the frozen moment a dialogue is anchored to. */
    public static final String FROZEN_MOMENT = "【Frozen moment】";

    /** Header of the author note steering the tone of a session. */
    public static final String AUTHOR_NOTE = "【Author note】";

    /** Header of a world setting block. */
    public static final String WORLD_SETTING = "【World setting】";

    /** World setting section: geography. */
    public static final String GEOGRAPHY = "【Geography】";

    /** World setting section: factions and allegiances. */
    public static final String FACTIONS = "【Factions】";

    /** World setting section: rules that govern the world. */
    public static final String RULES = "【Rules】";

    /** World setting section: customs and culture. */
    public static final String CULTURE = "【Culture】";

    /** World setting section: history. */
    public static final String HISTORY = "【History】";

    /** World setting section: the free-form remainder of the setting. */
    public static final String FULL_WORLD = "【Full world】";

    /** Header of a task statement. */
    public static final String TASK = "【Task】";

    /** Header of the output constraints of a generation prompt. */
    public static final String OUTPUT_RULES = "【Output rules】";

    private PromptSections() {
    }
}
