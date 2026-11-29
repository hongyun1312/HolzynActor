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

package com.holzyn.actor.domain.companion.persona;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 「你说过……」的证据闸门：真复述放行，编造的往事拦下。
 *
 * <p>用例直接取实测里的原句：call 79 的「你说过小时候停电，缩在被子里不敢动」在 48 轮用户输入里
 * 一个字都没有，却被当成他讲过的事说出来；而「你说过你养了只猫」是有据的（他确实说过）。
 * 闸门要能同时判对这两句，否则要么放过谎话，要么把真记得的话也删掉。</p>
 */
class CompanionClaimGuardTest {

    @Test
    @DisplayName("编造的往事：找不到原话片段就判为无据")
    void catchesFabricatedPast() {
        String claim = CompanionClaimGuard.firstUnsupportedClaim(
                "你说过小时候停电，缩在被子里不敢动。", "我今天加班到九点，领导还在群里@我");
        assertTrue(claim.startsWith("你说过"), "应命中整句断言，实际=" + claim);
    }

    @Test
    @DisplayName("真复述：原话片段能在证据里找到就放行")
    void allowsGroundedRecall() {
        assertEquals("", CompanionClaimGuard.firstUnsupportedClaim(
                "你说过你养了只猫，叫豆豆。", "我养了只猫，叫豆豆"));
        assertEquals("", CompanionClaimGuard.firstUnsupportedClaim(
                "你说过你怕黑。", "其实我怕黑，从小就怕"));
    }

    @Test
    @DisplayName("两字虚词不算证据：「今天」这种片段不能让任何断言都过关")
    void genericBigramIsNotEvidence() {
        assertTrue(!CompanionClaimGuard.firstUnsupportedClaim(
                "你说过今天特别累。", "今天好热，我不想出门").isEmpty());
    }

    @Test
    @DisplayName("没有引用标记的话不拦（她的心情、天气不需要证据）")
    void ignoresPlainSentences() {
        assertEquals("", CompanionClaimGuard.firstUnsupportedClaim(
                "今天外面风好大，我懒得动。", "我今天加班"));
    }

    @Test
    @DisplayName("只丢掉无据的那一段，其余照发")
    void filtersOnlyOffendingSegment() {
        CompanionClaimGuard.Filtered filtered = CompanionClaimGuard.filter(
                List.of("唔？", "你说过小时候停电，缩在被子里不敢动", "今天早点睡吧"),
                "我今天加班到九点");
        assertEquals(List.of("唔？", "今天早点睡吧"), filtered.kept());
        assertEquals(1, filtered.dropped().size());
    }

    @Test
    @DisplayName("「你说过」这四个字本身不算证据（只比对标记之后的内容）")
    void markerItselfIsNotEvidence() {
        String claim = CompanionClaimGuard.firstUnsupportedClaim("你说过你老家下雪了。", "你说过");
        assertFalse(claim.isEmpty(), "只凭标记本身不该让断言过关");
    }

    @Test
    @DisplayName("全部被丢掉时要能识别出来（调用方据此走兜底）")
    void reportsEmptyWhenEverythingDropped() {
        CompanionClaimGuard.Filtered filtered = CompanionClaimGuard.filter(
                List.of("你说过你老家下雪了"), "我今天加班到九点");
        assertTrue(filtered.empty());
    }
}
