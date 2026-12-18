package com.holzyn.actor.domain.dialogue.service;

import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.domain.dialogue.entity.ActorDialogueSession;
import com.holzyn.actor.domain.dialogue.entity.ActorTalkGroupMember;
import com.holzyn.actor.domain.dialogue.repository.ActorTalkGroupMemberRepository;
import com.holzyn.actor.domain.dialogue.vo.DialogueGroupMemberVO;
import com.holzyn.actor.domain.dialogue.vo.DialogueSessionVO;
import com.holzyn.actor.shared.dto.character.CharacterProfileView;
import com.holzyn.actor.shared.dto.character.NpcInnerStateView;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import com.holzyn.actor.shared.port.character.NpcStatePort;
import com.holzyn.actor.shared.dto.world.WorldLocationView;
import com.holzyn.actor.shared.port.world.LocationQueryPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import org.mockito.ArgumentCaptor;
import com.holzyn.actor.domain.dialogue.service.DialogueGroupService;
import com.holzyn.actor.domain.dialogue.service.DialogueSessionService;

/**
 * Unit tests for the group chat roster, with no AI involved.
 *
 * Covers member seeding on creation (explicit scene and busiest scene), roster recomputation on a
 * scene switch with invites preserved, inviting (manual flag, duplicate 400, other project 404),
 * removal, member ordering (present before invites), the awake filter and non-group rejection.
 */
class DialogueGroupServiceTest {

    private DialogueSessionService sessionService;
    private ActorTalkGroupMemberRepository memberRepository;
    private CharacterQueryPort characterQueryPort;
    private NpcStatePort npcStatePort;
    private DialogueGroupService service;

    @BeforeEach
    void setUp() {
        sessionService = mock(DialogueSessionService.class);
        memberRepository = mock(ActorTalkGroupMemberRepository.class);
        characterQueryPort = mock(CharacterQueryPort.class);
        npcStatePort = mock(NpcStatePort.class);
        service = new DialogueGroupService();
        ReflectionTestUtils.setField(service, "sessionService", sessionService);
        ReflectionTestUtils.setField(service, "memberRepository", memberRepository);
        ReflectionTestUtils.setField(service, "characterQueryPort", characterQueryPort);
        ReflectionTestUtils.setField(service, "npcStatePort", npcStatePort);
        // Default: every roster ref resolves to a live non-player character; ghost cases override this.
        when(characterQueryPort.profileInProject(anyLong(), anyLong()))
                .thenAnswer(inv -> ch(inv.getArgument(0), "成员", 10L, "村口"));
        // Project characters: np1/np2 at the village gate, np3/np4 at the school.
        when(characterQueryPort.profilesOfProject(1L))
                .thenReturn(List.of(ch(1L, "沈守拙", 10L, "村口"), ch(2L, "林听竹", 10L, "村口"),
                        ch(3L, "陈墨", 20L, "学堂"), ch(4L, "柳三娘", 20L, "学堂")));
    }

    /** Character profile fixture, filling only id, name and location. */
    private CharacterProfileView ch(Long id, String name, Long locationId, String location) {
        return new CharacterProfileView(id, name, null, null, null, null, null, null, null,
                false, null, null, null, location, locationId, null, null, null, false, false, 1L);
    }

    /** Player avatar fixture. */
    private static CharacterProfileView player(Long id, String name, Long locationId, String location) {
        return new CharacterProfileView(id, name, null, null, null, null, null, null, null,
                false, null, null, "special", location, locationId, null, null, null, false, true, 1L, null);
    }

    /** State fixture, filling only the activity state; null means no state row exists. */
    private static NpcInnerStateView innerState(String activityState) {
        return new NpcInnerStateView(null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, activityState);
    }

    private ActorDialogueSession groupSession() {
        ActorDialogueSession s = new ActorDialogueSession();
        s.setId(7L);
        s.setProjectId(1L);
        s.setType("group");
        s.setLocationId(10L);
        s.setLocationName("村口");
        return s;
    }

    private DialogueSessionVO vo() {
        return new DialogueSessionVO(7L, 1L, "群聊", "group", null, null, "村口", null, null,
                "active", 0L, LocalDateTime.now(), LocalDateTime.now());
    }

    private ActorTalkGroupMember member(Long id, String ref, String name, String source) {
        ActorTalkGroupMember m = new ActorTalkGroupMember();
        m.setId(id);
        m.setSessionId(7L);
        m.setCharacterRef(ref);
        m.setCharacterName(name);
        m.setSource(source);
        m.setCreatedAt(LocalDateTime.now());
        return m;
    }

    // ==================== creation ====================

    @Test
    @SuppressWarnings("unchecked")
    void createGroupInitsPresentMembersAtExplicitLocation() {
        when(sessionService.create(1L, 1L, "group", null, "群聊")).thenReturn(vo());
        when(sessionService.get(1L, 7L)).thenReturn(vo());
        when(sessionService.require(1L, 7L)).thenReturn(groupSession());
        when(memberRepository.findBySessionIdAndCharacterRef(eq(7L), any())).thenReturn(Optional.empty());

        DialogueSessionVO created = service.createGroup(1L, 1L, 10L, "群聊");

        assertEquals(7L, created.id());
        // Session write path: updateLocation receives the resolved scene.
        verify(sessionService).updateLocation(1L, 7L, 10L, "村口");
        // Presence rows: np1/np2 are at this scene, np3/np4 are at the school and stay out.
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<ActorTalkGroupMember>> captor = ArgumentCaptor.forClass(List.class);
        verify(memberRepository).saveAll(captor.capture());
        List<ActorTalkGroupMember> rows = captor.getValue();
        assertEquals(2, rows.size());
        assertTrue(rows.stream().anyMatch(r -> "npc:1".equals(r.getCharacterRef()) && "沈守拙".equals(r.getCharacterName())));
        assertTrue(rows.stream().anyMatch(r -> "npc:2".equals(r.getCharacterRef()) && DialogueGroupService.SOURCE_PRESENT.equals(r.getSource())));
        assertTrue(rows.stream().noneMatch(r -> "npc:3".equals(r.getCharacterRef())));
    }

    @Test
    @SuppressWarnings("unchecked")
    void createGroupSkipsPlayerAvatar() {
        when(sessionService.create(1L, 1L, "group", null, "群聊")).thenReturn(vo());
        when(sessionService.get(1L, 7L)).thenReturn(vo());
        when(sessionService.require(1L, 7L)).thenReturn(groupSession());
        when(memberRepository.findBySessionIdAndCharacterRef(eq(7L), any())).thenReturn(Optional.empty());
        when(characterQueryPort.profilesOfProject(1L)).thenReturn(List.of(
                ch(1L, "沈守拙", 10L, "村口"),
                player(9L, "旅行者", 10L, "村口")));

        service.createGroup(1L, 1L, 10L, "群聊");

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<ActorTalkGroupMember>> captor = ArgumentCaptor.forClass(List.class);
        verify(memberRepository).saveAll(captor.capture());
        assertTrue(captor.getValue().stream().noneMatch(r -> "npc:9".equals(r.getCharacterRef())),
                "player avatar must never join the group as an NPC member");
        assertTrue(captor.getValue().stream().anyMatch(r -> "npc:1".equals(r.getCharacterRef())));
    }

    @Test
    void membersHideLegacyPlayerRows() {
        when(sessionService.require(1L, 7L)).thenReturn(groupSession());
        when(memberRepository.findBySessionIdOrderByIdAsc(7L)).thenReturn(List.of(
                member(1L, "npc:1", "沈守拙", DialogueGroupService.SOURCE_PRESENT),
                member(2L, "npc:9", "旅行者", DialogueGroupService.SOURCE_PRESENT)));
        when(characterQueryPort.profileInProject(eq(9L), eq(1L))).thenReturn(player(9L, "旅行者", 10L, "村口"));

        List<DialogueGroupMemberVO> list = service.members(1L, 7L);

        assertEquals(1, list.size());
        assertEquals("npc:1", list.get(0).characterRef());
    }

    @Test
    @SuppressWarnings("unchecked")
    void createGroupAutoPicksMostPopulatedLocation() {
        when(sessionService.create(1L, 1L, "group", null, null)).thenReturn(vo());
        when(sessionService.get(1L, 7L)).thenReturn(vo());
        when(sessionService.require(1L, 7L)).thenReturn(groupSession());
        when(memberRepository.findBySessionIdAndCharacterRef(eq(7L), any())).thenReturn(Optional.empty());

        service.createGroup(1L, 1L, null, null);

        // Busiest scene wins; a tie goes to the smaller character id, so the gate (10) beats the school.
        verify(sessionService).updateLocation(1L, 7L, 10L, "村口");
        verify(memberRepository).saveAll(anyList());
    }

    // ==================== scene switch ====================

    @Test
    @SuppressWarnings("unchecked")
    void changeLocationRecomputesPresentKeepsManual() {
        // The session object is mutable: updateLocation applies the new scene to it.
        ActorDialogueSession gs = groupSession();
        when(sessionService.require(1L, 7L)).thenReturn(gs);
        when(sessionService.get(1L, 7L)).thenReturn(vo());
        org.mockito.Mockito.doAnswer(inv -> {
            gs.setLocationId(inv.getArgument(2));
            gs.setLocationName(inv.getArgument(3));
            return null;
        }).when(sessionService).updateLocation(1L, 7L, 20L, "学堂");
        // Existing roster: one present member plus one invite.
        when(memberRepository.findBySessionIdOrderByIdAsc(7L))
                .thenReturn(List.of(member(1L, "npc:1", "沈守拙", DialogueGroupService.SOURCE_PRESENT),
                        member(2L, "npc:3", "陈墨", DialogueGroupService.SOURCE_MANUAL)));
        when(memberRepository.findBySessionIdAndCharacterRef(eq(7L), eq("npc:4"))).thenReturn(Optional.empty());
        when(memberRepository.findBySessionIdAndCharacterRef(eq(7L), eq("npc:3"))).thenReturn(
                Optional.of(member(2L, "npc:3", "陈墨", DialogueGroupService.SOURCE_MANUAL)));

        service.changeLocation(1L, 7L, 20L);

        // Session location moves to the school.
        verify(sessionService).updateLocation(1L, 7L, 20L, "学堂");
        // Present rows are dropped, the invite survives.
        verify(memberRepository).deleteBySessionIdAndSource(7L, DialogueGroupService.SOURCE_PRESENT);
        // Scene members: np3 is already invited and is not duplicated, np4 is added as present.
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<ActorTalkGroupMember>> captor = ArgumentCaptor.forClass(List.class);
        verify(memberRepository).saveAll(captor.capture());
        List<ActorTalkGroupMember> rows = captor.getValue();
        assertEquals(1, rows.size());
        assertEquals("npc:4", rows.get(0).getCharacterRef());
        assertEquals(DialogueGroupService.SOURCE_PRESENT, rows.get(0).getSource());
    }

    @Test
    void changeLocationOnSingleSessionRejected() {
        ActorDialogueSession single = new ActorDialogueSession();
        single.setId(7L);
        single.setProjectId(1L);
        single.setType("single");
        when(sessionService.require(1L, 7L)).thenReturn(single);

        BizException e = assertThrows(BizException.class, () -> service.changeLocation(1L, 7L, 20L));
        assertTrue(e.getMessage().contains("仅群聊会话"));
        verify(sessionService, never()).updateLocation(any(), any(), any(), any());
    }

    @Test
    void changeLocationResolvesNameFromWorldLocationTableWhenLocationEmpty() {
        // A scene with nobody in it has no character location to borrow a name from, so the world
        // location catalog is the primary source; otherwise the session name is lost and search by
        // location name stops working.
        LocationQueryPort wlr = mock(LocationQueryPort.class);
        ReflectionTestUtils.setField(service, "worldLocationRepository", wlr);
        when(wlr.findById(99L)).thenReturn(new WorldLocationView(99L, "青禾村古井", null, null,
                null, null, null, null, null, null));

        ActorDialogueSession gs = groupSession();
        when(sessionService.require(1L, 7L)).thenReturn(gs);
        when(sessionService.get(1L, 7L)).thenReturn(vo());
        when(memberRepository.findBySessionIdOrderByIdAsc(7L)).thenReturn(List.of());

        service.changeLocation(1L, 7L, 99L);

        verify(sessionService).updateLocation(1L, 7L, 99L, "青禾村古井");
    }

    // ==================== invite and remove ====================

    @Test
    void inviteAddsManualMember() {
        when(sessionService.require(1L, 7L)).thenReturn(groupSession());
        when(characterQueryPort.profileInProject(5L, 1L)).thenReturn(ch(5L, "赵铁柱", null, "铁匠铺"));
        when(memberRepository.findBySessionIdAndCharacterRef(7L, "npc:5")).thenReturn(Optional.empty());
        // After inviting, the roster is the present members plus the new invite.
        when(memberRepository.findBySessionIdOrderByIdAsc(7L))
                .thenReturn(List.of(member(1L, "npc:1", "沈守拙", DialogueGroupService.SOURCE_PRESENT),
                        member(3L, "npc:5", "赵铁柱", DialogueGroupService.SOURCE_MANUAL)));

        List<DialogueGroupMemberVO> after = service.invite(1L, 7L, "npc:5");

        // The invited row carries the manual source and the character name copied in.
        org.mockito.ArgumentCaptor<ActorTalkGroupMember> captor =
                org.mockito.ArgumentCaptor.forClass(ActorTalkGroupMember.class);
        verify(memberRepository).save(captor.capture());
        ActorTalkGroupMember saved = captor.getValue();
        assertEquals("npc:5", saved.getCharacterRef());
        assertEquals("赵铁柱", saved.getCharacterName());
        assertEquals(DialogueGroupService.SOURCE_MANUAL, saved.getSource());
        assertEquals(2, after.size());
        assertEquals("npc:1", after.get(0).characterRef());
        assertEquals("npc:5", after.get(1).characterRef());
    }

    @Test
    void inviteDuplicateThrows400() {
        when(sessionService.require(1L, 7L)).thenReturn(groupSession());
        when(characterQueryPort.profileInProject(1L, 1L)).thenReturn(ch(1L, "沈守拙", 10L, "村口"));
        when(memberRepository.findBySessionIdAndCharacterRef(7L, "npc:1"))
                .thenReturn(Optional.of(member(1L, "npc:1", "沈守拙", DialogueGroupService.SOURCE_PRESENT)));

        BizException e = assertThrows(BizException.class, () -> service.invite(1L, 7L, "npc:1"));
        assertTrue(e.getMessage().contains("已在群聊中"));
        verify(memberRepository, never()).save(any());
    }

    @Test
    void inviteNonProjectCharacterThrows404() {
        when(sessionService.require(1L, 7L)).thenReturn(groupSession());
        when(characterQueryPort.profileInProject(99L, 1L)).thenReturn(null);

        BizException e = assertThrows(BizException.class, () -> service.invite(1L, 7L, "npc:99"));
        assertTrue(e.getMessage().contains("角色不存在"));
        verify(memberRepository, never()).save(any());
    }

    @Test
    void removeMemberDeletesRow() {
        when(sessionService.require(1L, 7L)).thenReturn(groupSession());
        ActorTalkGroupMember row = member(1L, "npc:2", "林听竹", DialogueGroupService.SOURCE_PRESENT);
        when(memberRepository.findBySessionIdAndCharacterRef(7L, "npc:2")).thenReturn(Optional.of(row));

        service.removeMember(1L, 7L, "npc:2");

        verify(memberRepository).delete(row);
    }

    @Test
    void removeMemberNotFoundThrows404() {
        when(sessionService.require(1L, 7L)).thenReturn(groupSession());
        when(memberRepository.findBySessionIdAndCharacterRef(7L, "npc:9")).thenReturn(Optional.empty());

        BizException e = assertThrows(BizException.class, () -> service.removeMember(1L, 7L, "npc:9"));
        assertTrue(e.getMessage().contains("不在群聊中"));
    }

    // ==================== roster and awake filter ====================

    @Test
    void membersOrderedPresentFirstThenManual() {
        when(sessionService.require(1L, 7L)).thenReturn(groupSession());
        // The repository returns invites first and present rows after, so the service must reorder them.
        when(memberRepository.findBySessionIdOrderByIdAsc(7L))
                .thenReturn(List.of(member(2L, "npc:3", "陈墨", DialogueGroupService.SOURCE_MANUAL),
                        member(1L, "npc:1", "沈守拙", DialogueGroupService.SOURCE_PRESENT)));

        List<DialogueGroupMemberVO> list = service.members(1L, 7L);

        assertEquals(2, list.size());
        assertEquals("npc:1", list.get(0).characterRef());
        assertEquals(DialogueGroupService.SOURCE_PRESENT, list.get(0).source());
        assertEquals("npc:3", list.get(1).characterRef());
        assertEquals(DialogueGroupService.SOURCE_MANUAL, list.get(1).source());
    }

    @Test
    void awakeMembersFiltersSleepingAndFailsOpen() {
        when(sessionService.require(1L, 7L)).thenReturn(groupSession());
        when(memberRepository.findBySessionIdOrderByIdAsc(7L))
                .thenReturn(List.of(member(1L, "npc:1", "沈守拙", DialogueGroupService.SOURCE_PRESENT),
                        member(2L, "npc:2", "林听竹", DialogueGroupService.SOURCE_PRESENT)));
        when(npcStatePort.innerStateOf(1L, "npc:1")).thenReturn(innerState(null));
        when(npcStatePort.innerStateOf(1L, "npc:2")).thenReturn(innerState("sleep"));

        List<DialogueGroupMemberVO> awake = service.awakeMembers(1L, 7L);

        assertEquals(1, awake.size());
        assertEquals("npc:1", awake.get(0).characterRef());

        // Without a state service every member counts as awake.
        ReflectionTestUtils.setField(service, "npcStatePort", null);
        List<DialogueGroupMemberVO> all = service.awakeMembers(1L, 7L);
        assertEquals(2, all.size());
    }

    @Test
    void awakeMembersTreatsNullStateAsAwake() {
        when(sessionService.require(1L, 7L)).thenReturn(groupSession());
        when(memberRepository.findBySessionIdOrderByIdAsc(7L))
                .thenReturn(List.of(member(1L, "npc:1", "沈守拙", DialogueGroupService.SOURCE_PRESENT)));
        when(npcStatePort.innerStateOf(1L, "npc:1")).thenReturn(null);

        List<DialogueGroupMemberVO> awake = service.awakeMembers(1L, 7L);
        assertEquals(1, awake.size());
    }

    @Test
    void membersOnSingleSessionRejected() {
        ActorDialogueSession single = new ActorDialogueSession();
        single.setId(7L);
        single.setProjectId(1L);
        single.setType("single");
        when(sessionService.require(1L, 7L)).thenReturn(single);

        BizException e = assertThrows(BizException.class, () -> service.members(1L, 7L));
        assertTrue(e.getMessage().contains("仅群聊会话"));
    }
}
