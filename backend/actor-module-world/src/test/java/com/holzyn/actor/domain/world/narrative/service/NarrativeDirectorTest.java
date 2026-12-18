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

import com.holzyn.actor.domain.world.narrative.config.NarrativeProperties;
import com.holzyn.actor.domain.world.narrative.entity.NarrativeBeat;
import com.holzyn.actor.domain.world.narrative.entity.NarrativeThread;
import com.holzyn.actor.domain.world.narrative.repository.NarrativeBeatRepository;
import com.holzyn.actor.shared.dto.character.CharacterProfileView;
import com.holzyn.actor.shared.dto.world.WorldEventView;
import com.holzyn.actor.shared.port.AiGateway;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import com.holzyn.actor.shared.port.PromptCatalog;
import com.holzyn.actor.shared.port.TraceContextPort;
import com.holzyn.actor.shared.port.UsageMeter;
import com.holzyn.actor.shared.port.world.WorldEventQueryPort;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * The director's safety rails: a disabled layer touches nothing, and unreadable model output never
 * reaches the chronicle.
 */
class NarrativeDirectorTest {

    @Test
    @DisplayName("enabled=false 时 prepareDay 直接返回 null，不读线、不选线")
    void disabledDirectorDoesNothing() {
        NarrativeProperties properties = new NarrativeProperties();
        properties.setEnabled(false);
        NarrativeThreadService threads = mock(NarrativeThreadService.class);
        NarrativeDirector director = director(properties, threads);

        assertNull(director.prepareDay(1L, 7L, 3L, 72L));
        verifyNoInteractions(threads);
    }

    @Test
    @DisplayName("今日故事解析：只接受 story 字段且长度足够的输出")
    void parsesStoryStrictly() {
        String json = "{\"story\":\"陈老栓清完了闸口淤沙，钱满仓却把工钱记在他账上。"
                + "清淤时挖出一块旧界碑，上下游的分水旧约被翻了出来。到了夜里，界碑还躺在镇公所门口。\"}";
        String story = NarrativeDirector.parseStory(json);
        org.junit.jupiter.api.Assertions.assertNotNull(story);
        org.junit.jupiter.api.Assertions.assertTrue(story.contains("界碑"));

        assertNull(NarrativeDirector.parseStory(null));
        assertNull(NarrativeDirector.parseStory("{\"story\":\"太短\"}"));
        assertNull(NarrativeDirector.parseStory("{\"other\":\"没有 story 字段的一段足够长的文字\"}"));
        assertNull(NarrativeDirector.parseStory("不是 JSON"));
    }

    /**
     * The day boundary can fire twice; when the first attempt lost the write-back, the beat sits there without an event
     * id. Publishing is idempotent on (project, source key), so the retry recovers the existing event instead of
     * returning a beat the timeline cannot link.
     */
    @Test
    @DisplayName("幂等命中且节拍缺事件 id 时补写事件（发布幂等，不重复落库）")
    void idempotentHitRecoversLostEventId() {
        NarrativeProperties properties = new NarrativeProperties();
        NarrativeThreadService threads = mock(NarrativeThreadService.class);
        NarrativeBeatRepository beats = mock(NarrativeBeatRepository.class);
        NarrativeBeatInjector injector = mock(NarrativeBeatInjector.class);
        NarrativeThread thread = thread(9L);
        NarrativeBeat beat = beat(41L, thread.getId(), 3L);
        beat.setStatus(NarrativeBeat.STATUS_LANDED);
        WorldEventView event = mock(WorldEventView.class);
        when(event.id()).thenReturn(90L);

        when(threads.selectOrCreate(7L, 3L))
                .thenReturn(new NarrativeThreadService.Selection(thread, List.of(), false));
        when(beats.findFirstByProjectIdAndGameDayAndThreadId(7L, 3L, 9L)).thenReturn(Optional.of(beat));
        when(beats.findById(41L)).thenReturn(Optional.of(beat));
        when(beats.save(any(NarrativeBeat.class))).thenAnswer(inv -> inv.getArgument(0));
        when(injector.publish(1L, 7L, thread, beat, 72L)).thenReturn(event);

        NarrativeDirector director = director(properties, threads, injector, beats);
        NarrativeBeat out = director.prepareDay(1L, 7L, 3L, 72L);

        assertEquals(Long.valueOf(90L), out.getEventId(), "补写后节拍必须带上事件 id");
        assertEquals(NarrativeBeat.STATUS_LANDED, out.getStatus(), "已是 landed 的节拍不回退状态");
        verify(injector).publish(1L, 7L, thread, beat, 72L);
    }

    /** A beat that already has its event is returned untouched: a retry must not publish or save anything. */
    @Test
    @DisplayName("幂等命中且节拍已有事件 id 时原样返回，不重复发布")
    void idempotentHitKeepsExistingEventId() {
        NarrativeProperties properties = new NarrativeProperties();
        NarrativeThreadService threads = mock(NarrativeThreadService.class);
        NarrativeBeatRepository beats = mock(NarrativeBeatRepository.class);
        NarrativeBeatInjector injector = mock(NarrativeBeatInjector.class);
        NarrativeThread thread = thread(9L);
        NarrativeBeat beat = beat(41L, thread.getId(), 3L);
        beat.setEventId(77L);

        when(threads.selectOrCreate(7L, 3L))
                .thenReturn(new NarrativeThreadService.Selection(thread, List.of(), false));
        when(beats.findFirstByProjectIdAndGameDayAndThreadId(7L, 3L, 9L)).thenReturn(Optional.of(beat));

        NarrativeDirector director = director(properties, threads, injector, beats);
        NarrativeBeat out = director.prepareDay(1L, 7L, 3L, 72L);

        assertEquals(Long.valueOf(77L), out.getEventId());
        verifyNoInteractions(injector);
        verify(beats, never()).save(any(NarrativeBeat.class));
    }

    @Test
    @DisplayName("DEF-WLD-033：历史脏 premise 的编号与重复标题不会泄漏到主线上下文")
    void lineContextNeverEchoesLegacyHeadingNumber() {
        NarrativeThreadService threads = mock(NarrativeThreadService.class);
        NarrativeThread thread = thread(9L);
        thread.setTitle("丹峰云炉殿");
        thread.setPremise("③丹峰云炉殿：峰主闭关，丹房试火，炉殿众人各怀心思");
        when(threads.displayTitle(thread)).thenReturn("丹峰云炉殿");

        NarrativeDirector director = director(new NarrativeProperties(), threads);

        assertEquals("丹峰云炉殿：峰主闭关，丹房试火，炉殿众人各怀心思", director.threadContext(thread));
        org.junit.jupiter.api.Assertions.assertFalse(director.threadContext(thread).contains("③"));
    }

    @Test
    @DisplayName("DEF-WLD-033：前情与标题清洗后等同或只是标题前缀时只保留标题")
    void lineContextDropsDuplicateTitleOnly() {
        NarrativeThreadService threads = mock(NarrativeThreadService.class);
        NarrativeThread thread = thread(9L);
        thread.setTitle("丹峰云炉殿");
        thread.setPremise("③丹峰云炉殿");
        when(threads.displayTitle(thread)).thenReturn("丹峰云炉殿");

        NarrativeDirector director = director(new NarrativeProperties(), threads);

        assertEquals("丹峰云炉殿", director.threadContext(thread));
    }

    @Test
    @DisplayName("DEF-AGT-007：日故事输入只注入出现角色的权威性别事实")
    void dayStoryCharacterFactsAreAuthoritativeAndScopedToInput() {
        List<CharacterProfileView> profiles = List.of(
                profile(1L, "沈青岚", "男"),
                profile(2L, "林夕照", "女"),
                profile(3L, "陈算", "男"));
        String source = "沈青岚蹲在石阶下翻名册，林夕照提着锄头从灌渠上来。";

        String facts = NarrativeDirector.formatCharacterFacts(profiles, source);

        assertTrue(facts.contains("沈青岚: gender 男"));
        assertTrue(facts.contains("林夕照: gender 女"));
        assertFalse(facts.contains("陈算"), "未出现在输入里的角色不应注入");
        assertTrue(facts.contains("never switch them"), "必须要求叙述保持固定人称");
    }

    private static NarrativeThread thread(Long id) {
        NarrativeThread thread = new NarrativeThread();
        thread.setId(id);
        thread.setProjectId(7L);
        thread.setTitle("旧界碑");
        return thread;
    }

    private static NarrativeBeat beat(Long id, Long threadId, Long day) {
        NarrativeBeat beat = new NarrativeBeat();
        beat.setId(id);
        beat.setProjectId(7L);
        beat.setThreadId(threadId);
        beat.setGameDay(day);
        beat.setIntent("把界碑抬回镇公所");
        return beat;
    }

    private static CharacterProfileView profile(Long id, String name, String gender) {
        return new CharacterProfileView(id, name, null, gender, null, null, null, null, null,
                false, null, null, "special", null, null, null, null, null, false, false, 7L);
    }

    private static NarrativeDirector director(NarrativeProperties properties, NarrativeThreadService threads) {
        return director(properties, threads, mock(NarrativeBeatInjector.class), mock(NarrativeBeatRepository.class));
    }

    private static NarrativeDirector director(NarrativeProperties properties, NarrativeThreadService threads,
                                              NarrativeBeatInjector injector, NarrativeBeatRepository beats) {
        return new NarrativeDirector(properties, threads,
                injector,
                mock(NarrativeEvidenceCollector.class),
                mock(NarrativeRenderer.class),
                mock(NarrativeHealthService.class),
                beats,
                mock(WorldEventQueryPort.class),
                mock(CharacterQueryPort.class),
                mock(PromptCatalog.class),
                mock(AiGateway.class),
                mock(UsageMeter.class),
                mock(TraceContextPort.class));
    }
}
