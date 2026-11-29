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
import com.holzyn.actor.shared.port.WorldPerceptionPort;
import com.holzyn.actor.shared.port.WorldViewPort;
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
 * {@link PerceptionService} 的 P3「世界视图单一入口」测试。
 *
 * <p>钉死三件事：① 有视图时，环境/宏观/生计/时间四项全部来自视图（旧端口与时钟一次都不读）；
 * ② 同一 tick 两个不同角色拿到逐字相同的世界侧文本（同视图）；③ 视图缺席或返回 null 时，
 * 逐端口旧路径仍被调用（可回退，这是 P3 的回归边界）。</p>
 */
class PerceptionWorldViewTest {

    /** 角色档案仓储（感知自身状态的数据源） */
    private ActorCharacterRepository characterRepository;

    /** 角色关系仓储 */
    private ActorCharacterRelationRepository relationRepository;

    /** 角色状态仓储 */
    private ActorNpcStateRepository stateRepository;

    /** 世界时钟（视图缺席时才会被调用） */
    private WorldClockService worldClockService;

    /** 世界事件总线 */
    private WorldEventBus worldEventBus;

    /** 旧的世界感知端口（视图缺席时的回退路径） */
    private WorldPerceptionPort worldPerceptionPort;

    /** 被测服务 */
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

        assertTrue(text.contains("【当前环境】视图环境"), "环境段必须来自世界视图：" + text);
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

        assertTrue(black.contains("【当前环境】视图环境"));
        assertTrue(deer.contains("【当前环境】视图环境"));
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

        assertTrue(text.contains("【当前环境】旧端口环境"));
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

        assertTrue(text.contains("【当前环境】旧端口环境"));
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

    // ==================== 辅助 ====================

    /**
     * 打桩旧端口的三个世界侧段落。
     */
    private void stubLegacyPorts() {
        when(worldPerceptionPort.environmentInjectionSegment(1L, 7200L, 120)).thenReturn("【当前环境】旧端口环境");
        when(worldPerceptionPort.macroDynamicsSegment(1L)).thenReturn("【宏观环境】旧端口宏观");
        when(worldPerceptionPort.livelihoodSegment(1L)).thenReturn("【生计压力】旧端口生计");
    }

    /**
     * 造一个只在指定游戏秒返回同一份快照的端口。
     *
     * @param snapshot 快照
     *
     * @return 端口 mock
     */
    private static WorldViewPort viewPort(WorldViewSnapshot snapshot) {
        WorldViewPort port = mock(WorldViewPort.class);
        when(port.snapshot(anyLong(), any())).thenReturn(snapshot);
        return port;
    }

    /**
     * 造一份定点世界视图（1 号项目、第 7200 游戏秒 = 第 2 小时）。
     *
     * @return 世界视图快照
     */
    private static WorldViewSnapshot snapshot() {
        EnvironmentContextVO environment = new EnvironmentContextVO();
        environment.setWeather("rain");
        environment.setSeasonName("冬");
        return new WorldViewSnapshot(1L, 7200L, 7200L, 2L,
                "世界历 0001年01月01日 02时00分", "rain", environment,
                "【当前环境】视图环境", "【宏观环境】视图宏观", "【生计压力】视图生计");
    }

    /**
     * 从整段感知文本里截出世界侧三行（环境/宏观/生计），用于「两角色同视图」比对。
     *
     * @param text 感知文本
     *
     * @return 只含世界侧段的文本
     */
    private static String worldSideOf(String text) {
        StringBuilder sb = new StringBuilder();
        for (String line : text.split("\n")) {
            if (line.startsWith("【当前环境】") || line.startsWith("【宏观环境】")
                    || line.startsWith("【生计压力】")) {
                sb.append(line).append('\n');
            }
        }
        return sb.toString();
    }

    /**
     * 造一个角色档案。
     *
     * @param id 角色 ID
     *
     * @param name 姓名
     *
     * @return 角色实体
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
