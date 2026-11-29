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

package com.holzyn.actor.domain.memory.service;

import com.holzyn.actor.domain.memory.entity.ActorMemory;
import com.holzyn.actor.domain.memory.repository.ActorMemoryRepository;
import com.holzyn.actor.shared.event.DomainEvent;
import com.holzyn.actor.shared.kernel.DomainEventBus;
import com.holzyn.actor.shared.kernel.SimClock;
import com.holzyn.actor.shared.kernel.WorldClockUnavailableException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import com.holzyn.actor.domain.memory.service.AgentMemoryService;
import com.holzyn.actor.domain.memory.service.L1FuzzificationService;

/**
 * 「记忆已写入」域事件的发布口径（R4a-A4，E04）。
 *
 * <p><b>守的是什么</b>：长期记忆（L2）写入后必须留下一条 {@code MemoryRecorded}；
 * 暂存层（L1 {@code short_term}）升格前<b>不发</b>——暂存行会在睡眠清洗/蒸馏里消失，
 * 把它写进账本会让回放出现「记住了又没记住」的幽灵条目。这条边界不写下来，
 * 下一个人只会看到「L1 写了却没事件」然后把它当 bug 修掉。</p>
 */
class MemoryRecordedEventTest {

    private static final long PROJECT_ID = 7L;

    private static final String REF = "npc:12";

    private ActorMemoryRepository repository;

    private DomainEventBus bus;

    private SimClock clock;

    @BeforeEach
    void setUp() {
        repository = mock(ActorMemoryRepository.class);
        bus = mock(DomainEventBus.class);
        clock = mock(SimClock.class);
        when(clock.gameSecond(PROJECT_ID)).thenReturn(7200L);
        when(repository.save(any(ActorMemory.class))).thenAnswer(inv -> {
            ActorMemory saved = inv.getArgument(0);
            saved.setId(42L);
            return saved;
        });
    }

    private AgentMemoryService service(DomainEventBus eventBus, SimClock simClock) {
        return new AgentMemoryService(repository, null, null, eventBus, simClock);
    }

    @Test
    @DisplayName("L2 写入：发一条 MemoryRecorded（带库生成的 id、重要度与类型）")
    void publishesAfterLongTermWrite() {
        service(bus, clock).recordObservation(PROJECT_ID, REF, "在集市买了一把镰刀", 4, null);

        ArgumentCaptor<DomainEvent> captor = ArgumentCaptor.forClass(DomainEvent.class);
        verify(bus).publish(captor.capture());
        DomainEvent.MemoryRecorded event = (DomainEvent.MemoryRecorded) captor.getValue();
        assertEquals(PROJECT_ID, event.projectId());
        assertEquals(7200L, event.gameSecond());
        assertEquals(REF, event.characterRef());
        assertEquals(42L, event.memoryId(), "id 必须取落库后的值（0 说明发布早于 save 或没拿到 id）");
        assertEquals(4, event.importance());
        assertEquals("episodic", event.memoryType(), "记忆类型走分量访问器（不遮蔽信封 type()）");
        assertEquals("MemoryRecorded", event.type(), "信封方法恒为事件名");
    }

    @Test
    @DisplayName("去重命中：既不入库也不发事件（重复经历不是新事实）")
    void skipsWhenDuplicate() {
        ReflectionTestUtils.setField(service(bus, clock), "dedupThreshold", 0.6);
        ActorMemory existing = new ActorMemory();
        existing.setId(1L);
        existing.setContent("在集市买了一把镰刀");
        existing.setType("episodic");
        when(repository.findByProjectIdAndCharacterRefAndDeletedOrderByCreatedAtDesc(PROJECT_ID, REF, 0))
                .thenReturn(List.of(existing));

        service(bus, clock).recordObservation(PROJECT_ID, REF, "在集市买了一把镰刀", 4, null);

        verify(repository, never()).save(any(ActorMemory.class));
        verify(bus, never()).publish(any(DomainEvent.class));
    }

    @Test
    @DisplayName("未装配总线（null）：照常写库，不抛异常")
    void toleratesMissingBus() {
        assertDoesNotThrow(() -> service(null, clock)
                .recordObservation(PROJECT_ID, REF, "在集市买了一把镰刀", 4, null));
        verify(repository).save(any(ActorMemory.class));
    }

    @Test
    @DisplayName("时钟读不到：记忆照写，事件不发")
    void swallowsClockFailure() {
        when(clock.gameSecond(PROJECT_ID)).thenThrow(
                new WorldClockUnavailableException(PROJECT_ID, "世界未挂载", null));

        assertDoesNotThrow(() -> service(bus, clock)
                .recordObservation(PROJECT_ID, REF, "在集市买了一把镰刀", 4, null));

        verify(repository).save(any(ActorMemory.class));
        verify(bus, never()).publish(any(DomainEvent.class));
    }

    @Test
    @DisplayName("L1 暂存成功：不进 L2、不发事件（暂存行会消失，不是长期事实）")
    void doesNotPublishForShortTermStaging() {
        L1FuzzificationService fuzz = mock(L1FuzzificationService.class);
        when(fuzz.isWriteShortTermFirst()).thenReturn(true);
        when(fuzz.writeShortTerm(eq(PROJECT_ID), eq(REF), anyString(), anyInt(), any())).thenReturn(true);
        AgentMemoryService service = service(bus, clock);
        ReflectionTestUtils.setField(service, "fuzzService", fuzz);

        service.recordObservation(PROJECT_ID, REF, "在集市买了一把镰刀", 4, null);

        verify(repository, never()).save(any(ActorMemory.class));
        verify(bus, never()).publish(any(DomainEvent.class));
        assertTrue(true, "这条用例的价值在两条 never()——暂存与长期记忆的边界");
    }
}
