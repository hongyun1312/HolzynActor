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

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Contract tests for the speech-habit rules and the repeat scan.
 *
 * The samples come from a real nine-turn conversation: the count started at the second turn
 * ("the second time was wilder than the first"), then the same coin-bag and short-jacket sentences
 * came back every turn. Both are what this class has to catch without a model call.
 */
class SpeechHabitTest {

    private static final String COUNTED_ROUND = "第二回比头一回野，我里头自己会吸了。";

    private static final String COUNTED_ACTS = "一、二、三……三下就全散了。";

    private static final String COUNT_TALK = "数到几了？我数不清了。";

    private static final String COIN_LINE = "铜钱布袋压在身下，硬邦邦地硌着，硌着才知这不是梦。";

    private static final String COIN_LINE_AGAIN = "铜钱布袋压在身下硌得慌，短褂还在树根上搁着。";

    @Test
    void numbersRoundsSpotsRoundLabelsAndSpokenTallies() {
        assertTrue(SpeechHabit.numbersRounds(COUNTED_ROUND), "第 N 回 属于轮次编号");
        assertTrue(SpeechHabit.numbersRounds(COUNTED_ACTS), "一、二、三 是在数动作");
        assertTrue(SpeechHabit.numbersRounds(COUNT_TALK), "谈论数到几也是报数");
    }

    @Test
    void numbersRoundsLeavesWorldFactsAlone() {
        assertFalse(SpeechHabit.numbersRounds("三斤鱼二十文，秤星那一分我抹了。"), "价钱斤两不是数数");
        assertFalse(SpeechHabit.numbersRounds(""));
        assertFalse(SpeechHabit.numbersRounds(null));
    }

    @Test
    void alreadySaidStaysSilentWhenNothingRepeats() {
        assertEquals("", SpeechHabit.alreadySaid(List.of(
                "风大，进屋说话罢。",
                "你那船今早几时靠的埠头？")));
    }

    @Test
    void alreadySaidNamesTheRepeatedProp() {
        String block = SpeechHabit.alreadySaid(List.of(COIN_LINE, COIN_LINE_AGAIN));
        assertTrue(block.startsWith("[Do not reuse]"), "段头必须明确是禁复用");
        assertTrue(block.contains("铜钱布袋压在身下"), "应点名反复出现的道具句");
        assertTrue(block.contains("no same prop"), "应说明换道具、换句形");
    }

    @Test
    void alreadySaidKeepsAtMostThreeFragments() {
        String block = SpeechHabit.alreadySaid(List.of(
                COIN_LINE + "汗从颈子流下去。",
                COIN_LINE_AGAIN + "汗从颈子流下去。",
                "铜钱布袋压在身下。"));
        long named = block.lines().filter(line -> line.startsWith("- ")).count();
        assertTrue(named <= 3, "最多点名三条：" + named);
    }

    @Test
    void alreadySaidNeedsTwoLines() {
        assertEquals("", SpeechHabit.alreadySaid(List.of(COIN_LINE)));
        assertEquals("", SpeechHabit.alreadySaid(List.of()));
    }

    @Test
    void repeatsEarlierSeesLongSharedStretches() {
        assertTrue(SpeechHabit.repeatsEarlier("铜钱布袋压在身下，硬邦邦地硌着。", List.of(COIN_LINE)),
                "十二字以上的重合视为同一句");
        assertFalse(SpeechHabit.repeatsEarlier("风大，进屋说话罢。", List.of(COIN_LINE_AGAIN)));
        assertFalse(SpeechHabit.repeatsEarlier("风大", List.of()));
    }

    @Test
    void rulesCoverTheFourLimits() {
        String rules = SpeechHabit.dialogueRules();
        assertTrue(rules.contains("Never number your turns"), "禁轮次编号");
        assertTrue(rules.contains("At most one dialect word"), "口音配额");
        assertTrue(rules.contains("Do not reuse a sentence"), "禁复用旧句");
        assertTrue(rules.contains("Do not escalate"), "禁逐轮升级");
        assertTrue(rules.contains("once in a scene at most"), "口头禅整场一两次");
    }
}
