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

package com.holzyn.actor.domain.character.service;

import com.holzyn.actor.domain.npc.profile.entity.ActorCharacter;
import com.holzyn.actor.domain.npc.profile.repository.ActorCharacterRepository;
import com.holzyn.actor.domain.npc.relation.entity.ActorCharacterRelation;
import com.holzyn.actor.domain.npc.relation.repository.ActorCharacterRelationRepository;
import com.holzyn.actor.shared.dto.character.CharacterEdgeDraft;
import com.holzyn.actor.shared.dto.character.RelationConsistencySummary;
import com.holzyn.actor.shared.dto.worldgen.FilledSlotView;
import com.holzyn.actor.shared.dto.worldgen.RelationEdgeView;
import com.holzyn.actor.shared.dto.worldgen.RelationSlotView;
import com.holzyn.actor.shared.dto.worldgen.RelationWebView;
import com.holzyn.actor.shared.port.character.CharacterCommandPort;
import com.holzyn.actor.shared.port.character.CharacterEdgePort;
import com.holzyn.actor.shared.port.worldgen.RelationWebPort;
import com.holzyn.actor.shared.util.RelationCodes;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Wiring of one consistency pass: what it reads, in which order, and which writer each repair goes
 * through.
 *
 * The rules themselves are covered by {@link RelationConsistencyPlanTest}; this test is about the
 * seam between them and the module — a world without a web must not be touched, the design has to
 * land before the table is read, and each kind of repair must reach the writer that owns it.
 */
class RelationConsistencyServiceTest {

    private static final long PROJECT = 7L;

    private static ActorCharacter character(long id, String name, String type, int age, String gender) {
        ActorCharacter c = new ActorCharacter();
        c.setId(id);
        c.setName(name);
        c.setType(type);
        c.setAge(age);
        c.setGender(gender);
        return c;
    }

    private static ActorCharacterRelation relation(long id, long from, long to, String type) {
        ActorCharacterRelation r = new ActorCharacterRelation();
        r.setId(id);
        r.setFromCharacterId(from);
        r.setToCharacterId(to);
        r.setRelationType(type);
        return r;
    }

    private static RelationEdgeView edge(String from, String to, String code, String label) {
        return new RelationEdgeView(from, to, code, label, "一句关系说明", false);
    }

    private record Fixture(RelationConsistencyService service, RelationWebPort web,
                           CharacterRelationService relations, CharacterEdgePort edges,
                           CharacterCommandPort commands, ActorCharacterRepository characters,
                           ActorCharacterRelationRepository rows) {
    }

    private static Fixture fixture(List<ActorCharacter> people, List<ActorCharacterRelation> stored,
                                   List<RelationEdgeView> designed, List<FilledSlotView> slots) {
        RelationWebPort web = mock(RelationWebPort.class);
        CharacterRelationService relations = mock(CharacterRelationService.class);
        CharacterEdgePort edges = mock(CharacterEdgePort.class);
        CharacterCommandPort commands = mock(CharacterCommandPort.class);
        ActorCharacterRepository characters = mock(ActorCharacterRepository.class);
        ActorCharacterRelationRepository rows = mock(ActorCharacterRelationRepository.class);
        List<RelationSlotView> viewSlots = new ArrayList<>();
        for (FilledSlotView slot : slots) {
            viewSlots.add(new RelationSlotView(slot.seedId(), null, null, null, slot.relationCode(),
                    slot.displayRole(), null, null, null, null, null, null, null, false));
        }
        when(web.webOf(PROJECT)).thenReturn(new RelationWebView(designed, viewSlots));
        when(web.filledSlots(PROJECT)).thenReturn(slots);
        when(web.applyCastEdges(PROJECT)).thenReturn(2);
        when(characters.findByProjectIdAndDeletedOrderByIdAsc(PROJECT, 0)).thenReturn(people);
        when(rows.findByProjectId(PROJECT)).thenReturn(stored);
        RelationConsistencyService service = new RelationConsistencyService(web, relations, edges, commands,
                characters, rows);
        return new Fixture(service, web, relations, edges, commands, characters, rows);
    }

    @Test
    void aWorldWithoutAWebIsLeftAlone() {
        Fixture fixture = fixture(List.of(character(1L, "芦知潮", "special", 25, "女")),
                List.of(relation(1L, 1L, 1L, "旧识")), List.of(), List.of());

        RelationConsistencySummary summary = fixture.service().reconcile(PROJECT);

        assertFalse(summary.designed());
        assertEquals(0, summary.rows());
        verify(fixture.web(), never()).applyCastEdges(anyLong());
        verifyNoInteractions(fixture.relations(), fixture.edges(), fixture.commands());
    }

    @Test
    void theDesignIsAppliedBeforeTheTableIsRead() {
        Fixture fixture = fixture(List.of(character(1L, "芦知潮", "special", 25, "女"),
                        character(2L, "芦承川", "special", 25, "男")),
                List.of(relation(1L, 1L, 2L, "兄妹"), relation(2L, 2L, 1L, "兄妹")),
                List.of(edge("芦知潮", "芦承川", RelationCodes.SIBLING, "兄妹")), List.of());

        RelationConsistencySummary summary = fixture.service().reconcile(PROJECT);

        assertTrue(summary.designed());
        assertEquals(2, summary.written(), "落边两行（对称关系双向）");
        assertEquals(2, summary.rows());
        assertEquals(0, summary.violations());
        InOrder order = inOrder(fixture.web(), fixture.rows());
        order.verify(fixture.web()).applyCastEdges(PROJECT);
        order.verify(fixture.rows()).findByProjectId(PROJECT);
        verifyNoInteractions(fixture.relations(), fixture.edges(), fixture.commands());
    }

    @Test
    void aSelfLoopIsDeletedThroughTheRelationService() {
        Fixture fixture = fixture(List.of(character(1L, "芦知潮", "special", 25, "女"),
                        character(2L, "芦承川", "special", 25, "男")),
                List.of(relation(1L, 1L, 1L, "旧识"), relation(2L, 1L, 2L, "兄妹")),
                List.of(edge("芦知潮", "芦承川", RelationCodes.SIBLING, "兄妹")), List.of());
        when(fixture.relations().removeRows(PROJECT, List.of(1L))).thenReturn(1);

        RelationConsistencySummary summary = fixture.service().reconcile(PROJECT);

        verify(fixture.relations()).removeRows(PROJECT, List.of(1L));
        assertEquals(1, summary.removed());
        assertEquals(2, summary.rows(), "原有 2 行 - 删除 1 行 + 补上缺的反向边 1 行");
    }

    @Test
    void aSlotWithoutItsEdgeIsWrittenThroughTheEdgePort() {
        Fixture fixture = fixture(List.of(character(1L, "芦知潮", "special", 25, "女"),
                        character(3L, "涂阿篙", "common", 52, "男")),
                List.of(),
                List.of(), List.of(new FilledSlotView(101L, 1L, RelationCodes.MENTOR, "引路的师父", 3L)));

        RelationConsistencySummary summary = fixture.service().reconcile(PROJECT);

        ArgumentCaptor<CharacterEdgeDraft> captor = ArgumentCaptor.forClass(CharacterEdgeDraft.class);
        verify(fixture.edges()).upsertEdge(captor.capture());
        CharacterEdgeDraft draft = captor.getValue();
        assertEquals(3L, draft.fromCharacterId(), "师父边从师父指向徒弟");
        assertEquals(1L, draft.toCharacterId());
        assertEquals("引路的师父", draft.relationType());
        assertEquals(3, summary.written(), "落边 2 行 + 补边 1 行");
        assertEquals(1, summary.rows());
        assertEquals(0, summary.violations());
    }

    @Test
    void aResidentOutsideTheBandIsCorrectedThroughTheCommandPort() {
        Fixture fixture = fixture(List.of(character(1L, "芦知潮", "special", 25, "女"),
                        character(3L, "涂阿篙", "common", 30, "男")),
                List.of(relation(1L, 3L, 1L, "引路的师父")),
                List.of(), List.of(new FilledSlotView(101L, 1L, RelationCodes.MENTOR, "引路的师父", 3L)));

        RelationConsistencySummary summary = fixture.service().reconcile(PROJECT);

        verify(fixture.commands()).applyStage(3L, null, 33, null);
        assertEquals(1, summary.agesAdjusted());
        assertEquals(1, summary.rows());
        verifyNoInteractions(fixture.edges());
    }

    @Test
    void aFailureAfterTheWebWasFoundKeepsTheDesign() {
        Fixture fixture = fixture(List.of(character(1L, "芦知潮", "special", 25, "女"),
                        character(2L, "芦承川", "special", 25, "男")),
                List.of(), List.of(edge("芦知潮", "芦承川", RelationCodes.SIBLING, "兄妹")), List.of());
        when(fixture.web().applyCastEdges(PROJECT)).thenThrow(new IllegalStateException("库不可写"));

        RelationConsistencySummary summary = fixture.service().reconcile(PROJECT);

        assertTrue(summary.designed(), "关系网已确认存在，不能退回 AI 识别");
        assertEquals(1, summary.violations());
        assertTrue(summary.notes().get(0).contains("库不可写"));
        verifyNoInteractions(fixture.relations(), fixture.edges(), fixture.commands());
    }
}
