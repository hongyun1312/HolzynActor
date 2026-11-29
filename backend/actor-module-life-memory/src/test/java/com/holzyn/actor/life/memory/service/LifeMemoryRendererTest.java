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

package com.holzyn.actor.life.memory.service;

import com.holzyn.actor.life.memory.entity.LifeEpisode;
import com.holzyn.actor.life.memory.entity.LifeOpenLoop;
import com.holzyn.actor.life.memory.recall.LifeCue;
import com.holzyn.actor.life.memory.recall.LifeRecallResult;
import com.holzyn.actor.life.memory.recall.ScoredEpisode;
import com.holzyn.actor.life.memory.repository.LifeIdentityRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

/**
 * 记忆渲染：四段式、第一人称、确信度换措辞、不写命令式约束。
 */
class LifeMemoryRendererTest {

    private LifeMemoryRenderer renderer;

    @BeforeEach
    void setUp() {
        renderer = new LifeMemoryRenderer(mock(LifeRecallService.class), mock(LifeEntityIndexer.class),
                mock(LifeIdentityRepository.class), mock(LifeDiaryService.class));
    }

    private LifeRecallResult result(int certainty, long gameDay) {
        LifeEpisode episode = new LifeEpisode();
        episode.setId(1L);
        episode.setSummary("和沈砚说了会儿话");
        episode.setPlaceName("茶馆");
        episode.setGameDay(gameDay);
        episode.setCertainty(certainty);
        episode.setEventKind("dialogue");
        ScoredEpisode scored = new ScoredEpisode(episode, List.of(), 0.8, 1, "cue");

        LifeOpenLoop loop = new LifeOpenLoop();
        loop.setKind("promise");
        loop.setWithName("你");
        loop.setWhat("明天带你去集市");
        loop.setStatus("open");

        LifeCue cue = new LifeCue("沈砚", Set.of(1L), Set.of("沈砚"), null, 10 * 86400L);
        return new LifeRecallResult(cue, List.of(scored), List.of(loop), List.of(), List.of());
    }

    @Test
    @DisplayName("四段式：此刻想起 + 还搁着的事，都是第一人称")
    void rendersFirstPersonSegments() {
        String text = renderer.render(result(50, 9L), 1L, "npc:1");
        assertTrue(text.contains("【此刻想起】"), text);
        assertTrue(text.contains("【还搁着的事】"), text);
        assertTrue(text.contains("我印象里"), "低确信度应换措辞：" + text);
        assertTrue(text.contains("我答应过你"), text);
        assertTrue(text.contains("茶馆"), text);
    }

    @Test
    @DisplayName("不出现命令式约束（旧的『不得遗忘』口吻）")
    void avoidsImperativeMemoryLanguage() {
        String text = renderer.render(result(85, 9L), 1L, "npc:1");
        assertFalse(text.contains("不得遗忘"), text);
        assertFalse(text.contains("必须记住"), text);
        assertFalse(text.contains("前后矛盾"), text);
    }

    @Test
    @DisplayName("清楚的事不加 hedge，模糊的事补『记得不太清』")
    void hedgesOnlyWhenVague() {
        String clear = renderer.render(result(95, 9L), 1L, "npc:1");
        assertFalse(clear.contains("我印象里"), clear);

        String vague = renderer.render(result(20, 9L), 1L, "npc:1");
        assertTrue(vague.contains("我好像记得"), vague);
        assertTrue(vague.contains("记不太清"), vague);
    }

    @Test
    @DisplayName("超出字符预算时截断，不整段超发")
    void respectsBudget() {
        ReflectionTestUtils.setField(renderer, "maxChars", 40);
        String text = renderer.render(result(50, 9L), 1L, "npc:1");
        assertTrue(text.length() <= 40, "渲染超预算：" + text.length());
    }

    @Test
    @DisplayName("空结果也要给记忆边界：想不起来就照实说，别编")
    void emptyResultKeepsBoundary() {
        LifeCue cue = LifeCue.empty(100);
        String text = renderer.render(LifeRecallResult.empty(cue), 1L, "npc:1");
        assertTrue(text.contains("没想起"), text);
        assertTrue(text.contains("不要编共同经历"), text);
    }

    @Test
    @DisplayName("有内容时段头交代边界、段尾再提醒一次")
    void nonEmptyRenderBracketsBoundary() {
        String text = renderer.render(result(85, 9L), 1L, "npc:1");
        assertTrue(text.startsWith("【记忆边界】"), text);
        assertTrue(text.contains("不要编共同经历"), text);
        assertTrue(text.endsWith("（没写到的就是想不起来，别硬编。）"), text);
    }

    @Test
    @DisplayName("旧运输前缀不进入渲染文本")
    void stripsTransportPrefix() {
        LifeEpisode episode = new LifeEpisode();
        episode.setId(2L);
        episode.setSummary("【事件经历】对话 · 沈氏祠堂：玩家：我明日要去镇上");
        episode.setCertainty(90);
        episode.setGameDay(9L);
        episode.setEventKind("dialogue");
        LifeCue cue = new LifeCue("", Set.of(), Set.of(), null, 9 * 86400L);
        LifeRecallResult result = new LifeRecallResult(cue,
                List.of(new ScoredEpisode(episode, List.of(), 0.9, 1, "cue")), List.of(), List.of(), List.of());
        String text = renderer.render(result, 1L, "npc:1");
        assertFalse(text.contains("【事件经历】"), text);
        assertTrue(text.contains("我明日要去镇上"), text);
    }
}
