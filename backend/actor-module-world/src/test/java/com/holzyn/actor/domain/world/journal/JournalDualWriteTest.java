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

package com.holzyn.actor.domain.world.journal;

import com.holzyn.actor.domain.world.entity.ActorEvent;
import com.holzyn.actor.domain.world.event.WorldEventSseHub;
import com.holzyn.actor.domain.world.event.service.WorldEventService;
import com.holzyn.actor.domain.world.event.WorldEventWsHub;
import com.holzyn.actor.domain.world.repository.ActorEventRepository;
import com.holzyn.actor.domain.world.service.TimelineService;
import com.holzyn.actor.domain.world.service.WorldClockService;
import com.holzyn.actor.shared.dto.world.WorldEventCommand;
import com.holzyn.actor.shared.kernel.EventJournal;
import com.holzyn.actor.shared.kernel.JournalEntry;
import com.holzyn.actor.shared.kernel.SimClock;
import com.holzyn.actor.shared.port.world.WorldEventListener;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 世界事件 → 账本的<b>双写</b>（施工图 L4-7 的第一条腿）。
 *
 * <p><b>它守的是什么</b>：每一条真正落库的世界事件恰好产生一行账本，且这一行带着
 * 「我是什么、发生在哪一秒、属于哪条因果链、去重键是什么」。这四件事里任何一个错，
 * 回放都会给出错误的结论——而错误的方式都很安静：少了秒级时刻就变成「同一小时全一样」，
 * 去重键错了就变成「重复的账本行」，载荷错了就变成「回放看到一个不存在的事实」。</p>
 *
 * <p><b>为什么幂等分支必须单独有一条用例</b>：{@code publishEvent} 在幂等命中时<b>直接 return</b>，
 * 不 append。若哪天有人把 append 挪到幂等判断之前，「同一事件重发两次」就会在账本里留下两行，
 * 而 {@code actor_event} 仍然只有一行——账本与事实表的第一处不一致，往往就是这么来的。</p>
 */
class JournalDualWriteTest {

    private static final long PROJECT_ID = 7L;

    private ActorEventRepository eventRepository;

    private ObjectProvider<WorldEventListener> listenerProvider;

    private EventJournal journal;

    private SimClock simClock;

    private WorldEventService service;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        eventRepository = mock(ActorEventRepository.class);
        listenerProvider = mock(ObjectProvider.class);
        when(listenerProvider.orderedStream()).thenReturn(Stream.empty());
        journal = mock(EventJournal.class);
        simClock = mock(SimClock.class);
        when(simClock.gameSecond(PROJECT_ID)).thenReturn(12_345L);

        ObjectProvider<TimelineService> timelineProvider = mock(ObjectProvider.class);
        service = new WorldEventService(eventRepository, mock(WorldClockService.class),
                mock(WorldEventSseHub.class), mock(WorldEventWsHub.class),
                timelineProvider, listenerProvider, journal, simClock, null);
        ReflectionTestUtils.setField(service, "eventsEnabled", true);
        ReflectionTestUtils.setField(service, "eventsMaxPerProject", 0);
        when(eventRepository.findTopByProjectIdAndSourceKey(anyLong(), any())).thenReturn(Optional.empty());
        when(eventRepository.save(any(ActorEvent.class))).thenAnswer(invocation -> {
            ActorEvent event = invocation.getArgument(0);
            if (event.getId() == null) {
                event.setId(88L);
            }
            if (event.getCorrelationId() == null) {
                event.setCorrelationId("88");
            }
            return event;
        });
    }

    /** 一次普通世界事件发布命令（带主角色，账本的聚合引用才有东西可写）。 */
    private static WorldEventCommand command() {
        return new WorldEventCommand("action", "engine", "global", "去井边打水", "正文内容",
                4, 3L, "plan:7", 12L, java.util.List.of("npc:12"));
    }

    @Test
    @DisplayName("双写：事件落库后追加一行账本（WORLD / W:<id> / 秒级时刻 / 因果链透传）")
    void publishAppendsExactlyOneJournalRow() {
        service.publish(9L, PROJECT_ID, command());

        ArgumentCaptor<JournalEntry> captor = ArgumentCaptor.forClass(JournalEntry.class);
        verify(journal).append(captor.capture());
        JournalEntry entry = captor.getValue();
        assertEquals(EventJournal.SOURCE_WORLD, entry.source());
        assertEquals(PROJECT_ID, entry.projectId());
        assertEquals(12_345L, entry.gameSecond(), "账本时刻取 SimClock 的秒级权威值，不是 gameHour×3600 的粗值");
        assertEquals("action", entry.eventType(), "世界事件的类型取 actor_event.kind");
        assertEquals("npc:12", entry.aggregateRef());
        assertEquals("88", entry.sourceRef(), "来源引用必须能回指 actor_event.id");
        assertEquals("W:88", entry.dedupeKey(), "去重键格式见施工图 §6.1");
        assertNotNull(entry.correlationId(), "因果链必须透传（回放要靠它串起事件链）");
    }

    @Test
    @DisplayName("双写：载荷只带裁剪字段（id/kind/source/title/content/importance/characterIds）")
    void journalPayloadIsTrimmed() {
        service.publish(9L, PROJECT_ID, command());

        ArgumentCaptor<JournalEntry> captor = ArgumentCaptor.forClass(JournalEntry.class);
        verify(journal).append(captor.capture());
        var payload = new tools.jackson.databind.ObjectMapper().readTree(captor.getValue().payloadJson());

        assertEquals(88L, payload.path("id").asLong());
        assertEquals("action", payload.path("kind").asText());
        assertEquals("去井边打水", payload.path("title").asText());
        assertEquals("正文内容", payload.path("content").asText());
        assertEquals(4, payload.path("importance").asInt());
        assertEquals("npc:12", payload.path("characterIds").asText());
        // 不存整行：决策载荷与内部列不得进账本
        assertFalse(payload.has("payloadJson"), "AI 载荷不属于事实描述，不得进账本");
        assertFalse(payload.has("decisionSource"));
    }

    @Test
    @DisplayName("幂等命中：不追加账本（一次事实一行，重发不得多一行）")
    void idempotentHitDoesNotAppend() {
        ActorEvent existing = new ActorEvent();
        existing.setId(42L);
        existing.setProjectId(PROJECT_ID);
        existing.setKind("action");
        existing.setSource("engine");
        existing.setTitle("已有事件");
        when(eventRepository.findTopByProjectIdAndSourceKey(PROJECT_ID, "plan:7"))
                .thenReturn(Optional.of(existing));

        service.publish(9L, PROJECT_ID, command());

        verify(journal, never()).append(any());
        verify(eventRepository, never()).save(any(ActorEvent.class));
    }

    @Test
    @DisplayName("fail-open：账本抛异常不影响事件发布（观测事实不该把业务带走）")
    void journalFailureDoesNotBreakPublish() {
        doThrow(new IllegalStateException("journal down")).when(journal).append(any());

        var view = service.publish(9L, PROJECT_ID, command());

        assertNotNull(view, "账本故障不得让事件发布返回 null");
        assertEquals(88L, view.id());
        assertTrue(true);
    }
}
