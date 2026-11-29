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

package com.holzyn.actor.life.memory.recall;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 未完成抽取：只认明确句式，不把日常行动当成承诺。
 */
class LifeOpenLoopExtractorTest {

    private static final long NOW = 10 * 86400L;

    @Test
    @DisplayName("答应 + 你 → 开一条 promise，并带对方名字")
    void extractsPromiseToPlayer() {
        List<LifeOpenLoopDraft> drafts = LifeOpenLoopExtractor.extract(
                "我答应你，明天带你去集市。", List.of(), NOW);
        assertEquals(1, drafts.size());
        assertEquals("promise", drafts.get(0).kind());
        assertTrue(drafts.get(0).what().contains("答应"));
        assertEquals(NOW + 86400L, drafts.get(0).dueGameSecond());
    }

    @Test
    @DisplayName("答应 + 已知人名 → 记住跟谁有关")
    void extractsPromiseToKnownPerson() {
        List<LifeOpenLoopDraft> drafts = LifeOpenLoopExtractor.extract(
                "保证给沈砚留一壶酒。", List.of("沈砚"), NOW);
        assertEquals(1, drafts.size());
        assertEquals("沈砚", drafts.get(0).withName());
    }

    @Test
    @DisplayName("欠/借 → debt；别告诉 → secret；没完 → grudge")
    void extractsDebtSecretAndGrudge() {
        assertEquals("debt", LifeOpenLoopExtractor.extract("我还欠你三枚铜钱。", List.of(), NOW).get(0).kind());
        assertEquals("secret", LifeOpenLoopExtractor.extract("这事别告诉旁人。", List.of(), NOW).get(0).kind());
        assertEquals("grudge", LifeOpenLoopExtractor.extract("这笔账我记着，没完。", List.of(), NOW).get(0).kind());
    }

    @Test
    @DisplayName("没有对方的承诺、以及普通行动，不产生条目")
    void ignoresEverydayActionsAndSoloIntentions() {
        assertTrue(LifeOpenLoopExtractor.extract("我要去集市买米。", List.of(), NOW).isEmpty());
        assertTrue(LifeOpenLoopExtractor.extract("今天天气不错。", List.of(), NOW).isEmpty());
        assertTrue(LifeOpenLoopExtractor.extract("他答应过自己不再喝酒。", List.of(), NOW).isEmpty());
    }

    @Test
    @DisplayName("回顾既有承诺不是新承诺：『我沈砚秋答应的』不开条目")
    void ignoresPromiseRecap() {
        assertTrue(LifeOpenLoopExtractor.extract(
                "我沈砚秋答应的，自然是我应承过的事，旁的没提半个字。", List.of("沈砚秋"), NOW).isEmpty());
    }

    @Test
    @DisplayName("不带『答应』二字的自然承诺也认：『药我替你送』")
    void extractsNaturalCommitment() {
        List<LifeOpenLoopDraft> drafts = LifeOpenLoopExtractor.extract("药我替你送。", List.of(), NOW);
        assertEquals(1, drafts.size());
        assertEquals("promise", drafts.get(0).kind());
    }

    @Test
    @DisplayName("同一句话只归一类，且重复句子不重复开")
    void deduplicatesWithinText() {
        List<LifeOpenLoopDraft> drafts = LifeOpenLoopExtractor.extract(
                "我答应你明天来。我答应你明天来。", List.of(), NOW);
        assertEquals(1, drafts.size());
    }

    @Test
    @DisplayName("约定时刻：后天=+2 天，三天后=+3 天")
    void resolvesRelativeDueDate() {
        assertEquals(NOW + 2 * 86400L,
                LifeOpenLoopExtractor.extract("我答应你后天来。", List.of(), NOW).get(0).dueGameSecond());
        assertEquals(NOW + 3 * 86400L,
                LifeOpenLoopExtractor.extract("我保证三天后还你。", List.of(), NOW).get(0).dueGameSecond());
    }
}
