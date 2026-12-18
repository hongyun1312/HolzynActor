package com.holzyn.actor.domain.crowd.service;

import com.holzyn.actor.domain.npc.profile.entity.ActorCharacter;
import com.holzyn.actor.domain.npc.profile.repository.ActorCharacterRepository;
import com.holzyn.actor.shared.dto.character.CharacterEdgeDraft;
import com.holzyn.actor.shared.dto.worldgen.RelationSlotView;
import com.holzyn.actor.shared.i18n.RequestLanguage;
import com.holzyn.actor.shared.port.character.CharacterEdgePort;
import com.holzyn.actor.shared.port.worldgen.RelationWebPort;
import com.holzyn.actor.shared.util.RelationCodes;
import com.holzyn.actor.shared.view.ContentLanguage;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Settling a filled slot: closing it in the web and writing the edge that makes the new resident
 * reachable from the anchor.
 *
 * The direction cases matter because the relation table stores one row per direction: a parent
 * edge that points the wrong way reads as "the mother is the daughter" to every consumer.
 */
class RelationFillSettlementTest {

    private static final long PROJECT = 1L;

    private static RelationSlotView slot(String anchor, String code, String role, long seedId) {
        return new RelationSlotView(seedId, anchor, 43, "female", code, role, null,
                46, 59, null, null, null, "阿桂的娘", false);
    }

    private static ActorCharacter character(long id, String name) {
        ActorCharacter c = new ActorCharacter();
        c.setId(id);
        c.setName(name);
        return c;
    }

    private RelationFillSettlement settlement(RelationWebPort web, CharacterEdgePort edges) {
        ActorCharacterRepository characters = mock(ActorCharacterRepository.class);
        when(characters.findByProjectIdAndDeletedOrderByIdAsc(PROJECT, 0))
                .thenReturn(List.of(character(11L, "芦知潮"), character(12L, "阮阿篾")));
        return new RelationFillSettlement(web, edges, characters);
    }

    @Test
    void aParentSlotPutsTheNewPersonAtTheSource() {
        RelationWebPort web = mock(RelationWebPort.class);
        CharacterEdgePort edges = mock(CharacterEdgePort.class);
        RelationFillSettlement settlement = settlement(web, edges);
        settlement.remember(PROJECT, "周氏", slot("芦知潮", RelationCodes.PARENT, "母亲", 7L), -1, null);

        int written = settlement.settle(PROJECT, List.of(new RelationFillSettlement.Saved("周氏", 100L)));

        assertEquals(1, written);
        verify(web).markFilled(PROJECT, 7L, "周氏");
        ArgumentCaptor<CharacterEdgeDraft> captor = ArgumentCaptor.forClass(CharacterEdgeDraft.class);
        verify(edges).upsertEdge(captor.capture());
        CharacterEdgeDraft draft = captor.getValue();
        assertEquals(100L, draft.fromCharacterId(), "父母边从父母指向子女");
        assertEquals(11L, draft.toCharacterId());
        assertEquals("母亲", draft.relationType(), "世界语言的称呼优先");
    }

    @Test
    void aChildSlotPointsAwayFromTheAnchor() {
        RelationWebPort web = mock(RelationWebPort.class);
        CharacterEdgePort edges = mock(CharacterEdgePort.class);
        RelationFillSettlement settlement = settlement(web, edges);
        settlement.remember(PROJECT, "阿沅", slot("芦知潮", RelationCodes.CHILD, null, 8L), -1, null);

        settlement.settle(PROJECT, List.of(new RelationFillSettlement.Saved("阿沅", 101L)));

        ArgumentCaptor<CharacterEdgeDraft> captor = ArgumentCaptor.forClass(CharacterEdgeDraft.class);
        verify(edges).upsertEdge(captor.capture());
        assertEquals(11L, captor.getValue().fromCharacterId(), "子女边从锚点指向子女");
        assertEquals(101L, captor.getValue().toCharacterId());
        assertEquals("子女", captor.getValue().relationType(), "没给称呼时落世界语言称呼，不落裸码");
    }

    @Test
    void aSiblingSlotIsWrittenInBothDirections() {
        RelationWebPort web = mock(RelationWebPort.class);
        CharacterEdgePort edges = mock(CharacterEdgePort.class);
        RelationFillSettlement settlement = settlement(web, edges);
        settlement.remember(PROJECT, "芦承川", slot("芦知潮", RelationCodes.SIBLING, null, 9L), -1, null);

        int written = settlement.settle(PROJECT, List.of(new RelationFillSettlement.Saved("芦承川", 102L)));

        assertEquals(2, written);
        verify(edges, times(2)).upsertEdge(any(CharacterEdgeDraft.class));
    }

    @Test
    void anUnknownAnchorStillClosesTheSlotButWritesNoEdge() {
        RelationWebPort web = mock(RelationWebPort.class);
        CharacterEdgePort edges = mock(CharacterEdgePort.class);
        RelationFillSettlement settlement = settlement(web, edges);
        settlement.remember(PROJECT, "无名氏", slot("不存在的人", RelationCodes.FRIEND, null, 10L), -1, null);

        int written = settlement.settle(PROJECT, List.of(new RelationFillSettlement.Saved("无名氏", 103L)));

        assertEquals(0, written);
        verify(web).markFilled(PROJECT, 10L, "无名氏");
        verify(edges, never()).upsertEdge(any(CharacterEdgeDraft.class));
    }

    @Test
    void aCircleLinksEveryPairAndOneOutwardEdge() {
        RelationWebPort web = mock(RelationWebPort.class);
        CharacterEdgePort edges = mock(CharacterEdgePort.class);
        RelationFillSettlement settlement = settlement(web, edges);
        RelationFillPlan.Circle circle = new RelationFillPlan.Circle(2, "北岸老宅巷", "芦知潮", "北岸老宅巷");
        settlement.remember(PROJECT, "阿沅", null, 0, circle);
        settlement.remember(PROJECT, "阿汀", null, 0, circle);

        int written = settlement.settle(PROJECT, List.of(
                new RelationFillSettlement.Saved("阿沅", 201L),
                new RelationFillSettlement.Saved("阿汀", 202L)));

        assertEquals(4, written, "圈内 1 对（双向 2 行）+ 外连 1 条（双向 2 行）");
        verify(web, never()).markFilled(anyLong(), anyLong(), any());
        ArgumentCaptor<CharacterEdgeDraft> captor = ArgumentCaptor.forClass(CharacterEdgeDraft.class);
        verify(edges, times(4)).upsertEdge(captor.capture());
        assertEquals("朋友", captor.getAllValues().get(0).relationType());
    }

    @Test
    void circleNotesFollowTheWorldLanguage() {
        RelationWebPort web = mock(RelationWebPort.class);
        CharacterEdgePort edges = mock(CharacterEdgePort.class);
        RelationFillSettlement settlement = settlement(web, edges);
        RelationFillPlan.Circle circle = new RelationFillPlan.Circle(2, "北岸老宅巷", "芦知潮", "北岸老宅巷");
        settlement.remember(PROJECT, "阿沅", null, 0, circle);
        settlement.remember(PROJECT, "阿汀", null, 0, circle);

        try (RequestLanguage.Scope ignored = RequestLanguage.scope(ContentLanguage.EN_US)) {
            settlement.settle(PROJECT, List.of(
                    new RelationFillSettlement.Saved("阿沅", 201L),
                    new RelationFillSettlement.Saved("阿汀", 202L)));
        }

        ArgumentCaptor<CharacterEdgeDraft> captor = ArgumentCaptor.forClass(CharacterEdgeDraft.class);
        verify(edges, times(4)).upsertEdge(captor.capture());
        assertTrue(captor.getAllValues().get(0).description().startsWith("Old acquaintances"),
                "圈内描述随世界语言：" + captor.getAllValues().get(0).description());
        assertTrue(captor.getAllValues().get(2).description().contains("known through"),
                "外连描述随世界语言：" + captor.getAllValues().get(2).description());
        assertEquals("friend", captor.getAllValues().get(0).relationType(), "类型也随世界语言");
    }

    @Test
    void aNameThatWasNeverRememberedIsIgnored() {
        RelationWebPort web = mock(RelationWebPort.class);
        CharacterEdgePort edges = mock(CharacterEdgePort.class);
        RelationFillSettlement settlement = settlement(web, edges);

        int written = settlement.settle(PROJECT, List.of(new RelationFillSettlement.Saved("自由居民", 300L)));

        assertEquals(0, written);
        verifyNoInteractions(web);
        verifyNoInteractions(edges);
    }

    @Test
    void settlingTheSameNameTwiceWritesTheEdgeOnce() {
        RelationWebPort web = mock(RelationWebPort.class);
        CharacterEdgePort edges = mock(CharacterEdgePort.class);
        RelationFillSettlement settlement = settlement(web, edges);
        settlement.remember(PROJECT, "周氏", slot("芦知潮", RelationCodes.PARENT, "母亲", 7L), -1, null);

        settlement.settle(PROJECT, List.of(new RelationFillSettlement.Saved("周氏", 100L)));
        int second = settlement.settle(PROJECT, List.of(new RelationFillSettlement.Saved("周氏", 100L)));

        assertEquals(0, second, "同一补位只结算一次");
        verify(edges, times(1)).upsertEdge(any(CharacterEdgeDraft.class));
    }
}
