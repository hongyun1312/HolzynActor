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

package com.holzyn.actor.domain.worldgen.plugin;

import com.holzyn.actor.domain.worldgen.entity.ActorWorldgenRelationSeed;
import com.holzyn.actor.domain.worldgen.service.RelationWebStoreService;
import com.holzyn.actor.shared.dto.character.CharacterEdgeDraft;
import com.holzyn.actor.shared.dto.character.CharacterProfileView;
import com.holzyn.actor.shared.dto.worldgen.RelationEdgeView;
import com.holzyn.actor.shared.dto.worldgen.RelationSlotView;
import com.holzyn.actor.shared.dto.worldgen.RelationWebView;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import com.holzyn.actor.shared.port.character.CharacterEdgePort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Behaviour of the relation web adapter at the boundary.
 *
 * <p>Two things are decided here rather than in storage: which direction an edge is written in, and
 * what happens to a name that no longer resolves. Both are silent failures if wrong — a missing
 * reverse edge makes one side of a sibling pair think it has no family.</p>
 */
class RelationWebPortAdapterTest {

    private static final long PROJECT = 1L;

    private RelationWebStoreService store;

    private CharacterQueryPort characters;

    private CharacterEdgePort edges;

    private RelationWebPortAdapter adapter;

    @BeforeEach
    void setUp() {
        store = mock(RelationWebStoreService.class);
        characters = mock(CharacterQueryPort.class);
        edges = mock(CharacterEdgePort.class);
        adapter = new RelationWebPortAdapter(store, characters, edges);
        when(characters.profileByName(PROJECT, "阿桂")).thenReturn(profile(11L, "阿桂", 30, "female"));
        when(characters.profileByName(PROJECT, "阿福")).thenReturn(profile(12L, "阿福", 28, "male"));
    }

    @Test
    @DisplayName("落边：对称关系写两行，方向关系只写一行，类型优先用世界语言文案")
    void applyCastEdgesWritesBothDirectionsForSymmetricCodes() {
        when(store.castEdgesOf(PROJECT)).thenReturn(List.of(
                new RelationEdgeView("阿桂", "阿福", "SIBLING", "兄妹", "同父异母", false)));

        assertEquals(2, adapter.applyCastEdges(PROJECT), "兄妹双向各一行");

        ArgumentCaptor<CharacterEdgeDraft> drafts = ArgumentCaptor.forClass(CharacterEdgeDraft.class);
        verify(edges, times(2)).upsertEdge(drafts.capture());
        List<CharacterEdgeDraft> written = drafts.getAllValues();
        assertEquals(11L, written.get(0).fromCharacterId());
        assertEquals(12L, written.get(0).toCharacterId());
        assertEquals("兄妹", written.get(0).relationType(), "展示文案进了玩家看得见的那一列");
        assertEquals(12L, written.get(1).fromCharacterId());
        assertEquals(11L, written.get(1).toCharacterId());
    }

    @Test
    @DisplayName("落边：亲子这类方向关系不反向写；没有文案时落世界语言称呼而不是裸码")
    void applyCastEdgesKeepsDirectionalCodesSingle() {
        when(store.castEdgesOf(PROJECT)).thenReturn(List.of(
                new RelationEdgeView("阿桂", "阿福", "CHILD", null, "阿福是她收养的孩子", false)));

        assertEquals(1, adapter.applyCastEdges(PROJECT));
        ArgumentCaptor<CharacterEdgeDraft> draft = ArgumentCaptor.forClass(CharacterEdgeDraft.class);
        verify(edges).upsertEdge(draft.capture());
        assertEquals("子女", draft.getValue().relationType());
    }

    @Test
    @DisplayName("落边：名字解析不到就跳过，不阻断其余关系；自环与空关系网不写任何行")
    void applyCastEdgesSkipsUnresolvedNames() {
        when(characters.profileByName(PROJECT, "无名")).thenReturn(null);
        when(store.castEdgesOf(PROJECT)).thenReturn(List.of(
                new RelationEdgeView("阿桂", "无名", "FRIEND", null, null, false),
                new RelationEdgeView("阿桂", "阿桂", "FRIEND", null, null, false)));

        assertEquals(0, adapter.applyCastEdges(PROJECT));
        verify(edges, never()).upsertEdge(any());

        when(store.castEdgesOf(PROJECT)).thenReturn(List.of());
        assertEquals(0, adapter.applyCastEdges(PROJECT));
    }

    @Test
    @DisplayName("槽位视图：锚点姓名/年龄/性别取自角色档案，槽位缺锚点时留空而不是抛异常")
    void pendingSlotsCarryAnchorProfile() {
        when(store.pendingSeeds(PROJECT, 5)).thenReturn(List.of(
                seed(200L, 11L, "PARENT", 0, 46, 70),
                seed(201L, 99L, "FRIEND", 0, 20, 40)));
        when(characters.profileInProject(11L, PROJECT)).thenReturn(profile(11L, "阿桂", 30, "female"));
        when(characters.profileInProject(99L, PROJECT)).thenReturn(null);

        List<RelationSlotView> slots = adapter.pendingSlots(PROJECT, 5);

        assertEquals(2, slots.size());
        assertEquals("阿桂", slots.get(0).anchorName());
        assertEquals(30, slots.get(0).anchorAge().intValue());
        assertEquals("female", slots.get(0).anchorGender());
        assertEquals(46, slots.get(0).ageMin().intValue());
        assertEquals(Boolean.FALSE, slots.get(0).cohabit());
        assertNull(slots.get(1).anchorName(), "锚点已不存在时槽位仍然可读");
    }

    @Test
    @DisplayName("整网视图：边与槽位一起返回，没有关系网时给空视图而不是 null")
    void webOfReturnsEdgesAndSlots() {
        when(store.castEdgesOf(PROJECT)).thenReturn(List.of(
                new RelationEdgeView("阿桂", "阿福", "SIBLING", "兄妹", null, false)));
        when(store.seedsOf(PROJECT)).thenReturn(List.of(seed(200L, 11L, "PARENT", 0, 46, 70)));
        when(characters.profileInProject(11L, PROJECT)).thenReturn(profile(11L, "阿桂", 30, "female"));

        RelationWebView view = adapter.webOf(PROJECT);
        assertEquals(1, view.castEdges().size());
        assertEquals(1, view.slots().size());

        when(store.castEdgesOf(PROJECT)).thenReturn(List.of());
        when(store.seedsOf(PROJECT)).thenReturn(List.of());
        assertEquals(RelationWebView.EMPTY, adapter.webOf(PROJECT));
    }

    @Test
    @DisplayName("补位：名字能解析才标记已补，解析不到时槽位保持待补")
    void markFilledResolvesNameFirst() {
        when(characters.profileByName(PROJECT, "阿福")).thenReturn(profile(12L, "阿福", 28, "male"));
        when(characters.profileByName(PROJECT, "幽灵")).thenReturn(null);
        when(store.markFilled(PROJECT, 200L, 12L)).thenReturn(true);

        adapter.markFilled(PROJECT, 200L, "阿福");
        verify(store).markFilled(PROJECT, 200L, 12L);

        adapter.markFilled(PROJECT, 201L, "幽灵");
        verify(store, never()).markFilled(eq(PROJECT), eq(201L), anyLong());

        adapter.markFilled(PROJECT, 202L, "   ");
        verify(store, never()).markFilled(eq(PROJECT), eq(202L), anyLong());
        adapter.markSkipped(PROJECT, 203L);
        verify(store).markSkipped(PROJECT, 203L);
    }

    @Test
    @DisplayName("已补槽位：只返回状态为 FILLED 且带补位人 id 的行，待补与放弃的不算")
    void filledSlotsOnlyReturnSettledSlots() {
        ActorWorldgenRelationSeed filled = seed(200L, 11L, "MENTOR", 0, 33, 60);
        filled.setStatus(ActorWorldgenRelationSeed.STATUS_FILLED);
        filled.setFilledCharacterId(31L);
        filled.setDisplayRole("引路的师父");
        ActorWorldgenRelationSeed skipped = seed(201L, 11L, "FRIEND", 0, 20, 40);
        skipped.setStatus(ActorWorldgenRelationSeed.STATUS_SKIPPED);
        skipped.setFilledCharacterId(32L);
        ActorWorldgenRelationSeed pending = seed(202L, 11L, "FRIEND", 1, 20, 40);
        when(store.seedsOf(PROJECT)).thenReturn(List.of(filled, skipped, pending));

        List<com.holzyn.actor.shared.dto.worldgen.FilledSlotView> slots = adapter.filledSlots(PROJECT);

        assertEquals(1, slots.size());
        assertEquals(200L, slots.get(0).seedId());
        assertEquals(11L, slots.get(0).anchorCharacterId());
        assertEquals("MENTOR", slots.get(0).relationCode());
        assertEquals("引路的师父", slots.get(0).displayRole());
        assertEquals(31L, slots.get(0).characterId());
    }

    // ==================== fixtures ====================

    private static ActorWorldgenRelationSeed seed(Long id, Long anchorId, String code, int slotIndex,
                                                  Integer ageMin, Integer ageMax) {
        ActorWorldgenRelationSeed seed = new ActorWorldgenRelationSeed();
        seed.setId(id);
        seed.setProjectId(PROJECT);
        seed.setWebId(10L);
        seed.setAnchorCharacterId(anchorId);
        seed.setRelationCode(code);
        seed.setSlotIndex(slotIndex);
        seed.setStatus(ActorWorldgenRelationSeed.STATUS_PENDING);
        seed.setAgeMin(ageMin);
        seed.setAgeMax(ageMax);
        seed.setRequiredFlag(Boolean.TRUE);
        seed.setCohabit(Boolean.FALSE);
        seed.setDisplayRole("母亲");
        return seed;
    }

    private static CharacterProfileView profile(long id, String name, int age, String gender) {
        return new CharacterProfileView(id, name, null, gender, null, age, null, null, null,
                false, null, null, "special", null, null, null, null, null, false, false, PROJECT);
    }
}
