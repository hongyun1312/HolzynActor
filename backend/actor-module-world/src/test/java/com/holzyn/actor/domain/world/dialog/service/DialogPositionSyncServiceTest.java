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

package com.holzyn.actor.domain.world.dialog.service;

import com.holzyn.actor.shared.dto.character.CharacterProfileView;
import com.holzyn.actor.shared.dto.map.MapNpcPosition;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import com.holzyn.actor.shared.port.map.MapRuntimePort;
import com.holzyn.actor.domain.world.entity.ActorWorldLocation;
import com.holzyn.actor.domain.world.repository.WorldLocationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 对话位置同步测试（V1.2 /A4）。
 *
 * <p>写坐标必须走 {@link MapRuntimePort}（地图域坐标的单一写入口）；同步保留旧行的
 * mapId/朝向/室内/活动/特征，地点解析不到时零写入（绝不把人物丢到 0,0）。</p>
 */
class DialogPositionSyncServiceTest {

    private WorldLocationRepository locationRepository;
    private MapRuntimePort mapRuntimePort;
    private CharacterQueryPort characterQueryPort;
    private DialogPositionSyncService service;

    @BeforeEach
    void setUp() {
        locationRepository = mock(WorldLocationRepository.class);
        mapRuntimePort = mock(MapRuntimePort.class);
        characterQueryPort = mock(CharacterQueryPort.class);
        service = new DialogPositionSyncService(characterQueryPort);
        ReflectionTestUtils.setField(service, "locationRepository", locationRepository);
        ReflectionTestUtils.setField(service, "mapRuntimePort", mapRuntimePort);
    }

    @Test
    @DisplayName("按地点 ID 解析：写到地点中心，保留旧 mapId/朝向/室内/活动/特征")
    void syncsToLocationCenterAndKeepsOldAttributes() {
        ActorWorldLocation location = location(5L, "酒馆", 10.0, 20.0);
        when(locationRepository.findById(5L)).thenReturn(Optional.of(location));
        when(mapRuntimePort.npcPositionOf(7L, "npc:2")).thenReturn(Optional.of(
                new MapNpcPosition(7L, 3L, "npc:2", "张三", 1.0, 2.0, 1.5, true,
                        "巡逻", "f1", "walking", 500L)));
        when(characterQueryPort.profileOf(2L)).thenReturn(new CharacterProfileView(2L, "张三", null,
                null, null, null, null, null, null, false, null, null, "special", null, null, null,
                null, null, false, false, 7L));

        int n = service.sync(7L, 5L, "酒馆", List.of("npc:2"), 1000L);

        assertEquals(1, n);
        ArgumentCaptor<MapNpcPosition> captor = ArgumentCaptor.forClass(MapNpcPosition.class);
        verify(mapRuntimePort).putNpcPosition(captor.capture());
        MapNpcPosition written = captor.getValue();
        assertEquals(7L, written.projectId());
        assertEquals(3L, written.mapId(), "沿用旧 mapId");
        assertEquals("npc:2", written.characterRef());
        assertEquals("张三", written.characterName());
        assertEquals(10.0, written.x(), 1e-9);
        assertEquals(20.0, written.z(), 1e-9);
        assertEquals(1.5, written.heading(), 1e-9, "沿用旧朝向");
        assertTrue(written.indoor(), "沿用旧室内标记");
        assertEquals("巡逻", written.activity(), "沿用旧活动");
        assertEquals("f1", written.featureCode(), "沿用旧要素");
        assertEquals("static", written.status());
        assertEquals(1000L, written.gameSecond());
    }

    @Test
    @DisplayName("地点 ID 缺失：按名字精确匹配")
    void resolvesByNameWhenIdMissing() {
        when(locationRepository.findByProjectId(7L))
                .thenReturn(List.of(location(6L, "广场", 1.0, 2.0)));
        when(mapRuntimePort.npcPositionOf(7L, "npc:2")).thenReturn(Optional.empty());

        int n = service.sync(7L, null, "广场", List.of("npc:2"), 1000L);

        assertEquals(1, n);
        ArgumentCaptor<MapNpcPosition> captor = ArgumentCaptor.forClass(MapNpcPosition.class);
        verify(mapRuntimePort).putNpcPosition(captor.capture());
        MapNpcPosition written = captor.getValue();
        assertNull(written.mapId(), "旧行不存在时不臆造 mapId");
        assertEquals(1.0, written.x(), 1e-9);
        assertEquals(2.0, written.z(), 1e-9);
        assertEquals(0.0, written.heading(), 1e-9);
        assertEquals("交谈", written.activity(), "无旧行时默认交谈");
    }

    @Test
    @DisplayName("地点解析不到：零写入并保留原坐标")
    void unresolvedLocationWritesNothing() {
        when(locationRepository.findByProjectId(7L)).thenReturn(List.of());

        int n = service.sync(7L, null, "不存在的地方", List.of("npc:2"), 1000L);

        assertEquals(0, n);
        verify(mapRuntimePort, never()).putNpcPosition(any());
    }

    @Test
    @DisplayName("地点缺少中心坐标：保留原坐标，零写入（旧世界不许被写成 0.5,0.5）")
    void missingCenterKeepsOriginalPosition() {
        ActorWorldLocation location = location(5L, "酒馆", 0.0, 0.0);
        location.setCenterX(null);
        location.setCenterZ(null);
        when(locationRepository.findById(5L)).thenReturn(Optional.of(location));

        int n = service.sync(7L, 5L, "酒馆", List.of("npc:2"), 1000L);

        assertEquals(0, n);
        verify(mapRuntimePort, never()).putNpcPosition(any());
    }

    @Test
    @DisplayName("单个参与者写失败：跳过该人继续，返回成功人数")
    void continuesWhenOneParticipantFails() {
        when(locationRepository.findById(5L)).thenReturn(Optional.of(location(5L, "酒馆", 10.0, 20.0)));
        when(mapRuntimePort.npcPositionOf(7L, "npc:2")).thenReturn(Optional.empty());
        when(mapRuntimePort.npcPositionOf(7L, "npc:3")).thenThrow(new RuntimeException("DB down"));

        int n = service.sync(7L, 5L, "酒馆", List.of("npc:2", "npc:3"), 1000L);

        assertEquals(1, n);
        ArgumentCaptor<MapNpcPosition> captor = ArgumentCaptor.forClass(MapNpcPosition.class);
        verify(mapRuntimePort).putNpcPosition(captor.capture());
        assertEquals("npc:2", captor.getValue().characterRef());
    }

    private ActorWorldLocation location(Long id, String name, double x, double z) {
        ActorWorldLocation location = new ActorWorldLocation();
        location.setId(id);
        location.setProjectId(7L);
        location.setName(name);
        location.setCenterX(x);
        location.setCenterZ(z);
        return location;
    }
}
