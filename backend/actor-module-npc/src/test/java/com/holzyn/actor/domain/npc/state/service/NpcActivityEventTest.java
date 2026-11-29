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

package com.holzyn.actor.domain.npc.state.service;

import com.holzyn.actor.domain.npc.state.entity.ActorNpcState;
import com.holzyn.actor.domain.npc.state.repository.ActorNpcStateRepository;
import com.holzyn.actor.shared.event.DomainEvent;
import com.holzyn.actor.shared.kernel.DomainEventBus;
import com.holzyn.actor.shared.kernel.SimClock;
import com.holzyn.actor.shared.kernel.WorldClockUnavailableException;
import com.holzyn.actor.shared.util.NpcRefs;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import com.holzyn.actor.domain.npc.state.service.NpcActivityStateService;

/**
 * 「活动变更」域事件的发布口径（R4a-A4，E02）。
 *
 * <p><b>为什么这几条必须有用例</b>：发布点是「世界每 tick 都会走一遍」的热路径，而它要守的是
 * 三条<b>负向</b>承诺——「没变就不发」「发不出去不阻断」「保存后再发」。三条失效都不会报错：
 * 多发只会让账本变成心跳日志（回放看不出世界变化），少发会让账本悄悄变薄，
 * 先发后存则会让账本记下一条「没落库的变更」。</p>
 */
class NpcActivityEventTest {

    private static final long PROJECT_ID = 7L;

    private static final String REF = "npc:12";

    private ActorNpcStateRepository repository;

    private DomainEventBus bus;

    private SimClock clock;

    @BeforeEach
    void setUp() {
        repository = mock(ActorNpcStateRepository.class);
        bus = mock(DomainEventBus.class);
        clock = mock(SimClock.class);
        when(clock.gameSecond(PROJECT_ID)).thenReturn(3600L);
    }

    private NpcActivityStateService service(DomainEventBus eventBus, SimClock simClock) {
        return new NpcActivityStateService(repository, eventBus, simClock);
    }

    private static ActorNpcState row(String activity) {
        ActorNpcState st = new ActorNpcState();
        st.setProjectId(PROJECT_ID);
        st.setNpcRef(REF);
        st.setNpcType(NpcRefs.TYPE_COMMON);
        st.setActivityState(activity);
        return st;
    }

    @Test
    @DisplayName("状态真的变了：发一条 ActivityChanged（带改前值），且先存后发")
    void publishesWhenActivityActuallyChanges() {
        when(repository.findByProjectIdAndNpcRef(PROJECT_ID, REF)).thenReturn(Optional.of(row("idle")));

        service(bus, clock).setActivity(PROJECT_ID, REF, "walk", "前往集市");

        ArgumentCaptor<DomainEvent> captor = ArgumentCaptor.forClass(DomainEvent.class);
        verify(bus).publish(captor.capture());
        DomainEvent.ActivityChanged event = (DomainEvent.ActivityChanged) captor.getValue();
        assertEquals(PROJECT_ID, event.projectId());
        assertEquals(3600L, event.gameSecond());
        assertEquals(REF, event.characterRef());
        assertEquals("walk", event.activity());
        assertEquals("idle", event.previousActivity());

        InOrder order = inOrder(repository, bus);
        order.verify(repository).save(any(ActorNpcState.class));
        order.verify(bus).publish(any(DomainEvent.class));
    }

    @Test
    @DisplayName("状态没变：一条都不发（否则账本变成心跳日志）")
    void skipsWhenActivityUnchanged() {
        when(repository.findByProjectIdAndNpcRef(PROJECT_ID, REF)).thenReturn(Optional.of(row("walk")));

        service(bus, clock).setActivity(PROJECT_ID, REF, "walk", "继续走");

        verify(bus, never()).publish(any(DomainEvent.class));
    }

    @Test
    @DisplayName("只刷新最近行动（state 空）：不发事件")
    void skipsWhenStateBlank() {
        when(repository.findByProjectIdAndNpcRef(PROJECT_ID, REF)).thenReturn(Optional.of(row("idle")));

        service(bus, clock).setActivity(PROJECT_ID, REF, "  ", "整理行装");

        verify(bus, never()).publish(any(DomainEvent.class));
        verify(repository).save(any(ActorNpcState.class));
    }

    @Test
    @DisplayName("未装配总线（null）：照常写库，不抛异常")
    void toleratesMissingBus() {
        when(repository.findByProjectIdAndNpcRef(PROJECT_ID, REF)).thenReturn(Optional.of(row("idle")));

        assertDoesNotThrow(() -> service(null, clock).setActivity(PROJECT_ID, REF, "walk", "前往集市"));

        verify(repository).save(any(ActorNpcState.class));
    }

    @Test
    @DisplayName("时钟读不到（WorldClockUnavailableException）：事件不发，写入不失败")
    void swallowsClockFailure() {
        when(repository.findByProjectIdAndNpcRef(PROJECT_ID, REF)).thenReturn(Optional.of(row("idle")));
        when(clock.gameSecond(PROJECT_ID)).thenThrow(
                new WorldClockUnavailableException(PROJECT_ID, "世界未挂载", null));

        assertDoesNotThrow(() -> service(bus, clock).setActivity(PROJECT_ID, REF, "walk", "前往集市"));

        verify(repository).save(any(ActorNpcState.class));
        verify(bus, never()).publish(any(DomainEvent.class));
    }

    @Test
    @DisplayName("批量写回：只对真变了的角色各发一条，未变的安静")
    void batchPublishesOnlyRealChanges() {
        ActorNpcState idle = row("idle");
        ActorNpcState rest = row("rest");
        rest.setNpcRef("npc:13");
        when(repository.findByProjectIdAndDeletedOrderByIdAsc(PROJECT_ID, 0)).thenReturn(List.of(idle, rest));
        when(repository.findByProjectIdAndNpcRef(anyLong(), any())).thenReturn(Optional.empty());

        Map<String, NpcActivityStateService.ActivityUpdate> updates = new LinkedHashMap<>();
        updates.put(REF, new NpcActivityStateService.ActivityUpdate("walk", "前往集市"));
        updates.put("npc:13", new NpcActivityStateService.ActivityUpdate("rest", "回房休息"));

        service(bus, clock).setActivities(PROJECT_ID, updates);

        ArgumentCaptor<DomainEvent> captor = ArgumentCaptor.forClass(DomainEvent.class);
        verify(bus).publish(captor.capture());
        DomainEvent.ActivityChanged event = (DomainEvent.ActivityChanged) captor.getValue();
        assertEquals(REF, event.characterRef());
        assertEquals("walk", event.activity());
        assertEquals("idle", event.previousActivity());
    }

    @Test
    @DisplayName("批量写回：全员未变时零发布")
    void batchPublishesNothingWhenAllUnchanged() {
        ActorNpcState idle = row("idle");
        when(repository.findByProjectIdAndDeletedOrderByIdAsc(PROJECT_ID, 0)).thenReturn(List.of(idle));

        service(bus, clock).setActivities(PROJECT_ID,
                Map.of(REF, new NpcActivityStateService.ActivityUpdate("idle", "发呆")));

        verify(bus, never()).publish(any(DomainEvent.class));
        verify(repository).saveAll(any());
    }

    @Test
    @DisplayName("空白活动状态批量写回：只刷新行动，不发布（首建行的 idle 不算变更）")
    void batchSkipsBlankState() {
        ActorNpcState idle = row("idle");
        when(repository.findByProjectIdAndDeletedOrderByIdAsc(PROJECT_ID, 0)).thenReturn(List.of(idle));

        service(bus, clock).setActivities(PROJECT_ID,
                Map.of(REF, new NpcActivityStateService.ActivityUpdate(" ", "整理行装")));

        verify(bus, never()).publish(any(DomainEvent.class));
        assertEquals("idle", idle.getActivityState(), "state 为空不得改动既有活动状态");
    }

    @Test
    @DisplayName("首次进入（无改前值）：previousActivity 为 null，仍算变更")
    void publishesWithNullPreviousOnFirstEnter() {
        ActorNpcState fresh = row("idle");
        fresh.setActivityState(null);
        when(repository.findByProjectIdAndNpcRef(PROJECT_ID, REF)).thenReturn(Optional.of(fresh));

        service(bus, clock).setActivity(PROJECT_ID, REF, "walk", null);

        ArgumentCaptor<DomainEvent> captor = ArgumentCaptor.forClass(DomainEvent.class);
        verify(bus).publish(captor.capture());
        DomainEvent.ActivityChanged event = (DomainEvent.ActivityChanged) captor.getValue();
        assertNull(event.previousActivity());
        assertEquals("walk", event.activity());
        assertTrue(event.characterRef().startsWith(NpcRefs.PREFIX));
    }
}
