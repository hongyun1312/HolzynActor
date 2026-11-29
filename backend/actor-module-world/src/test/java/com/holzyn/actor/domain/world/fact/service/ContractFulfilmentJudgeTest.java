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

package com.holzyn.actor.domain.world.fact.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 承诺履行判定器单测（D33）。
 *
 * <p>覆盖：真实兑现被认出来、只沾了同一个地名不被误认、否定交付否决、
 * 承诺人提取（parties[0]）、以及「全都没做」时返回空。</p>
 */
class ContractFulfilmentJudgeTest {

    @Test
    @DisplayName("实测原句：豆腐承诺被「留出来端给旅行者」兑现")
    void realPromiseMatchedByRealAction() {
        Optional<String> hit = ContractFulfilmentJudge.match(
                "明日头一板豆腐给旅行者留着，点上卤水。",
                List.of("在院子里晒了会儿太阳。", "把第一板豆腐留出来，端给旅行者。"));
        assertTrue(hit.isPresent(), "应当认出兑现的那一句");
        assertTrue(hit.get().contains("豆腐"));
    }

    @Test
    @DisplayName("只共享地点/人等泛词不算履行（相似度不足）")
    void sharedTopicWordsOnlyNotMatched() {
        Optional<String> hit = ContractFulfilmentJudge.match(
                "明日头一板豆腐给旅行者留着，点上卤水。",
                List.of("给旅行者端来一碗热水。"));
        assertFalse(hit.isPresent(), "没有豆腐相关的内容，不能判履行");
    }

    @Test
    @DisplayName("否定交付（没给/忘了留）一律否决")
    void negatedDeliveryRejected() {
        Optional<String> hit = ContractFulfilmentJudge.match(
                "明日头一板豆腐给旅行者留着，点上卤水。",
                List.of("今日豆腐没给旅行者留，忘了。"));
        assertFalse(hit.isPresent(), "说了没做不能记成履行");
    }

    @Test
    @DisplayName("太短的承诺不做判定（「好」「行」没有可比内容）")
    void tooShortPromiseIgnored() {
        assertFalse(ContractFulfilmentJudge.match("好。", List.of("把豆腐留给旅行者。")).isPresent());
    }

    @Test
    @DisplayName("承诺人取 parties[0]；缺失/空数组返回空串")
    void promisorParsedFromParties() {
        assertEquals("npc:3", ContractFulfilmentJudge.promisorOf(
                "{\"parties\":[\"npc:3\",\"npc:12\"],\"terms\":\"留豆腐\"}"));
        assertEquals("", ContractFulfilmentJudge.promisorOf("{\"parties\":[],\"terms\":\"x\"}"));
        assertEquals("", ContractFulfilmentJudge.promisorOf(null));
        assertEquals("", ContractFulfilmentJudge.promisorOf("{\"terms\":\"x\"}"));
    }

    @Test
    @DisplayName("空输入安全返回空（不抛）")
    void emptyInputsSafe() {
        assertFalse(ContractFulfilmentJudge.match(null, List.of("留豆腐")).isPresent());
        assertFalse(ContractFulfilmentJudge.match("留豆腐", List.of()).isPresent());
        assertFalse(ContractFulfilmentJudge.match("留豆腐", null).isPresent());
    }
}
