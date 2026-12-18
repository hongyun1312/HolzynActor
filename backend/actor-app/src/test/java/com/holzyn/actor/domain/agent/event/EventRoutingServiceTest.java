package com.holzyn.actor.domain.agent.event;

import com.holzyn.actor.domain.npc.profile.entity.ActorCharacter;
import com.holzyn.actor.domain.npc.profile.repository.ActorCharacterRepository;
import com.holzyn.actor.shared.dto.dialogue.ConversationMemberView;
import com.holzyn.actor.shared.dto.dialogue.ConversationView;
import com.holzyn.actor.shared.port.dialogue.ConversationPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.when;

/**
 * Unit tests for EventRoutingService, which routes events by location and character (D3 F10).
 *
 * It verifies the routing rules: character routing (character_ids to the conversations containing that character),
 * location routing (the conversation location_id or the location_id of any member equals the event location), the
 * location name fallback, and null when nothing matches, meaning broadcast only and no injection, which fixes C-8.
 *
 * On the one hundred and forty-ninth migration, the class under test no longer holds conversation and member
 * entities or their repositories and instead reads and writes through the P125 ConversationPort. The fixtures changed
 * from entities to contract views, and the assertion target shrank from the conversation entity to the conversation ID,
 * which is the only value the caller ever uses.
 */
class EventRoutingServiceTest {

    private ConversationPort conversationPort;
    private ActorCharacterRepository characterRepository;
    private EventRoutingService service;

    @BeforeEach
    void setUp() {
        conversationPort = Mockito.mock(ConversationPort.class);
        characterRepository = Mockito.mock(ActorCharacterRepository.class);
        // characters are read only through CharacterQueryPort, with the real adapter wrapping a mock repository.
        service = new EventRoutingService(conversationPort,
                com.holzyn.actor.testsupport.ViewFixtures.queryPort(characterRepository, null));
    }

    private ConversationView conv(Long id, Long locationId, String location, LocalDateTime updatedAt) {
        return new ConversationView(id, 1L, 1L, "group", null, location, locationId, null, 0, null,
                "active", null, null, null, updatedAt);
    }

    private ConversationMemberView member(Long convId, String type, Long characterId) {
        return new ConversationMemberView(characterId, convId, characterId, type, null, null);
    }

    /** Location routing: the conversation location_id equals the event location, so it matches. */
    @Test
    void routeByConversationLocationId() {
        ConversationView chengXi = conv(10L, 2L, "城西酒馆", LocalDateTime.now());
        ConversationView chengDong = conv(11L, 3L, "城东市场", LocalDateTime.now().plusMinutes(1));
        when(conversationPort.conversationsOfProjectAndUser(1L, 1L))
                .thenReturn(List.of(chengDong, chengXi));

        Long target = service.findTarget(1L, 1L, 2L, "城西酒馆", null);
        assertNotNull(target);
        assertEquals(10L, target, "事件地点=城西（2），应路由到城西会话而非更新的城东会话");
    }

    /** Location routing: the current location_id of a conversation member equals the event location, so the character is present and it matches. */
    @Test
    void routeByMemberLocation() {
        ConversationView convA = conv(10L, 1L, "妖灵会馆", LocalDateTime.now());
        ConversationView convB = conv(11L, null, "远程通讯", LocalDateTime.now().plusMinutes(1));
        when(conversationPort.conversationsOfProjectAndUser(1L, 1L)).thenReturn(List.of(convB, convA));
        when(conversationPort.activeMembersOf(10L)).thenReturn(List.of(member(10L, "special", 5L)));
        when(conversationPort.activeMembersOf(11L)).thenReturn(List.of(member(11L, "special", 6L)));
        ActorCharacter ch = new ActorCharacter();
        ch.setId(5L);
        ch.setLocationId(2L); // Member 5 is currently in the west of the town, location 2.
        when(characterRepository.findById(5L)).thenReturn(Optional.of(ch));
        when(characterRepository.findById(6L)).thenReturn(Optional.of(new ActorCharacter()));

        Long target = service.findTarget(1L, 1L, 2L, "城西酒馆", null);
        assertNotNull(target);
        assertEquals(10L, target, "事件地点=城西（2），会话 A 成员在场 → 路由到 A");
    }

    /** Character routing: the event carries character_ids, so the conversations containing that character match, ahead of location. */
    @Test
    void routeByCharacterIds() {
        ConversationView convA = conv(10L, null, null, LocalDateTime.now());
        when(conversationPort.conversationsOfProjectAndUser(1L, 1L)).thenReturn(List.of(convA));
        when(conversationPort.activeMembersOf(10L)).thenReturn(List.of(member(10L, "special", 5L)));

        Long target = service.findTarget(1L, 1L, null, null, List.of("npc:5"));
        assertNotNull(target);
        assertEquals(10L, target);
    }

    /** Ordinary members take part in location routing through their current position in actor_profile; since the G1a single table no row is looked up per member_type. */
    @Test
    void routeByCrowdMemberLocation() {
        ConversationView convA = conv(10L, null, null, LocalDateTime.now());
        when(conversationPort.conversationsOfProjectAndUser(1L, 1L)).thenReturn(List.of(convA));
        when(conversationPort.activeMembersOf(10L)).thenReturn(List.of(member(10L, "crowd", 30L)));
        ActorCharacter npc = new ActorCharacter();
        npc.setId(30L);
        npc.setLocationId(2L);
        npc.setType("common");
        when(characterRepository.findById(30L)).thenReturn(Optional.of(npc));

        Long target = service.findTarget(1L, 1L, 2L, "城西酒馆", null);
        assertNotNull(target);
        assertEquals(10L, target);
    }

    /** Location name fallback: there is no location_id, but the location name matches the name of the conversation location. */
    @Test
    void routeByNameFallback() {
        ConversationView convA = conv(10L, null, "城西酒馆", LocalDateTime.now());
        when(conversationPort.conversationsOfProjectAndUser(1L, 1L)).thenReturn(List.of(convA));

        Long target = service.findTarget(1L, 1L, null, "城西酒馆", null);
        assertNotNull(target);
        assertEquals(10L, target);
    }

    /** No match, because the location belongs to no conversation or member, so the result is null: broadcast only, no injection. */
    @Test
    void routeNoneReturnsNull() {
        ConversationView convA = conv(10L, 1L, "妖灵会馆", LocalDateTime.now());
        when(conversationPort.conversationsOfProjectAndUser(1L, 1L)).thenReturn(List.of(convA));
        when(conversationPort.activeMembersOf(10L)).thenReturn(List.of(member(10L, "special", 5L)));
        when(characterRepository.findById(5L)).thenReturn(Optional.of(new ActorCharacter()));

        assertNull(service.findTarget(1L, 1L, 99L, "未知地点", null));
        assertNull(service.findTarget(1L, 1L, null, "未知地点", null));
        assertNull(service.findTarget(1L, 1L, null, null, null));
        assertNull(service.findTarget(null, 1L, 1L, "城西酒馆", null));
        assertNull(service.findTarget(1L, null, 1L, "城西酒馆", null));
    }

    /** An empty conversation list yields null. */
    @Test
    void routeNoConversationsReturnsNull() {
        when(conversationPort.conversationsOfProjectAndUser(1L, 1L)).thenReturn(List.of());
        assertNull(service.findTarget(1L, 1L, 2L, "城西酒馆", null));
    }

    /** Source conversation exclusion: the source conversation just refreshed lastMessageAt and sorts first, so routing must skip it and match the next conversation at the same location, a fix from the D3 F10 smoke run. */
    @Test
    void routeSkipsExcludedSourceConversation() {
        ConversationView source = conv(10L, 2L, "城西酒馆", LocalDateTime.now().plusMinutes(5));
        ConversationView other = conv(11L, 2L, "城西酒馆", LocalDateTime.now());
        when(conversationPort.conversationsOfProjectAndUser(1L, 1L)).thenReturn(List.of(source, other));

        Long target = service.findTarget(1L, 1L, 2L, "城西酒馆", null, 10L);
        assertNotNull(target);
        assertEquals(11L, target, "应排除源会话（10）命中同地点的其他在场会话（11）");

        // Without exclusion the source conversation still matches; the cross-day path of the engine has no notion of a
        // source conversation, so that behaviour is kept.
        Long noExclude = service.findTarget(1L, 1L, 2L, "城西酒馆", null);
        assertNotNull(noExclude);
        assertEquals(10L, noExclude);
    }
}
