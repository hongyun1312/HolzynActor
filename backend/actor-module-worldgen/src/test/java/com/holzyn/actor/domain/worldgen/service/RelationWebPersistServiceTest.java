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

package com.holzyn.actor.domain.worldgen.service;

import com.holzyn.actor.domain.worldgen.dto.RelationSlotDraft;
import com.holzyn.actor.domain.worldgen.entity.ActorWorldgenTask;
import com.holzyn.actor.domain.worldgen.repository.ActorWorldgenTaskRepository;
import com.holzyn.actor.shared.dto.character.CharacterProfileView;
import com.holzyn.actor.shared.dto.worldgen.RelationEdgeView;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import com.holzyn.actor.shared.util.AgeDemography;
import com.holzyn.actor.shared.util.RelationCodes;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Contract of the relation web persist step.
 *
 * The step is where names become ids and ages become numbers, and where a soft failure must stay
 * soft: a world that already paid for its cast cannot be thrown away because one web output was
 * unusable.
 */
class RelationWebPersistServiceTest {

    private static final long PROJECT = 5L;
    private static final long TASK = 10L;

    private static final String ROSTER = "{\"characters\":["
            + "{\"name\":\"陈阿桂\",\"role\":\"船行东家\",\"gender\":\"女\",\"age\":\"25\"},"
            + "{\"name\":\"陈阿福\",\"role\":\"船工头\",\"gender\":\"男\",\"age\":\"24\"},"
            + "{\"name\":\"沈砚舟\",\"role\":\"账房\",\"gender\":\"男\",\"age\":\"30\"},"
            + "{\"name\":\"阮采薇\",\"role\":\"绣娘\",\"gender\":\"女\",\"age\":\"32\"}]}";

    private static final String WEB = "{\"relations\":["
            + "{\"from\":\"陈阿桂\",\"to\":\"陈阿福\",\"type\":\"SIBLING\",\"label\":\"兄妹\","
            + "\"note\":\"同父异母，各自成家\"}],"
            + "\"attached\":[{\"anchor\":\"陈阿桂\",\"type\":\"PARENT\",\"role\":\"娘\",\"required\":true,"
            + "\"gender\":\"女\",\"occupation\":\"给人缝补\",\"note\":\"守寡后独居\"}]}";

    private ActorWorldgenTaskRepository taskRepository;
    private WorldGenCharacterService characterService;
    private CharacterQueryPort characterQueryPort;
    private RelationWebStoreService store;
    private RelationWebPersistService service;
    private ActorWorldgenTask task;

    @BeforeEach
    void setUp() {
        taskRepository = Mockito.mock(ActorWorldgenTaskRepository.class);
        characterService = Mockito.mock(WorldGenCharacterService.class);
        characterQueryPort = Mockito.mock(CharacterQueryPort.class);
        store = Mockito.mock(RelationWebStoreService.class);
        service = new RelationWebPersistService(taskRepository, characterService, characterQueryPort, store);
        task = new ActorWorldgenTask();
        task.setId(TASK);
        task.setProjectId(PROJECT);
        when(taskRepository.findById(TASK)).thenReturn(Optional.of(task));
        when(characterService.latestOutput(any(), eq(WorldGenCharacterService.VAR_ROSTER_OUTPUT)))
                .thenReturn(ROSTER);
        when(characterService.latestOutput(any(), eq(RelationWebPersistService.VAR_RELATION_WEB_OUTPUT)))
                .thenReturn(WEB);
    }

    @Test
    @DisplayName("正常落库：边保留姓名，槽位按锚点角色 ID 与推导年龄带落库")
    void persistsEdgesAndSlots() {
        when(characterQueryPort.profileByName(PROJECT, "陈阿桂")).thenReturn(profile(100L, "陈阿桂", 25, "女"));
        when(store.saveWeb(anyLong(), any(), anyString(), anyList(), anyList())).thenReturn(1);

        Map<String, Object> out = service.persistRelationWeb(TASK);

        assertEquals(true, out.get("persisted"));
        assertEquals(1, out.get("edges"));
        assertEquals(1, out.get("slots"));
        assertEquals(0, out.get("unresolvedAnchors"));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<RelationEdgeView>> edges = ArgumentCaptor.forClass(List.class);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<RelationSlotDraft>> slots = ArgumentCaptor.forClass(List.class);
        verify(store).saveWeb(eq(PROJECT), eq(TASK), eq(RelationWebStoreService.SOURCE_WORKFLOW),
                edges.capture(), slots.capture());

        assertEquals("陈阿桂", edges.getValue().get(0).fromName(), "边用姓名寻址，落边留到一致性步骤");
        assertEquals(RelationCodes.SIBLING, edges.getValue().get(0).relationCode());

        RelationSlotDraft slot = slots.getValue().get(0);
        assertEquals(100L, slot.anchorCharacterId());
        assertEquals(RelationCodes.PARENT, slot.relationCode());
        assertEquals(0, slot.slotIndex());
        assertTrue(slot.required());
        assertEquals("娘", slot.displayRole());
        AgeDemography.Span band = AgeDemography.attachedBand(RelationCodes.PARENT, 25);
        assertEquals(band.min(), slot.ageMin());
        assertEquals(band.max(), slot.ageMax());
        assertTrue(slot.ageMin() >= AgeDemography.PARENT_MIN_AGE, "25 岁的阿桂有个同龄人娘是说不过去的");
        assertFalse(slot.cohabit());
    }

    @Test
    @DisplayName("阵容产物缺失：软失败，不写库也不抛错")
    void softFailsWithoutRoster() {
        when(characterService.latestOutput(any(), eq(WorldGenCharacterService.VAR_ROSTER_OUTPUT)))
                .thenReturn(null);
        Map<String, Object> out = service.persistRelationWeb(TASK);
        assertEquals(false, out.get("persisted"));
        assertTrue(String.valueOf(out.get("reason")).contains("阵容"));
        verify(store, never()).saveWeb(anyLong(), any(), anyString(), anyList(), anyList());
    }

    @Test
    @DisplayName("关系网产物缺失：软失败（世界照样继续，只是没有关系网）")
    void softFailsWithoutWeb() {
        when(characterService.latestOutput(any(), eq(RelationWebPersistService.VAR_RELATION_WEB_OUTPUT)))
                .thenReturn("");
        Map<String, Object> out = service.persistRelationWeb(TASK);
        assertEquals(false, out.get("persisted"));
        assertTrue(String.valueOf(out.get("reason")).contains("关系网"));
        verify(store, never()).saveWeb(anyLong(), any(), anyString(), anyList(), anyList());
    }

    @Test
    @DisplayName("锚点角色不存在：槽位跳过并计数，边照常落库")
    void dropsSlotsWithUnknownAnchorCharacter() {
        when(characterQueryPort.profileByName(PROJECT, "陈阿桂")).thenReturn(null);
        when(store.saveWeb(anyLong(), any(), anyString(), anyList(), anyList())).thenReturn(0);

        Map<String, Object> out = service.persistRelationWeb(TASK);

        assertEquals(true, out.get("persisted"));
        assertEquals(0, out.get("slots"));
        assertEquals(1, out.get("unresolvedAnchors"));
        assertEquals(1, out.get("edges"));
    }

    @Test
    @DisplayName("年龄文本：取第一个数字，缺数字返回 -1（由调用方兜底）")
    void parseAgeReadsTheFirstNumber() {
        assertEquals(40, RelationWebPersistService.parseAge("40~50"));
        assertEquals(35, RelationWebPersistService.parseAge("35 岁"));
        assertEquals(25, RelationWebPersistService.parseAge("25"));
        assertEquals(-1, RelationWebPersistService.parseAge(""));
        assertEquals(-1, RelationWebPersistService.parseAge(null));
        assertEquals(-1, RelationWebPersistService.parseAge("不详"));
    }

    private static CharacterProfileView profile(long id, String name, Integer age, String gender) {
        return new CharacterProfileView(id, name, null, gender, null, age, null, null, null, false,
                null, null, "special", null, null, null, null, null, false, false, PROJECT);
    }
}
