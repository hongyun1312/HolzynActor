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

package com.holzyn.actor.domain.growth.stage;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Default data for the stage gates.
 *
 * The tables are seeded from this class on startup when {@code actor_growth_stage_gate} and
 * {@code actor_growth_stage_constraint} are empty; afterwards the table wins and this class is only
 * the fallback, so hot edits always take precedence.
 *
 * Capability gates follow the stage table of the design document:
 * - INFANT: nothing (no language, no walking, no reasoning).
 * - TODDLER: language on (dialogue output), everything else off.
 * - CHILD: concrete reasoning (no abstract reasoning), can learn and retain knowledge.
 * - ADOLESCENT: abstract reasoning, testing authority and romance open, but no long-term planning
 *   (horizon of 30 days or less), no marriage, children, money or night watch.
 * - YOUTH: everything except passing down a legacy; PRIME and MIDDLE: everything.
 * - ELDER: cognition and speech kept, birth, heavy labour, travel, night watch, fighting and
 *   child rearing forbidden.
 * - ANCIENT: only speech, judgement and legacy kept; all heavy labour, solo travel, night watch,
 *   money handling and new skills forbidden.
 * - DECEASED: nothing (out of the simulation).
 */
public final class GrowthStageDefaults {

    private GrowthStageDefaults() {
    }

    /**
     * Ability gates per stage, keyed by stage then ability, each row carrying the allowed flag and the
     * prompt sentence.
     *
     * Each stage lists only what it adds on top of the previous one; seeding merges the chain into a
     * full list. Growth is cumulative, so no stage ever takes an ability away.
     */
    public static Map<String, Map<String, GateRow>> abilityGates() {
        Map<String, Map<String, GateRow>> m = new LinkedHashMap<>();
        m.put("TODDLER", Map.of(
                "DIALOGUE_OUTPUT", GateRow.allow("can speak in short phrases and ask for what she needs")));
        m.put("CHILD", Map.of(
                "SEMANTIC_KNOWLEDGE_WRITE", GateRow.allow("can remember what she has lived through and tell it"),
                "SKILL_ACQUISITION", GateRow.allow("can learn letters, numbers, farm work and other new skills")));
        m.put("ADOLESCENT", Map.of(
                "ABSTRACT_REASONING", GateRow.allow("can reason about cause and effect, and about what might happen"),
                "SELF_IDENTITY_REFLECTION", GateRow.allow("starts to wonder who she is and who she wants to become"),
                "AUTHORITY_CHALLENGE", GateRow.allow("questions and tests the decisions of elders and superiors"),
                "EMOTIONAL_REGULATION", GateRow.allow("starts trying to hold her feelings in, not steady yet"),
                "ROMANTIC_RELATIONSHIP", GateRow.allow("can feel drawn to someone her own age and try to say it"),
                "CAREGIVING", GateRow.allow("can help watch over small children and the sick")));
        m.put("YOUTH", Map.of(
                "LONG_TERM_PLANNING", GateRow.allow("can plan months or years ahead and keep to it"),
                "MARRIAGE", GateRow.allow("can marry and keep the marriage"),
                "REPRODUCTION", GateRow.allow("can have children"),
                "HEAVY_LABOR", GateRow.allow("can carry loads, clear land, fell trees and do other heavy work"),
                "LONG_DISTANCE_TRAVEL", GateRow.allow("can travel alone and keep going through the night"),
                "NIGHT_WATCH", GateRow.allow("can patrol and keep watch at night"),
                "COMBAT", GateRow.allow("can fight, defend herself and use force"),
                "FINANCIAL_CONTROL", GateRow.allow("can keep accounts and decide what to spend"),
                "CHILD_REARING", GateRow.allow("can raise and teach children"),
                "STABLE_RELATIONSHIP_JUDGMENT", GateRow.allow("can judge whether a long relationship will hold")));
        m.put("PRIME", Map.of(
                "LEGACY_TRANSFER", GateRow.allow("can pass experience and property down to the young")));
        // MIDDLE adds nothing over PRIME: the body curve and the soft constraints carry the decline.
        return m;
    }

    /** One ability gate row: whether the ability is allowed, plus the sentence injected into prompts. */
    public record GateRow(boolean allowed, String promptText) {
        public static GateRow allow(String prompt) {
            return new GateRow(true, prompt);
        }

        public static GateRow deny(String prompt) {
            return new GateRow(false, prompt);
        }
    }

    /**
     * Default behaviour constraints per stage.
     *
     * A hard row is an absolute prohibition and goes into the forbidden list; a soft row is a
     * tendency and goes into the prompt injection block as guidance.
     */
    public static Map<String, List<ConstraintRow>> constraints() {
        Map<String, List<ConstraintRow>> m = new LinkedHashMap<>();
        m.put("INFANT", rows(List.of(
                ConstraintRow.hard("不会说话、不会走路、不能自主进食固体食物、不能离开照护者独立行动",
                        "You are an infant in arms: you cannot talk or walk, you can only cry, babble and reach up to be held,"
                                + " and everything you do depends on whoever cares for you"),
                ConstraintRow.soft("对陌生人有怯生反应，饿了/困了会哭闹", "sleepiness and hunger come out as crying"))));
        m.put("TODDLER", rows(List.of(
                ConstraintRow.hard("不能独立远行、不能进行重体力、不能长时间独处",
                        "You are a small child: you cannot go far alone and cannot do heavy work"),
                ConstraintRow.soft("语言稚嫩简短，自我中心，时间感只有「今天/现在」",
                        "your words are short and plain, you say whatever comes into your head, and \"later\" does not mean much to you"))));
        m.put("CHILD", rows(List.of(
                ConstraintRow.hard("不能婚育、不能掌财、不能守夜、不能独自远行",
                        "You are a child of school age: marrying, having children, keeping money and travelling alone are not yours"),
                ConstraintRow.soft("具体推理为主，好动，重视同伴的看法，时间视野约一周",
                        "you think in concrete things, you are always moving, and what your playmates think matters most"))));
        m.put("ADOLESCENT", rows(List.of(
                ConstraintRow.hard("不能婚育（未及笄/束发）、不能掌财、不能守夜远行、不能承担重体力",
                        "You are not yet grown: marrying, having children, keeping money, night watch and heavy work are all forbidden"),
                ConstraintRow.soft("情绪起伏大、易冲动、重视同伴评价；时间视野不超过一个月",
                        "your feelings rise and fall fast, you act on impulse, and you care a great deal how your age mates see you"))));
        m.put("YOUTH", rows(List.of(
                ConstraintRow.soft("体力充沛、敢闯敢冒险，正是闯荡与成家的年纪",
                        "you are young and strong, full of energy and ready to take chances"))));
        m.put("PRIME", rows(List.of(
                ConstraintRow.soft("家业责任最重，行事稳重，体力仍保持高位",
                        "you are in your prime and carry the household, steady in what you say and do"))));
        m.put("MIDDLE", rows(List.of(
                ConstraintRow.soft("体能开始下降，不宜长期高强度劳作；长程规划与经验是强项",
                        "you are middle aged: heavy work starts to wear you down, but your judgement and long view are surer than when you were young"))));
        m.put("ELDER", rows(List.of(
                ConstraintRow.hard("不得进行重体力劳作（挑担/垦荒/伐木）、不得连夜赶路远行、不得守夜",
                        "You are old: heavy labour, travelling through the night and night watch are all forbidden"),
                ConstraintRow.soft("感官退化（视物不清/耳背），午间需小憩，把重活交给后辈",
                        "your eyes are dim and your hearing is dull, you rest at noon, and the heavy work is left to the young"))));
        m.put("ANCIENT", rows(List.of(
                ConstraintRow.hard("不得独自行远路、不得守夜劳作、不得独自涉水攀高、需人照护",
                        "You are very old: no travelling far alone, no night work, no wading or climbing, and someone must look after you"),
                ConstraintRow.soft("认知时而恍惚，久坐易乏，宜在村内就近活动",
                        "your mind wanders at times and sitting too long tires you, so you keep close to the village"))));
        m.put("DECEASED", rows(List.of(
                ConstraintRow.hard("已不在人世：不能行动、不能说话、不能参与世界运行",
                        "You are no longer alive: you do not act, you do not speak, you live only in other people's memory and in the chronicle"))));
        return m;
    }

    private static List<ConstraintRow> rows(List<ConstraintRow> list) {
        return List.copyOf(list);
    }

    /** One constraint row: the kind, the stored description, and the sentence injected into prompts. */
    public record ConstraintRow(String kind, String content, String promptText) {
        public static ConstraintRow hard(String content, String prompt) {
            return new ConstraintRow(GrowthStageConstraint.KIND_HARD, content, prompt);
        }

        public static ConstraintRow soft(String content, String prompt) {
            return new ConstraintRow(GrowthStageConstraint.KIND_SOFT, content, prompt);
        }
    }

    /** Expand the defaults into the full ability list per stage (cumulative from TODDLER up). */
    public static Map<String, List<String>> allowedAbilityByStage() {
        Map<String, Map<String, GateRow>> gates = abilityGates();
        Map<String, List<String>> out = new LinkedHashMap<>();
        List<String> acc = new ArrayList<>();
        for (GrowthStage stage : GrowthStage.values()) {
            if (stage == GrowthStage.INFANT) {
                out.put(stage.name(), List.of());
                continue;
            }
            if (stage == GrowthStage.DECEASED) {
                out.put(stage.name(), List.of());
                continue;
            }
            Map<String, GateRow> rows = gates.getOrDefault(stage.name(), Map.of());
            for (String ability : rows.keySet()) {
                if (!acc.contains(ability)) {
                    acc.add(ability);
                }
            }
            out.put(stage.name(), new ArrayList<>(acc));
        }
        return out;
    }
}
