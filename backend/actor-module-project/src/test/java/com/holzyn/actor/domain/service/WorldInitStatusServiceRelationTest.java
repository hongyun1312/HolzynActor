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

package com.holzyn.actor.domain.service;

import com.holzyn.actor.domain.project.model.WorldInitStep;
import com.holzyn.actor.domain.project.service.WorldInitStatusService;
import com.holzyn.actor.shared.dto.character.CharacterRelationView;
import com.holzyn.actor.shared.dto.worldgen.RelationEdgeView;
import com.holzyn.actor.shared.dto.worldgen.RelationWebView;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import com.holzyn.actor.shared.port.world.LocationQueryPort;
import com.holzyn.actor.shared.port.world.WorldRuntimePort;
import com.holzyn.actor.shared.port.worldgen.RelationWebPort;
import com.holzyn.actor.shared.port.worldgen.WorldSeedPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.lenient;

/**
 * Completion judgement of the relation step.
 *
 * <p>The step used to ask only "does the world have any relation row", which the resident fill step
 * satisfies long before the designed cast-to-cast edges land. Every new world was therefore reported
 * as having finished a step it never ran, and its core characters ended up with no ties to each
 * other. These cases pin the judgement to the design instead of the row count.</p>
 */
@ExtendWith(MockitoExtension.class)
class WorldInitStatusServiceRelationTest {

    private static final long PROJECT = 9L;

    @Mock
    private WorldSeedPort worldSeedPort;

    @Mock
    private LocationQueryPort worldLocationRepository;

    @Mock
    private CharacterQueryPort characterRepository;

    @Mock
    private WorldRuntimePort worldRuntimePort;

    @Mock
    private ObjectProvider<RelationWebPort> relationWebPortProvider;

    @Mock
    private RelationWebPort relationWebPort;

    private WorldInitStatusService service;

    @BeforeEach
    void setUp() {
        service = new WorldInitStatusService(worldSeedPort, worldLocationRepository, characterRepository,
                worldRuntimePort, relationWebPortProvider);
    }

    @Test
    @DisplayName("设计边全部落表：关系步算完成")
    void everyDesignedEdgeLanded() {
        lenient().when(relationWebPortProvider.getIfAvailable()).thenReturn(relationWebPort);
        lenient().when(relationWebPort.webOf(PROJECT)).thenReturn(new RelationWebView(
                List.of(new RelationEdgeView("阿桂", "阿福", "FRIEND", "旧识", "同船搭档", false)),
                List.of()));
        lenient().when(characterRepository.relationsOfProject(PROJECT))
                .thenReturn(List.of(row("阿桂", "阿福"), row("阿桂", "周氏")));

        assertTrue(service.satisfied(PROJECT, WorldInitStep.RELATIONS));
    }

    @Test
    @DisplayName("只有补位槽位边：关系步不算完成（正是所有新世界的误判）")
    void attachedEdgesAloneDoNotFinishTheStep() {
        lenient().when(relationWebPortProvider.getIfAvailable()).thenReturn(relationWebPort);
        lenient().when(relationWebPort.webOf(PROJECT)).thenReturn(new RelationWebView(
                List.of(new RelationEdgeView("阿桂", "阿福", "FRIEND", "旧识", "同船搭档", false)),
                List.of()));
        lenient().when(characterRepository.relationsOfProject(PROJECT))
                .thenReturn(List.of(row("阿桂", "周氏")));

        assertFalse(service.satisfied(PROJECT, WorldInitStep.RELATIONS));
    }

    @Test
    @DisplayName("关系网只有附属槽位、没有核心角色边：按表里的行判（旧世界规则）")
    void slotsOnlyKeepsTheRowRule() {
        lenient().when(relationWebPortProvider.getIfAvailable()).thenReturn(relationWebPort);
        lenient().when(relationWebPort.webOf(PROJECT)).thenReturn(new RelationWebView(
                List.of(), List.of()));
        lenient().when(characterRepository.relationsOfProject(PROJECT))
                .thenReturn(List.of(row("阿桂", "周氏")));

        assertTrue(service.satisfied(PROJECT, WorldInitStep.RELATIONS));
    }

    @Test
    @DisplayName("没有关系网插件：退化回「有行即完成」，不把旧世界判成未完成")
    void noPortFallsBackToRows() {
        lenient().when(relationWebPortProvider.getIfAvailable()).thenReturn(null);
        lenient().when(characterRepository.relationsOfProject(PROJECT))
                .thenReturn(List.of(row("阿桂", "周氏")));

        assertTrue(service.satisfied(PROJECT, WorldInitStep.RELATIONS));
    }

    @Test
    @DisplayName("关系行数：幂等跳过时用它回填初始化结果")
    void rowCountIsReadFromTheTable() {
        lenient().when(characterRepository.relationsOfProject(PROJECT))
                .thenReturn(List.of(row("阿桂", "阿福"), row("阿桂", "周氏"), row("阿福", "周氏")));

        assertEquals(3, service.relationRowCount(PROJECT));
        assertEquals(0, service.relationRowCount(404L), "读不到库时返回 0 而不是炸");
    }

    private static CharacterRelationView row(String from, String to) {
        return new CharacterRelationView(1L, 2L, "npc:1", "npc:2", from, to, "相识", "friend",
                10, 1L, 10, null);
    }
}
