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

package com.holzyn.actor.domain.agent.runtime;

import com.holzyn.actor.shared.dto.world.WorldEventView;
import com.holzyn.actor.shared.event.DomainEvent;
import com.holzyn.actor.shared.kernel.DomainEventBus;
import com.holzyn.actor.shared.kernel.SimClock;
import com.holzyn.actor.shared.kernel.WorldClockUnavailableException;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import com.holzyn.actor.shared.port.character.NpcStatePort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 「决策缺失」域事件的发布口径（E10）。
 *
 * <p><b>守的是什么</b>：决策层关着 / 闸门没开时，「世界该转却没转」必须留痕——但只能留一条。
 * 这两个承诺方向相反：多发一秒钟就把账本淹了（每来一个世界事件都会走到这里），
 * 少发一次那么「今天为什么没人动」就查不出来。所以既要有「发了」，也要有「只发一次」。</p>
 */
class DecisionMissingEventTest {

    private static final long PROJECT_ID = 7L;

    private RealtimeDecisionProperties props;

    private RealtimeDecisionActivationService activationService;

    private DomainEventBus bus;

    private SimClock clock;

    private RealTimeDecisionService service;

    @BeforeEach
    void setUp() {
        props = new RealtimeDecisionProperties();
        props.setEnabled(true);
        activationService = mock(RealtimeDecisionActivationService.class);
        when(activationService.isActive(any())).thenReturn(true);
        bus = mock(DomainEventBus.class);
        clock = mock(SimClock.class);
        when(clock.gameSecond(PROJECT_ID)).thenReturn(3600L);
        service = newService(bus, clock);
    }

    private RealTimeDecisionService newService(DomainEventBus eventBus, SimClock simClock) {
        return new RealTimeDecisionService(props,
                mock(com.holzyn.actor.domain.agent.event.WorldEventBus.class),
                mock(com.holzyn.actor.domain.agent.runtime.AgentRuntime.class),
                mock(BudgetGuard.class),
                mock(CharacterQueryPort.class),
                activationService,
                mock(CharacterQueryPort.class),
                mock(NpcStatePort.class),
                eventBus, simClock);
    }

    private static WorldEventView event() {
        return new WorldEventView(1L, PROJECT_ID, "action", "npc", "public", "集市异动", "甲去了集市",
                null, List.of("npc:1"), null, "集市", 4, 1L, "k1", 1L, null, null, null, null, 1, null);
    }

    private DomainEvent.DecisionMissing captureSingle() {
        ArgumentCaptor<DomainEvent> captor = ArgumentCaptor.forClass(DomainEvent.class);
        verify(bus, times(1)).publish(captor.capture());
        return (DomainEvent.DecisionMissing) captor.getValue();
    }

    @Test
    @DisplayName("决策层关着：留一条 ai-disabled（场景＝事件入口，时刻取 SimClock）")
    void publishesWhenDecisionLayerDisabled() {
        props.setEnabled(false);

        service.onEvent(event());

        DomainEvent.DecisionMissing missing = captureSingle();
        assertEquals(PROJECT_ID, missing.projectId());
        assertEquals(3600L, missing.gameSecond());
        assertEquals("event", missing.scene());
        assertEquals("ai-disabled", missing.reason());
    }

    @Test
    @DisplayName("激活闸门未开：留一条 gate-blocked")
    void publishesWhenGateBlocked() {
        when(activationService.isActive(PROJECT_ID)).thenReturn(false);

        service.onEvent(event());

        DomainEvent.DecisionMissing missing = captureSingle();
        assertEquals("gate-blocked", missing.reason());
        assertEquals("event", missing.scene());
    }

    @Test
    @DisplayName("同一游戏秒同原因只留一条（否则一事件一行，账本被淹）")
    void throttlesWithinSameGameSecond() {
        when(activationService.isActive(PROJECT_ID)).thenReturn(false);

        service.onEvent(event());
        service.onEvent(event());
        service.onEvent(event());

        captureSingle();
    }

    @Test
    @DisplayName("进入下一游戏秒：再留一条（缺失是持续状态，不是一次性事件）")
    void publishesAgainOnNextGameSecond() {
        when(activationService.isActive(PROJECT_ID)).thenReturn(false);
        when(clock.gameSecond(PROJECT_ID)).thenReturn(3600L, 3900L);

        service.onEvent(event());
        service.onEvent(event());

        ArgumentCaptor<DomainEvent> captor = ArgumentCaptor.forClass(DomainEvent.class);
        verify(bus, times(2)).publish(captor.capture());
        List<DomainEvent> published = captor.getAllValues();
        assertEquals(3600L, ((DomainEvent.DecisionMissing) published.get(0)).gameSecond());
        assertEquals(3900L, ((DomainEvent.DecisionMissing) published.get(1)).gameSecond());
    }

    @Test
    @DisplayName("刺激入口（非事件入口）：原因同为 ai-disabled，场景带刺激类型")
    void publishesFromStimulusEntry() {
        props.setEnabled(false);

        service.onStimulus(PROJECT_ID, "npc:1", StimulusType.NPC_APPROACH, "甲走来", 3600L);

        DomainEvent.DecisionMissing missing = captureSingle();
        assertEquals("ai-disabled", missing.reason());
        assertEquals(StimulusType.NPC_APPROACH.code(), missing.scene());
        assertEquals("npc:1", missing.characterRef());
    }

    @Test
    @DisplayName("未装配总线（null）：不抛异常、不留痕")
    void toleratesMissingBus() {
        props.setEnabled(false);
        RealTimeDecisionService withoutBus = newService(null, clock);

        assertDoesNotThrow(() -> withoutBus.onEvent(event()));
    }

    @Test
    @DisplayName("时钟读不到：不留痕、不抛异常（留痕失败不该让决策链倒下）")
    void swallowsClockFailure() {
        props.setEnabled(false);
        when(clock.gameSecond(PROJECT_ID)).thenThrow(
                new WorldClockUnavailableException(PROJECT_ID, "世界未挂载", null));

        assertDoesNotThrow(() -> service.onEvent(event()));

        verify(bus, never()).publish(any(DomainEvent.class));
    }
}
