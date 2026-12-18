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

package com.holzyn.actor.domain.agent.perception;

import com.holzyn.actor.domain.agent.event.EventQuery;
import com.holzyn.actor.domain.agent.event.WorldEventBus;
import com.holzyn.actor.domain.npc.profile.entity.ActorCharacter;
import com.holzyn.actor.domain.npc.profile.repository.ActorCharacterRepository;
import com.holzyn.actor.domain.npc.relation.repository.ActorCharacterRelationRepository;
import com.holzyn.actor.domain.npc.state.repository.ActorNpcStateRepository;
import com.holzyn.actor.domain.npc.state.service.NpcActivityStateService;
import com.holzyn.actor.domain.world.service.WorldClockService;
import com.holzyn.actor.shared.port.world.WorldPerceptionPort;
import com.holzyn.actor.shared.port.world.WorldViewPort;
import com.holzyn.actor.shared.view.EnvironmentContextVO;
import com.holzyn.actor.shared.view.WorldViewSnapshot;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tests for the P3 single entry point of the world view in PerceptionService.
 *
 * Three things are pinned. With a view present, all four parts, environment, macro, livelihood and time, come from the
 * view and neither the old ports nor the clock are read even once. Within one tick two different characters receive word
 * for word identical world-side text from the same view. When the view is absent or returns null the old per-port path
 * is still called, so the change can be rolled back, which is the P3 regression boundary.
 */
class PerceptionWorldViewTest {

    /** The character profile repository, the data source of the perceived own state. */
    private ActorCharacterRepository characterRepository;

    /** The character relationship repository. */
    private ActorCharacterRelationRepository relationRepository;

    /** The character state repository. */
    private ActorNpcStateRepository stateRepository;

    /** The world clock, called only when the view is absent. */
    private WorldClockService worldClockService;

    /** The world event bus. */
    private WorldEventBus worldEventBus;

    /** The old world perception port, used as the fallback when the view is absent. */
    private WorldPerceptionPort worldPerceptionPort;

    /** The service under test. */
    private PerceptionService service;

    @BeforeEach
    void setUp() {
        characterRepository = mock(ActorCharacterRepository.class);
        relationRepository = mock(ActorCharacterRelationRepository.class);
        stateRepository = mock(ActorNpcStateRepository.class);
        worldClockService = mock(WorldClockService.class);
        worldEventBus = mock(WorldEventBus.class);
        service = new PerceptionService(
                com.holzyn.actor.testsupport.ViewFixtures.queryPort(characterRepository, relationRepository),
                worldClockService, worldEventBus);
        ReflectionTestUtils.setField(service, "npcActivityStateService",
                com.holzyn.actor.testsupport.ViewFixtures.activityPort(
                        new NpcActivityStateService(stateRepository, null, null)));
        worldPerceptionPort = mock(WorldPerceptionPort.class);
        ReflectionTestUtils.setField(service, "worldPerceptionPort", worldPerceptionPort);
        ReflectionTestUtils.setField(service, "injectEnvironmentPerception", true);
        ReflectionTestUtils.setField(service, "injectEnvironmentDialogue", true);
        ReflectionTestUtils.setField(service, "injectLivelihood", true);
        when(worldEventBus.query(anyLong(), any(EventQuery.class))).thenReturn(List.of());
        when(relationRepository.findByProjectId(anyLong())).thenReturn(List.of());
        when(characterRepository.findById(3L)).thenReturn(Optional.of(character(3L, "罗小黑")));
        when(characterRepository.findById(9L)).thenReturn(Optional.of(character(9L, "鹿野")));
    }

    @Test
    @DisplayName("有视图：环境/宏观/生计全部来自视图，旧端口与时钟一次都不读")
    void viewDrivesWorldSegments() {
        service.setWorldViewPort(viewPort(snapshot()));

        String text = service.buildPerceptionText(1L, "npc:3", 7200L);

        assertTrue(text.contains("【Environment】视图环境"), "环境段必须来自世界视图：" + text);
        assertTrue(text.contains("【宏观环境】视图宏观"), "宏观段必须来自世界视图：" + text);
        assertTrue(text.contains("【生计压力】视图生计"), "生计段必须来自世界视图：" + text);
        assertFalse(text.contains("旧端口"), "视图在场时不得再读旧端口：" + text);
        verify(worldPerceptionPort, never()).environmentInjectionSegment(anyLong(), any(), anyInt());
        verify(worldPerceptionPort, never()).macroDynamicsSegment(anyLong());
        verify(worldPerceptionPort, never()).livelihoodSegment(anyLong());
        verify(worldClockService, never()).gameTimeTextOf(anyLong(), any());
        verify(worldClockService, never()).currentGameHour(any());
    }

    @Test
    @DisplayName("同一 tick 两个角色：世界侧文本逐字相同")
    void sameTickTwoCharactersSeeSameView() {
        service.setWorldViewPort(viewPort(snapshot()));

        String black = service.buildPerceptionText(1L, "npc:3", 7200L);
        String deer = service.buildPerceptionText(1L, "npc:9", 7200L);

        assertTrue(black.contains("【Environment】视图环境"));
        assertTrue(deer.contains("【Environment】视图环境"));
        assertEquals(worldSideOf(black), worldSideOf(deer),
                "同一 tick 的两个角色必须看到同一份世界侧文本");
    }

    @Test
    @DisplayName("视图按决策游戏秒取（与事实版本同源，trace 里两个版本可对账）")
    void viewIsQueriedAtDecisionGameSecond() {
        WorldViewPort port = viewPort(snapshot());
        service.setWorldViewPort(port);

        service.buildPerceptionText(1L, "npc:3", 7200L);

        verify(port).snapshot(1L, 7200L);
    }

    @Test
    @DisplayName("视图缺席：逐端口旧路径仍被调用（可回退）")
    void fallsBackToLegacyPortsWhenViewPortAbsent() {
        stubLegacyPorts();

        String text = service.buildPerceptionText(1L, "npc:3", 7200L);

        assertTrue(text.contains("【Environment】旧端口环境"));
        assertTrue(text.contains("【宏观环境】旧端口宏观"));
        assertTrue(text.contains("【生计压力】旧端口生计"));
        verify(worldPerceptionPort).environmentInjectionSegment(1L, 7200L, 120);
        verify(worldPerceptionPort).macroDynamicsSegment(1L);
        verify(worldPerceptionPort).livelihoodSegment(1L);
    }

    @Test
    @DisplayName("视图端口返回 null：同样退回旧路径")
    void fallsBackWhenViewPortReturnsNull() {
        WorldViewPort port = mock(WorldViewPort.class);
        when(port.snapshot(anyLong(), any())).thenReturn(null);
        service.setWorldViewPort(port);
        stubLegacyPorts();

        String text = service.buildPerceptionText(1L, "npc:3", 7200L);

        assertTrue(text.contains("【Environment】旧端口环境"));
        verify(worldPerceptionPort).environmentInjectionSegment(1L, 7200L, 120);
    }

    @Test
    @DisplayName("buildPerception 的时间与时间文本也来自视图")
    void buildPerceptionUsesViewTime() {
        service.setWorldViewPort(viewPort(snapshot()));

        PerceptionVO vo = service.buildPerception(1L, "npc:3", 7200L);

        assertNotNull(vo);
        assertEquals(2L, vo.gameHour(), "游戏小时必须来自视图（不再读时钟）");
        assertEquals("世界历 0001年01月01日 02时00分", vo.gameTimeText());
        verify(worldClockService, never()).gameTimeTextOf(anyLong(), any());
    }

    // ==================== Helpers ====================

    /**
     * Stubs the three world-side sections of the old port.
     */
    private void stubLegacyPorts() {
        when(worldPerceptionPort.environmentInjectionSegment(1L, 7200L, 120)).thenReturn("【Environment】旧端口环境");
        when(worldPerceptionPort.macroDynamicsSegment(1L)).thenReturn("【宏观环境】旧端口宏观");
        when(worldPerceptionPort.livelihoodSegment(1L)).thenReturn("【生计压力】旧端口生计");
    }

    /**
     * Builds a port that returns the same snapshot only at the given game second and null elsewhere.
     *
     * Returns the port mock.
     */
    private static WorldViewPort viewPort(WorldViewSnapshot snapshot) {
        WorldViewPort port = mock(WorldViewPort.class);
        when(port.snapshot(anyLong(), any())).thenReturn(snapshot);
        return port;
    }

    /**
     * Builds a fixed world view for project 1 at game second 7200, which is the second hour.
     */
    private static WorldViewSnapshot snapshot() {
        EnvironmentContextVO environment = new EnvironmentContextVO();
        environment.setWeather("rain");
        environment.setSeasonName("冬");
        return new WorldViewSnapshot(1L, 7200L, 7200L, 2L,
                "世界历 0001年01月01日 02时00分", "rain", environment,
                "【Environment】视图环境", "【宏观环境】视图宏观", "【生计压力】视图生计");
    }

    /**
     * Extracts the three world-side lines, environment, macro and livelihood, from the whole perception text, so the two
     * characters can be compared on the same view.
     */
    private static String worldSideOf(String text) {
        StringBuilder sb = new StringBuilder();
        for (String line : text.split("\n")) {
            if (line.startsWith("【Environment】") || line.startsWith("【宏观环境】")
                    || line.startsWith("【生计压力】")) {
                sb.append(line).append('\n');
            }
        }
        return sb.toString();
    }

    /**
     * Builds a character profile with the given id and name.
     */
    private static ActorCharacter character(long id, String name) {
        ActorCharacter ch = new ActorCharacter();
        ch.setId(id);
        ch.setName(name);
        ch.setProjectId(1L);
        ch.setCurrentActivity("巡视会馆");
        ch.setLocation("妖灵会馆大厅");
        return ch;
    }
}
