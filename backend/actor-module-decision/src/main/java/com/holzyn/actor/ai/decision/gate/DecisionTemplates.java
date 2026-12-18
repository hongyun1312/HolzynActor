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

package com.holzyn.actor.ai.decision.gate;

import com.holzyn.actor.ai.decision.DecisionQuestion;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Decision model judge layer: the runtime question templates.
 *
 * These are the instructions and criteria handed to the decision model, registered as
 * {@code decision_*} scenarios in PromptSpecRegistry. Every option description must stay
 * self-contained: the option text is what the model scores, so rewording it moves the index
 * the model reports.
 *
 * The templates are deliberately narrow. A 0.6B model cannot follow long social reasoning, so each
 * question is a structured situation plus a handful of explicit criteria, never a paragraph of
 * context. The social willingness and crowd choice questions reuse the A/B validated wording from
 * DecisionAbTemplates so runtime judging and offline evaluation stay comparable.
 */
public final class DecisionTemplates {

    private DecisionTemplates() {
    }

    // ==================== 1 social willingness gate (boolean, decision_social_willingness v2) ====================

    /**
     * Whether the character will stop what she is doing and answer right now.
     *
     * Criteria: tired, low, busy, stranger or cold relationship, wrong setting means no; energy,
     * interest, a warm relationship, a fitting setting means yes. Measured agreement 92.3%; the
     * escalation threshold is top1Prob 0.5.
     */
    public static DecisionQuestion socialWillingnessQuestion() {
        return DecisionQuestion.bool(
                "Judge whether the character is willing to stop what she is doing to answer or join in:"
                        + " tired / low mood / busy / the other one is a stranger or a cold acquaintance / the setting is wrong"
                        + " -> not willing;"
                        + " has energy / interested / on good terms / fitting setting -> willing.",
                "not willing (tired / low / busy / stranger or cold / wrong setting)",
                "willing (has energy / interested / on good terms / fitting setting)");
    }

    // ==================== 2 ordinary NPC action choice (choice, decision_crowd_decision v2) ====================

    /**
     * Fallback options always appended to the procedural set (crowd choice and space choice share
     * them). They guarantee at least two options and one low-weight legal option: real people mostly
     * keep doing what they were already doing.
     */
    public static Map<String, String> commonCrowdCandidates() {
        Map<String, String> c = new LinkedHashMap<>();
        c.put("continue_current", "keep doing what she is doing now");
        c.put("rest", "stop and rest for a while, let her mind wander");
        c.put("chat", "find someone to talk to");
        return c;
    }

    /**
     * Which action the character is most likely to take right now, out of the procedural options.
     *
     * Criteria: current action, bodily and emotional state, who is present, and the place.
     * "keep doing what she is doing now" is the common tendency; resting and talking to someone are
     * low frequency but legal. Samples are accepted directly, with no escalation threshold: the flat
     * distribution (entropy 1.96) is exactly how a real person decides small daily matters.
     */
    public static DecisionQuestion crowdQuestion(Map<String, String> candidates) {
        return DecisionQuestion.choice(
                "Judge which action the character is most likely to take right now (pick one):"
                        + " weigh what she is doing, her bodily and emotional state, who is around and where she is;"
                        + " keeping the current action is the most common, resting or talking to someone happens now and then.",
                candidates);
    }

    // ==================== 2.5 space candidate choice (space_decision, decision_space_* v2) ====================

    /**
     * Whether the precondition of one space candidate holds right now.
     *
     * Criteria: the hour, bodily and need state, who is present, weather and place in the situation
     * text. Facts already evaluated procedurally only reach this question as a semantic backstop.
     */
    public static DecisionQuestion spacePreconditionQuestion(String precondition) {
        return DecisionQuestion.bool(
                "Judge whether this precondition for the action holds right now: "
                        + precondition.trim()
                        + " - weigh the hour, bodily state, who is present, weather and place; the condition holds now means it is met.",
                "not met (the condition does not hold right now)",
                "met (the condition holds right now)");
    }

    /**
     * Which space action the character is most likely to take right now.
     *
     * Candidate descriptions carry their own tendency figure; that figure is context only, the model
     * decides the distribution. Samples are accepted directly, following the crowd choice precedent.
     */
    public static DecisionQuestion spaceActionQuestion(Map<String, String> candidates) {
        return DecisionQuestion.choice(
                "Judge which action the character is most likely to take right now (pick one):"
                        + " weigh what she is doing, her bodily and emotional state, the place, what is on her mind and who is around;"
                        + " keeping the current action is the most common, resting or talking to someone happens now and then;"
                        + " only pick what she could really do right now.",
                candidates);
    }

    // ==================== 3 romantic interest (boolean, decision_romance_attract v2) ====================

    /**
     * Whether the character has grown romantically interested in the candidate.
     *
     * Criteria: frequent contact, pleasant time together, high affection, matching temper means yes;
     * little contact, plain, ordinary affection means no. Off by default until it passes A/B
     * evaluation; when on, a boolean gate tolerates noise and a failure falls back to the local model.
     */
    public static DecisionQuestion romanceAttractQuestion() {
        return DecisionQuestion.bool(
                "Judge whether the character is romantically drawn to the candidate right now:"
                        + " frequent recent contact / pleasant time together / high affection / matching temper -> yes;"
                        + " little contact / plain / ordinary affection / clashing temper -> no.",
                "no (little contact / plain / ordinary affection / clashing temper)",
                "yes (frequent contact / pleasant time / high affection / matching temper)");
    }

    // ==================== 4 proposal (choice, decision_proposal v2) ====================

    /**
     * Whether the character proposes, waits, or ends the relationship.
     *
     * Criteria: how long they have been together, how the two of them fit. Mature feeling and a
     * fitting partner means propose; still unsure means wait; faded feeling and no prospect means end it.
     */
    public static DecisionQuestion proposalQuestion() {
        Map<String, String> c = new LinkedHashMap<>();
        c.put("propose", "the feeling is mature and the time has come, so propose");
        c.put("wait", "still unsure and the time has not come, so wait and see");
        c.put("give_up", "the feeling has faded with no prospect, so end the relationship");
        return DecisionQuestion.choice(
                "Judge where the character stands on this relationship (pick one):"
                        + " weigh how long they have been together, how they feel and how well they fit -"
                        + " mature feeling and the right moment -> propose; unsure or too early -> wait;"
                        + " faded feeling or no prospect -> end it.",
                c);
    }

    // ==================== 5 wish for a child (score, decision_fertility v2) ====================

    /**
     * How much the character wants a child right now, on three self-contained levels.
     *
     * Criteria: time married, children already born, age, settlement population.
     */
    public static DecisionQuestion fertilityQuestion() {
        return DecisionQuestion.score(
                "Judge which level comes closest to how much the character wants a child right now:"
                        + " newly married / no children yet / in her prime / the settlement needs people -> level 2 (strong);"
                        + " children already born / content to let it happen / settled as it is -> level 1 (ordinary);"
                        + " getting on in years / heavy burden / people enough already -> level 0 (weak).",
                List.of(
                        "weak (getting on in years / heavy burden / people enough, does not want one)",
                        "ordinary (children already born / content / settled, would not mind either way)",
                        "strong (newly married / no children yet / in her prime, wants one)"));
    }

    // ==================== 6 mask context (choice, decision_mask_context v2) ====================

    /**
     * Which social mask the character is wearing right now, out of eight situations.
     *
     * Criteria: public or private place, and who the other one is and how close. When several people
     * are present the caller asks once per person. Off by default until it passes A/B evaluation.
     */
    public static DecisionQuestion maskContextQuestion() {
        Map<String, String> c = new LinkedHashMap<>();
        c.put("before_authority", "before authority (village head, clan elder, master, official, any senior)");
        c.put("before_partner", "before a partner (spouse or lover, the most relaxed)");
        c.put("before_stranger", "before a stranger or outsider (unknown, keep guard up)");
        c.put("before_peer", "before a peer (same generation, familiar neighbour)");
        c.put("before_child", "before children or juniors (has to keep the senior manner)");
        c.put("before_rival", "before someone she resents (a grudge sits between them)");
        c.put("public_place", "a public place (shrine, market, street, field, people coming and going)");
        c.put("private_place", "a private place (home, room, bedroom, nobody watching)");
        return DecisionQuestion.choice(
                "Judge the setting and the person the character faces right now (pick the closest code):"
                        + " indoors at home or in a room -> private place; outside or with people around -> public place;"
                        + " the other one is judged by the literal description of who they are and how close.",
                c);
    }

    // ==================== 7 mask breach (boolean, decision_mask_breach v2) ====================

    /**
     * Whether a trigger has broken through the mask right now.
     *
     * Criteria: whether the situation text holds a trigger (a wound-related word, a forbidden topic,
     * drink). A hit means breach and a temporary drop in restraint; no hit means nothing happens. Off
     * by default until it passes A/B evaluation.
     */
    public static DecisionQuestion maskBreachQuestion() {
        return DecisionQuestion.bool(
                "Judge whether a trigger has broken the character's mask right now (the mask slips, feeling shows):"
                        + " the situation holds a forbidden or wound-related word, or she has been drinking -> breach;"
                        + " no trigger, everything as usual -> nothing happens.",
                "nothing happens (no trigger, mask holds)",
                "breach (a forbidden word or drink triggers it, feeling shows)");
    }

    // ==================== 8 conflict arbitration (choice, decision_negotiate v2) ====================

    /**
     * What the character does when someone else occupies the place she wanted.
     *
     * Criteria: whose need is greater, cost of waiting, alternatives. Off by default until it passes
     * A/B evaluation.
     */
    public static DecisionQuestion negotiateQuestion() {
        Map<String, String> c = new LinkedHashMap<>();
        c.put("proceed", "go to the place anyway (she needs it more, or will not give way)");
        c.put("wait", "wait and go later (she can wait until the other one is done)");
        c.put("yield", "let the other one have it (the other one needs it more, she is in no hurry)");
        c.put("redirect", "go somewhere else (another place serves her better)");
        return DecisionQuestion.choice(
                "Judge what the character does when someone else is occupying the place she wanted (pick one):"
                        + " weigh how urgent each of them is, the cost of waiting and the alternatives -"
                        + " more urgent -> go anyway; can wait -> wait and go later; the other one more urgent -> let them have it;"
                        + " a better place elsewhere -> go there instead.",
                c);
    }

    // ==================== 9 guard semantic review (boolean, decision_guard_semantic v2) ====================

    /**
     * Whether one output crosses the line: empty, repeated, off topic, or against the task.
     *
     * Off by default until it passes A/B evaluation.
     */
    public static DecisionQuestion guardSemanticQuestion() {
        return DecisionQuestion.bool(
                "Judge whether this output of the character crosses the line (empty / repeated / off topic / against the task):"
                        + " on topic, carries substance, follows the task -> fine;"
                        + " empty talk / repeats the previous line / off topic / breaks the task -> crosses the line.",
                "fine (on topic, carries substance, follows the task)",
                "crosses the line (empty talk / repeated / off topic / against the task)");
    }

    // ==================== 10 attention (attention, decision_lod_attention v2) ====================

    /**
     * How attentive the character is right now, on four levels.
     *
     * Criteria: current action, bodily and emotional state, who is present, what she has just seen.
     * This drives the cognitive LOD semantic channel next to the rule baseline.
     */
    public static DecisionQuestion attentionStateQuestion() {
        return DecisionQuestion.score(
                "Judge which level comes closest to the character's attention right now:"
                        + " absorbed in what she is doing, nothing else in mind -> level 3 (high);"
                        + " ordinary, thinking while working, on and off -> level 2 (middle);"
                        + " tired and distracted, bored, not really there -> level 1 (low);"
                        + " half asleep, mind empty, thinking of nothing -> level 0 (none).",
                List.of(
                        "none (half asleep / mind empty / thinking of nothing)",
                        "low (tired and distracted / bored / not really there)",
                        "middle (ordinary / thinking while working / on and off)",
                        "high (absorbed / nothing else in mind)"));
    }

    /**
     * How relevant one event is to the character, on four levels.
     *
     * Criteria: the content of the event against her identity, relationships, situation and interests.
     * This drives the event times NPC relevance channel: a high score raises attention and depth.
     */
    public static DecisionQuestion eventRelevanceQuestion(String eventText) {
        return DecisionQuestion.score(
                "Judge how relevant this event is to the character, and how much it deserves her notice: "
                        + eventText.trim()
                        + " - it concerns her own self or her closest people, or her livelihood and safety -> level 3 (high);"
                        + " a familiar neighbour, or indirectly related -> level 2 (middle);"
                        + " only heard about it, faintly involved -> level 1 (low);"
                        + " nothing to do with her at all -> level 0 (none).",
                List.of(
                        "none (nothing to do with her)",
                        "low (only heard about it / faintly involved)",
                        "middle (familiar neighbour / indirectly related)",
                        "high (her own self or closest people / livelihood and safety)"));
    }

    // ==================== 11 per tick micro decision (micro_decision, decision_micro_decision v2) ====================

    /**
     * What the character feel like doing right at this moment, out of six fixed options.
     *
     * Criteria: current action, body and mood, who is around. Real people mostly keep doing what they
     * were doing; drifting off, looking around, fidgeting, wanting to talk and getting up to move are
     * all legal low-weight options. The output feeds a low-frequency memory trace and, very rarely, an
     * interruption.
     */
    public static DecisionQuestion microIntentQuestion() {
        Map<String, String> c = new LinkedHashMap<>();
        c.put("continue_current", "keep doing what she is doing, nothing stirring inside");
        c.put("drift", "let her mind drift for a moment");
        c.put("look_around", "look around, watch the people and things nearby");
        c.put("fidget", "do some absent little thing (straighten a hem, tap the table, pace)");
        c.put("chat", "feel like finding someone to talk to");
        c.put("move_about", "feel like getting up and moving somewhere else");
        return DecisionQuestion.choice(
                "Judge what the character most feels like doing right now (pick one):"
                        + " weigh what she is doing, her bodily and emotional state, who is around;"
                        + " keeping the current action is the most common, the rest are passing impulses and all legal.",
                c);
    }

    // ==================== 12 space recompute trigger (space_trigger, decision_space_trigger v2) ====================

    /**
     * Whether one change deserves a fresh look at the space of actions available right now.
     *
     * Criteria: a clear mood drift, a relationship crossing a level, or a mask context switch changes
     * what she can do and how she leans, so it is worth recomputing; a small everyday wobble is not.
     * All three detection points hang off this question; a failure never blocks the tick.
     */
    public static DecisionQuestion spaceTriggerQuestion(String changeText) {
        return DecisionQuestion.bool(
                "Judge whether this change deserves a fresh look at the actions available to the character right now: "
                        + changeText.trim()
                        + " - a clear change that may alter what she can do and how she leans -> worth it;"
                        + " a small everyday wobble -> not worth it.",
                "not worth it (small everyday wobble, keep the current state)",
                "worth it (a clear change that may alter what she can do)");
    }

    // ==================== 13 persona shift (persona_shift, decision_shift_eval v2) ====================

    /**
     * How strongly the evidence supports a persona shift, on four levels.
     *
     * Criteria: the evidence set (recent experience, repeated behaviour, key events). The caller only
     * accepts a peaked distribution (top1Prob threshold) and otherwise re-asks the same question of
     * the larger model.
     */
    public static DecisionQuestion personaShiftEvidenceQuestion() {
        return DecisionQuestion.score(
                "Judge how strongly the evidence supports that the character's persona is shifting:"
                        + " much consistent evidence, repeated and reinforced, clear direction -> level 3 (strong);"
                        + " some first signs, consistent but not prominent -> level 2 (middle);"
                        + " one isolated case, vague, open to another reading -> level 1 (weak);"
                        + " no supporting evidence -> level 0 (none).",
                List.of(
                        "none (no supporting evidence)",
                        "weak (one isolated case / vague / open to another reading)",
                        "middle (some first signs / consistent but not prominent)",
                        "strong (much consistent evidence / repeated / clear direction)"));
    }

    /**
     * Which way the persona is shifting, out of three fixed options.
     *
     * Criteria: evidence pointing to more outgoing, open, agreeable and positive traits means positive;
     * more inward, closed, confrontational and negative means negative; contradictory or faint evidence
     * means unclear. The caller applies its own stage cap and magnitude clamp on top.
     */
    public static DecisionQuestion personaShiftDirectionQuestion() {
        Map<String, String> c = new LinkedHashMap<>();
        c.put("positive", "positive shift (more outgoing / open / agreeable / positive)");
        c.put("negative", "negative shift (more inward / closed / confrontational / negative)");
        c.put("unclear", "unclear direction (evidence contradictory or faint)");
        return DecisionQuestion.choice(
                "Judge the rough direction of the persona shift from this evidence set (pick one):"
                        + " evidence points to more outgoing, open, agreeable and positive -> positive;"
                        + " evidence points to more inward, closed, confrontational and negative -> negative;"
                        + " evidence contradictory or faint -> unclear.",
                c);
    }

    // ==================== 14 relationship delta (relation_delta, decision_relation_delta v2) ====================

    /**
     * How far one event moves the relationship between two characters, on four levels.
     *
     * Criteria: the event against how the two of them stand. The caller smooths affection and trust by
     * magnitude times direction.
     */
    public static DecisionQuestion relationDeltaMagnitudeQuestion() {
        return DecisionQuestion.score(
                "Judge how far this event moves the relationship between the two of them:"
                        + " a great kindness or a deep grudge, a turning point -> level 3 (large);"
                        + " real dealings, a clear improvement or worsening -> level 2 (middle);"
                        + " everyday dealings, slight effect -> level 1 (small);"
                        + " nothing of consequence, hardly any effect -> level 0 (none).",
                List.of(
                        "none (nothing of consequence / hardly any effect)",
                        "small (everyday dealings / slight effect)",
                        "middle (real dealings / clear improvement or worsening)",
                        "large (great kindness or deep grudge / turning point)"));
    }

    /**
     * Which way the event moves the relationship, out of three fixed options.
     *
     * Criteria: help, goodwill or a kindness done means improve; conflict, broken trust or harm means
     * worsen; no bearing or settled accounts means unchanged.
     */
    public static DecisionQuestion relationDeltaDirectionQuestion() {
        Map<String, String> c = new LinkedHashMap<>();
        c.put("improve", "improve (help / goodwill / kindness, the relationship gets better)");
        c.put("worsen", "worsen (conflict / broken trust / harm, the relationship gets worse)");
        c.put("unchanged", "unchanged (nothing of consequence, or accounts settled)");
        return DecisionQuestion.choice(
                "Judge whether this event makes the relationship better or worse (pick one):"
                        + " help, goodwill, a kindness -> improve; conflict, broken trust, harm -> worsen;"
                        + " nothing of consequence or accounts even -> unchanged.",
                c);
    }

    // ==================== 15 accident (accident, decision_accident v2) ====================

    /**
     * Whether the character runs into a small accident right now.
     *
     * Criteria: working somewhere dangerous, bad weather, weak health, exhaustion raise the chance, but
     * it stays a low probability event; ordinary activity means nothing happens. Off by default and
     * only live behind a debug switch; it may hurt health and feed world events but never kills.
     */
    public static DecisionQuestion accidentQuestion() {
        return DecisionQuestion.bool(
                "Judge whether the character runs into a small accident right now (a sprain, a knock, a chill, dropping something):"
                        + " working somewhere dangerous / bad weather / weak health / exhaustion -> possible, still unlikely;"
                        + " ordinary activity, everything as usual -> nothing happens.",
                "nothing happens (ordinary activity, everything as usual)",
                "a small accident (a likely cause such as dangerous work, bad weather, weakness or exhaustion)");
    }
}
