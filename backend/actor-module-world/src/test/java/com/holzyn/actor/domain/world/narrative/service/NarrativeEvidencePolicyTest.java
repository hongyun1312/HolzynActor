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

package com.holzyn.actor.domain.world.narrative.service;

import com.holzyn.actor.domain.world.narrative.entity.NarrativeBeat;
import com.holzyn.actor.domain.world.narrative.entity.NarrativeThread;
import com.holzyn.actor.shared.dto.world.WorldEventView;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NarrativeEvidencePolicyTest {

    @Test
    void selectsFocusedEvidenceAndMergesDuplicateRoundFamilies() {
        NarrativeThread thread = thread();
        NarrativeBeat beat = beat("5,6,7,8,9");
        List<WorldEventView> events = List.of(
                event(1L, "relation", "relation", "旧账好感变化", "", null, null),
                event(2L, "narrative", "director", "叙事节拍", "导演自己的事件", null, null),
                event(3L, "action", "action", "睡觉", "翻身继续睡", "{\"success\":false}", null),
                event(4L, "roleplay", "roleplay", "铁匠铺 · NPC 自发闲聊", "第 2 轮：众人交谈",
                        null, "roleplay:round:7:9:2"),
                event(5L, "dialog", "dialog", "对话 · 铁匠铺", "炉火映红街角，学徒低声说欠债该还了。",
                        null, "dialog:auto:conversation:9:2"),
                event(6L, "dialog", "dialog", "对话 · 铁匠铺", "炉火映红街角，学徒低声说欠债该还了。",
                        null, "dialog:auto:conversation:9:3"),
                event(7L, "fact", "fact", "码头新税", "码头新税激起商户不满，学徒的欠债更紧了。",
                        null, null),
                event(8L, "dialog", "dialog", "对话 · 铁匠铺", "（搓手）【私下盘算】铁匠铺的债。",
                        null, "dialog:auto:conversation:9:4"),
                event(9L, "world", "engine", "夜雨", "秋夜骤雨让码头停工。", null, null));

        List<WorldEventView> selected = NarrativeEvidencePolicy.select(events, beat, thread, 8);

        assertTrue(selected.size() <= 5);
        assertFalse(selected.stream().anyMatch(e -> "relation".equals(e.kind())));
        assertFalse(selected.stream().anyMatch(e -> e.id() == 2L));
        assertFalse(selected.stream().anyMatch(e -> e.id() == 3L));
        assertFalse(selected.stream().anyMatch(e -> e.id() == 4L), "same round prefers dialog summary");
        assertTrue(selected.stream().anyMatch(e -> e.id() == 5L || e.id() == 6L));
        assertEquals(1, selected.stream().filter(e -> e.id() == 5L || e.id() == 6L).count(), "near-duplicate text keeps one");
        assertTrue(selected.stream().anyMatch(e -> e.id() == 7L), "fact evidence survives");
    }

    @Test
    void capsEvidenceAndKeepsProgressEvidence() {
        NarrativeBeat beat = beat("1,2,3,4,5,6");
        WorldEventView raw = event(1L, "roleplay", "roleplay", "闲聊", "第 1 轮：路人闲谈",
                null, "roleplay:round:7:90:1");
        WorldEventView raw2 = event(2L, "roleplay", "roleplay", "闲聊", "第 2 轮：路人换了个话题",
                null, "roleplay:round:7:91:2");
        WorldEventView fact = event(3L, "fact", "fact", "铁匠铺欠债", "学徒欠债，铁匠铺的炉火也冷了。",
                null, null);

        List<WorldEventView> selected = NarrativeEvidencePolicy.select(List.of(raw, raw2, fact), beat, null, 2);

        assertEquals(2, selected.size());
        assertEquals(3L, selected.get(0).id());
    }

    @Test
    void cleanEvidenceTextDropsActionAndPrivateThoughtButKeepsSpeech() {
        WorldEventView event = event(10L, "roleplay", "roleplay", "地点", "（放下碗）【其实不想去】明天再说吧。",
                null, "roleplay:round:7:1:1");

        String text = NarrativeEvidencePolicy.cleanEvidenceText(event);

        assertEquals("明天再说吧。", text);
        assertFalse(text.contains("【"));
    }

    @Test
    void fallbackSelectsRelatedEventsByThreadKeywords() {
        NarrativeThread thread = thread();
        NarrativeBeat beat = beat("");
        WorldEventView unrelated = event(11L, "fact", "fact", "山中晨雾", "山中晨雾散去，鸟雀觅食。", null, null);
        WorldEventView related = event(12L, "world", "engine", "炉殿旧约", "丹峰云炉殿的旧约被重新提起。",
                null, null);

        List<WorldEventView> selected = NarrativeEvidencePolicy.select(List.of(unrelated, related), beat, thread, 5);

        assertEquals(1, selected.size());
        assertEquals(12L, selected.get(0).id());
    }

    @Test
    void mergesSameDiffusionPacketAcrossRelayRegions() {
        NarrativeThread thread = thread();
        thread.setPremise("丹峰云炉殿的灵石成色传闻在坊市散开。");
        NarrativeBeat beat = beat("21,22,23");
        WorldEventView relayA = event(21L, "world_frame", "engine", "灵石成色引争议",
                "据说事情闹得比传言还大——消息经执事堂传话从外门执事堂账房口信传到这里：坊市上月抵账的三块中灵石因掺矿渣被拒收，丹峰若以坊市灵石充数亦将退回。",
                null, "diffusion:36:133057:25:云溪坊");
        WorldEventView relayB = event(22L, "world_frame", "engine", "灵石成色引争议",
                "据说事情闹得比传言还大——消息经坊市脚夫口信从外门执事堂账房口信传到这里：坊市上月抵账的三块中灵石因掺矿渣被拒收，丹峰若以坊市灵石充数亦将退回。",
                null, "diffusion:36:133057:25:落雁谷");
        WorldEventView otherPacket = event(23L, "world_frame", "engine", "灵石成色引争议",
                "坊市上月拿三块中品灵石抵账，被丹峰退了回来，说是掺了矿渣成色不对；丹峰若拿坊市灵石充数一样退回，丹炉续火的事又卡住了。",
                null, "diffusion:36:133057:26:云溪坊");

        List<WorldEventView> selected = NarrativeEvidencePolicy.select(
                List.of(relayA, relayB, otherPacket), beat, thread, 5);

        assertEquals(1, selected.stream().filter(e -> e.sourceKey().startsWith(
                "diffusion:36:133057:25:")).count(), "one packet keeps one regional carrier");
        assertTrue(selected.stream().anyMatch(e -> e.id() == 23L), "a different packet stays eligible");
        assertEquals(2, selected.size(), "packet 25 keeps one carrier and packet 26 stays");
    }

    @Test
    void mergesSameSourceVariantsWithDifferentRelayPreamble() {
        NarrativeThread thread = thread();
        thread.setPremise("丹峰云炉殿的灵石成色传闻在坊市散开。");
        NarrativeBeat beat = beat("31,32");
        WorldEventView carrierA = event(31L, "world_frame", "engine", "灵石抵账被拒",
                "坊市上月抵账的三块中灵石因掺矿渣被拒收，丹峰若以坊市灵石充数亦将退回。",
                null, "diffusion:36:133057:25:云溪坊");
        WorldEventView carrierB = event(32L, "world_frame", "engine", "灵石抵账被拒",
                "坊市上月抵账的三块中灵石因掺矿渣被拒收，丹峰若以坊市灵石充数亦将退回。",
                null, "diffusion:36:133057:25:落雁谷");

        List<WorldEventView> selected = NarrativeEvidencePolicy.select(
                List.of(carrierA, carrierB), beat, thread, 5);

        assertEquals(1, selected.size());
    }

    private static NarrativeThread thread() {
        NarrativeThread thread = new NarrativeThread();
        thread.setId(1L);
        thread.setTitle("丹峰云炉殿");
        thread.setPremise("峰主闭关，丹房试火，炉殿旧约被重新提起。");
        thread.setStakes("炉殿众人的信任");
        return thread;
    }

    private static NarrativeBeat beat(String evidenceIds) {
        NarrativeBeat beat = new NarrativeBeat();
        beat.setId(1L);
        beat.setThreadId(1L);
        beat.setIntent("学徒的欠债牵出炉殿旧约");
        beat.setObstacle("码头新税让商户不满");
        beat.setEvidenceEventIds(evidenceIds);
        return beat;
    }

    private static WorldEventView event(long id, String kind, String source, String title, String content,
                                        String payload, String sourceKey) {
        return new WorldEventView(id, 7L, kind, source, "location", title, content, payload,
                List.of(), 1L, "铁匠铺", 3, 3_193_368L, sourceKey, null, null, null, null, null, null, null);
    }
}
