package com.holzyn.actor.domain.agent.roleplay;

import com.holzyn.actor.shared.dto.ai.AiChatRequest;
import com.holzyn.actor.shared.dto.ai.AiChatResult;
import com.holzyn.actor.ai.spring.AiSpringChatGateway;
import com.holzyn.actor.domain.agent.event.EventSpec;
import com.holzyn.actor.domain.agent.event.WorldEventBus;
import com.holzyn.actor.domain.agent.runtime.BudgetGuard;
import com.holzyn.actor.domain.agent.runtime.RealtimeDecisionActivationService;
import com.holzyn.actor.domain.npc.profile.entity.ActorCharacter;
import com.holzyn.actor.domain.npc.profile.repository.ActorCharacterRepository;
import com.holzyn.actor.domain.npc.profile.service.NpcTypeResolver;
import com.holzyn.actor.domain.dialogue.entity.ActorConversation;
import com.holzyn.actor.domain.dialogue.entity.ActorConversationMember;
import com.holzyn.actor.domain.dialogue.repository.ActorConversationMemberRepository;
import com.holzyn.actor.domain.dialogue.repository.ActorConversationRepository;
import com.holzyn.actor.domain.dialogue.repository.ActorMessageRepository;
import com.holzyn.actor.domain.project.entity.ActorProject;
import com.holzyn.actor.shared.port.PromptCatalog;
import com.holzyn.actor.shared.port.UsageMeter;
import com.holzyn.actor.domain.world.entity.ActorWorldLocation;
import com.holzyn.actor.domain.world.repository.WorldLocationRepository;
import com.holzyn.actor.domain.world.service.WorldClockService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import com.holzyn.actor.domain.agent.roleplay.service.RoleplayService;

/**
 * Unit tests for AutonomousChatService, the D4 F12 autonomous dialogue between NPCs, in the same package as the
 * implementation, domain/agent/roleplay.
 *
 * It verifies the core orchestration of a group chat round without a player: the lazy creation or reuse of an internal
 * NPC group, the refresh and merging of members at the same location, the skip when fewer than two people are present,
 * the daily per-location cap on probabilistic small talk, configurable since layer A of and defaulting to 3,
 * the multi-beat advancement with its budget gate and its AI exit orchestration or rule-based departure, and the closing
 * archive with status=archived and a summary event.
 */
class AutonomousChatServiceTest {

    private ActorConversationRepository conversationRepository;
    private ActorConversationMemberRepository memberRepository;
    private ActorMessageRepository messageRepository;
    private com.holzyn.actor.shared.port.dialogue.ConversationPort conversationPort;
    /** The conversation table; since the adapter reads back by ID, so a created conversation must be findable as a view. */
    private final java.util.Map<Long, ActorConversation> conversationStore = new java.util.LinkedHashMap<>();
    /** The message table; since the placeholder and the wrap-up are two steps, and finishTurn and failTurn read back by ID. */
    private final java.util.Map<Long, com.holzyn.actor.domain.dialogue.entity.ActorMessage> messageStore =
            new java.util.LinkedHashMap<>();
    private ActorCharacterRepository characterRepository;
    private ActorCharacterRepository npcRepository;
    private com.holzyn.actor.shared.port.world.LocationQueryPort locationRepository;
    private WorldEventBus worldEventBus;
    private BudgetGuard budgetGuard;
    private AiSpringChatGateway aiChatGateway;
    private PromptCatalog promptTemplateService;
    private UsageMeter usageLogService;
    private WorldClockService worldClockService;
    private RoleplayService roleplayService;
    private AutonomousChatService service;

    @BeforeEach
    void setUp() {
        conversationRepository = Mockito.mock(ActorConversationRepository.class);
        memberRepository = Mockito.mock(ActorConversationMemberRepository.class);
        messageRepository = Mockito.mock(ActorMessageRepository.class);
        characterRepository = Mockito.mock(ActorCharacterRepository.class);
        npcRepository = Mockito.mock(ActorCharacterRepository.class);
        locationRepository = Mockito.mock(com.holzyn.actor.shared.port.world.LocationQueryPort.class);
        worldEventBus = Mockito.mock(WorldEventBus.class);
        budgetGuard = new BudgetGuard();
        aiChatGateway = Mockito.mock(AiSpringChatGateway.class);
        promptTemplateService = Mockito.mock(PromptCatalog.class);
        usageLogService = Mockito.mock(UsageMeter.class);
        worldClockService = Mockito.mock(WorldClockService.class);
        roleplayService = Mockito.mock(RoleplayService.class);
        // the service now goes through the P125 contract, with the real adapter wrapping the same repository mocks.
        // The existing repository stubs therefore keep working one by one, generating keys on save and answering
        // findActiveByConversationId, without restating the port behaviour in the test, which would stop testing
        // production semantics.
        conversationPort = new com.holzyn.actor.domain.dialogue.plugin.ConversationPortAdapter(
                provider(conversationRepository), provider(messageRepository), provider(memberRepository),
                provider(Mockito.mock(com.holzyn.actor.domain.conversation.service.GroupChatConfigService.class)));
        service = new AutonomousChatService(conversationPort,
                new com.holzyn.actor.domain.agent.roleplay.ConversationCleanup(conversationPort),
                com.holzyn.actor.testsupport.ViewFixtures.queryPort(characterRepository, null),
                locationRepository, worldEventBus, budgetGuard,
                aiChatGateway, promptTemplateService, usageLogService, worldClockService,
                roleplayService, new ObjectMapper());
        // The conversation and message tables behave like real ones; since the port adapter reads back through
        // findById and deletes by conversation.
        when(conversationRepository.save(any(ActorConversation.class))).thenAnswer(inv -> {
            ActorConversation c = inv.getArgument(0);
            if (c.getId() == null) {
                c.setId(99L);
            }
            conversationStore.put(c.getId(), c);
            return c;
        });
        when(conversationRepository.findById(anyLong()))
                .thenAnswer(inv -> Optional.ofNullable(conversationStore.get((Long) inv.getArgument(0))));
        when(messageRepository.save(any(com.holzyn.actor.domain.dialogue.entity.ActorMessage.class)))
                .thenAnswer(inv -> {
                    com.holzyn.actor.domain.dialogue.entity.ActorMessage m = inv.getArgument(0);
                    if (m.getId() == null) {
                        m.setId(90L);
                    }
                    messageStore.put(m.getId(), m);
                    return m;
                });
        when(messageRepository.findById(anyLong()))
                .thenAnswer(inv -> Optional.ofNullable(messageStore.get((Long) inv.getArgument(0))));
        // @Value fields are not injected in unit tests, so the production defaults are filled in explicitly.
        ReflectionTestUtils.setField(service, "enabled", true);
        ReflectionTestUtils.setField(service, "probability", 1.0);
        ReflectionTestUtils.setField(service, "dailyCapPerLocation", 3);
        ReflectionTestUtils.setField(service, "maxBeats", 12);
        ReflectionTestUtils.setField(service, "orchestrateInterval", 3);
        ReflectionTestUtils.setField(service, "eventResponseEnabled", true);
        // Adapting to the fixes from of the long run: the awake pre-check before creating a
        // conversation passes by default, because RoleplayService is a mock and a boolean default of false would make
        // every episode case be skipped at the pre-check; individual tests override it to false when needed.
        lenient().when(roleplayService.isAwakeCharacter(any(com.holzyn.actor.shared.dto.character.CharacterProfileView.class),
                        any()))
                .thenReturn(true);
        // The new "reads like a group of people talking" defaults, which keep the thread, tolerate empty beats, require
        // at least four beats and fill the crowd up to four people, change how many times a scene saves its conversation
        // and in which state it ends. This class locks the old behaviour baseline of the daily cap and of skipping
        // without spending quota, so those defaults are switched off here. The new defaults are covered separately by
        // chatEpisodeKeepsThreadInsteadOfArchiving.
        ReflectionTestUtils.setField(service, "keepEpisodeThread", false);
        ReflectionTestUtils.setField(service, "emptyBeatTolerance", 1);
        ReflectionTestUtils.setField(service, "minBeats", 1);
        ReflectionTestUtils.setField(service, "targetParticipants", 0);
        ReflectionTestUtils.setField(service, "summonMaxPerEpisode", 0);
        ReflectionTestUtils.setField(service, "summonCooldownHours", 0);
        com.holzyn.actor.testsupport.PortStubs.fill(service);
    }

    /** Builds a project view with id=1 and owner=1; since probabilistic small talk needs only the id and the owner. */
    private com.holzyn.actor.shared.dto.project.ProjectView project() {
        return new com.holzyn.actor.shared.dto.project.ProjectView(1L, 1L, null, null);
    }

    /** Builds a location with id=1. */
    private com.holzyn.actor.shared.dto.world.WorldLocationView location() {
        return location(1L, "城东市场");
    }

    private com.holzyn.actor.shared.dto.world.WorldLocationView location(long id, String name) {
        return new com.holzyn.actor.shared.dto.world.WorldLocationView(id, name, null, null, null, null,
                null, null, null, null);
    }

    /** Builds a special character at the same location, locationId=1. */
    private ActorCharacter character(long id, String name, int importance) {
        ActorCharacter ch = new ActorCharacter();
        ch.setId(id);
        ch.setProjectId(1L);
        ch.setName(name);
        ch.setImportance(importance);
        ch.setLocationId(1L);
        ch.setLocation("城东市场");
        ch.setDeleted(0);
        return ch;
    }

    /** Builds an ordinary NPC at the same location, locationId=1. */
    private ActorCharacter npc(long id, String name) {
        ActorCharacter n = new ActorCharacter();
        n.setId(id);
        n.setProjectId(1L);
        n.setName(name);
        n.setLocationId(1L);
        n.setLocation("城东市场");
        // G1a: under the single main table an ordinary character must set type=common explicitly, because the entity
        // default is special.
        n.setType("common");
        return n;
    }

    /** Builds a member of type special or common; the historical crowd value is handled by NpcRefs.normalizeType. */
    private ActorConversationMember member(long id, String type, long characterId) {
        ActorConversationMember m = new ActorConversationMember();
        m.setId(id);
        m.setConversationId(9L);
        m.setMemberType(type);
        m.setCharacterId(characterId);
        m.setMemberName(com.holzyn.actor.shared.util.NpcRefs.isCommonType(type) ? "居民" + characterId : null);
        return m;
    }

    /** The member view; since it is the member view of the P125 contract and carries the same fields as member. */
    private com.holzyn.actor.shared.dto.dialogue.ConversationMemberView memberView(long id, String type, long characterId) {
        return new com.holzyn.actor.shared.dto.dialogue.ConversationMemberView(id, 9L, characterId, type,
                com.holzyn.actor.shared.util.NpcRefs.isCommonType(type) ? "居民" + characterId : null, null);
    }

    /** The conversation view; since it is the conversation view of the P125 contract and fills only the fields the service really reads. */
    private com.holzyn.actor.shared.dto.dialogue.ConversationView convView(long id, long projectId) {
        return new com.holzyn.actor.shared.dto.dialogue.ConversationView(id, projectId, 1L, "group",
                "城东市场 · NPC 内群", "城东市场", 1L, null, 0, "npc_group", "active",
                null, null, null, null);
    }

    /** The minimal ObjectProvider, which is a constructor argument of the real adapter. */
    @SuppressWarnings("unchecked")
    private static <T> org.springframework.beans.factory.ObjectProvider<T> provider(T bean) {
        org.springframework.beans.factory.ObjectProvider<T> p =
                Mockito.mock(org.springframework.beans.factory.ObjectProvider.class);
        when(p.getIfAvailable()).thenReturn(bean);
        return p;
    }

    /**
     * The general pre-stub: two special characters and one ordinary NPC at the same location, and, after the member
     * refresh, two members, both special.
     */
    private void stubTwoMembers() {
        when(characterRepository.findByProjectIdAndTypeAndDeletedOrderByIdAsc(1L, "special", 0))
                .thenReturn(List.of(character(1, "罗小黑", 4), character(2, "鹿野", 3)));
        when(npcRepository.findByProjectIdAndTypeOrderByIdAsc(1L, "common"))
                .thenReturn(List.of(npc(10, "摊贩甲")));
        // The initial conversation has no members, so the refresh adds two special and one ordinary, all at the same
        // location, and findByConversationId then returns three members consistently.
        when(memberRepository.findActiveByConversationId(anyLong())).thenReturn(List.of(
                member(1L, "special", 1L), member(2L, "special", 2L), member(3L, "common", 10L)));
        when(memberRepository.save(any(ActorConversationMember.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        when(messageRepository.findByConversationIdOrderByIdAsc(anyLong())).thenReturn(List.of());
        when(conversationRepository.findByProjectIdAndConversationTypeAndStatus(eq(1L), anyString(), anyString()))
                .thenReturn(List.of());
        when(roleplayService.runAutonomousGroupRound(any(), any(), any(), any())).thenReturn(2);
        // Adapting to the P0 fix: the awake-member filter passes everyone by default, since all three at the
        // location are awake.
        when(roleplayService.filterAwakeMembers(anyLong(), any(), any()))
                .thenReturn(List.of(memberView(1L, "special", 1L), memberView(2L, "special", 2L), memberView(3L, "common", 10L)));
        // Adapting to the P0 fix: the late-night check is false by default, and individual tests override it
        // to true when needed.
        when(roleplayService.isDeepNightHour(anyLong())).thenReturn(false);
    }

    /**
     * Fewer than two NPCs at the same location means the round is skipped with status=skipped and reason
     * insufficient-members, and no group chat round is advanced.
     */
    @Test
    void runEpisodeSkipsWhenInsufficientMembers() {
        when(characterRepository.findByProjectIdAndTypeAndDeletedOrderByIdAsc(1L, "special", 0))
                .thenReturn(List.of(character(1, "罗小黑", 4)));
        when(npcRepository.findByProjectIdAndTypeOrderByIdAsc(1L, "common")).thenReturn(List.of());
        when(memberRepository.findActiveByConversationId(anyLong())).thenReturn(List.of(
                member(1L, "special", 1L)));
        when(conversationRepository.findByProjectIdAndConversationTypeAndStatus(eq(1L), anyString(), anyString()))
                .thenReturn(List.of());

        Map<String, Object> r = service.runEpisode(1L, 1L, 1L, "城东市场", 100L, "event", "事件");

        assertEquals("skipped", r.get("status"));
        assertEquals("insufficient-members", r.get("skipReason"));
        verify(roleplayService, never()).runAutonomousGroupRound(any(), any(), any(), any());
        // A smoke run fix: fewer than two NPCs must not create an empty internal NPC conversation, so the pre-check
        // runs before the lazy creation.
        verify(conversationRepository, never()).save(any(ActorConversation.class));
    }

    /**
     * Multi-beat advancement without any AI orchestration dependency, closing naturally once the budget runs out: every
     * beat runs a group chat round and publishes a roleplay event per round, and the wrap-up archives the conversation
     * with status=archived and publishes a summary event.
     */
    @Test
    void runEpisodeRoundsThenArchives() {
        stubTwoMembers();

        Map<String, Object> r = service.runEpisode(1L, 1L, 1L, "城东市场", 100L, "probability", null);

        assertEquals("finished", r.get("status"));
        assertTrue((Integer) r.get("beats") >= 1, "至少推进 1 个节拍");
        // One event per round, at least one per beat, plus the summary event of the wrap-up.
        verify(worldEventBus, atLeastOnce()).publish(anyLong(), eq(1L), any(EventSpec.class));
        ArgumentCaptor<EventSpec> specCap = ArgumentCaptor.forClass(EventSpec.class);
        verify(worldEventBus, atLeastOnce()).publish(anyLong(), eq(1L), specCap.capture());
        assertTrue(specCap.getAllValues().stream().anyMatch(s -> "roleplay".equals(s.getKind())),
                "逐轮/收尾事件均为 kind=roleplay");
        // The group chat round is advanced at least once.
        verify(roleplayService, atLeastOnce()).runAutonomousGroupRound(any(), any(), any(), any());
        // Archiving: the last saved conversation carries status=archived.
        ArgumentCaptor<ActorConversation> cap = ArgumentCaptor.forClass(ActorConversation.class);
        verify(conversationRepository, atLeastOnce()).save(cap.capture());
        List<ActorConversation> saved = cap.getAllValues();
        assertEquals("archived", saved.get(saved.size() - 1).getStatus(), "收尾归档关闭");
        assertEquals("npc_group", saved.get(0).getConversationType(), "NPC 内群类型标记");
    }

    /**
     * The default rule, which keeps the thread: once an episode ends the conversation stays active instead of following
     * the old one conversation per scene rule, so the next gathering at the same location continues where the last one
     * stopped and the history carries its own context. Compare the old rule, archived, in runEpisodeRoundsThenArchives.
     */
    @Test
    void chatEpisodeKeepsThreadInsteadOfArchiving() {
        ReflectionTestUtils.setField(service, "keepEpisodeThread", true);
        stubTwoMembers();

        Map<String, Object> r = service.runEpisode(1L, 1L, 1L, "城东市场", 100L, "probability", null);

        assertEquals("finished", r.get("status"));
        ArgumentCaptor<ActorConversation> cap = ArgumentCaptor.forClass(ActorConversation.class);
        verify(conversationRepository, atLeastOnce()).save(cap.capture());
        List<ActorConversation> saved = cap.getAllValues();
        assertEquals("active", saved.get(saved.size() - 1).getStatus(), "收尾保留线程（不归档）");
    }

    /**
     * The AI exit and wrap-up orchestration with a sufficient budget, orchestrated once every orchestrate-interval
     * beats: the AI returns shouldFinish=true, so the scene wraps up, and the departing member is removed and a system
     * message is written.
     */
    @Test
    void runEpisodeAiOrchestrationFinishes() {
        ReflectionTestUtils.setField(service, "orchestrateInterval", 1);
        stubTwoMembers();
        when(promptTemplateService.render(anyLong(), anyLong(), anyString(), any()))
                .thenReturn("编排 prompt");
        when(promptTemplateService.systemMessage(anyLong(), anyLong(), anyString(), any()))
                .thenReturn("你只输出严格的 JSON，不输出任何其他文字。");
        when(aiChatGateway.chatCompletion(anyLong(), anyLong(), any(), any(AiChatRequest.class)))
                .thenReturn(new AiChatResult(
                        "{\"leaves\":[{\"memberIndex\":2,\"reason\":\"有事离开\"}],\"shouldFinish\":true,\"finishReason\":\"天色已晚\"}",
                        "test-model", 10, 20, 30, 1L));

        Map<String, Object> r = service.runEpisode(1L, 1L, 1L, "城东市场", 100L, "event", "异动");

        assertEquals("finished", r.get("status"));
        assertEquals("天色已晚", r.get("finishReason"));
        // The AI exit removes member 2, Luye, with at least one call to memberRepository.delete.
        verify(memberRepository, atLeastOnce()).deleteById(anyLong());
        // The wrap-up archives the conversation.
        ArgumentCaptor<ActorConversation> cap = ArgumentCaptor.forClass(ActorConversation.class);
        verify(conversationRepository, atLeastOnce()).save(cap.capture());
        List<ActorConversation> saved = cap.getAllValues();
        assertEquals("archived", saved.get(saved.size() - 1).getStatus());
    }

    /**
     * A fixed dice result, so the roll always hits.
     *
     * The probability of the service is clamped to 0.95 inside rollByCrowd, so even when a test fills probability with
     * 1.0 there is still about a five percent chance that the dice miss. Every case that asserts the number of opened
     * rounds, or the advancement after opening one, is independent of the dice, so the random source is pinned to avoid
     * occasional false failures in the full regression, which happened once in a real full run.
     */
    private void alwaysRollHit() {
        ReflectionTestUtils.setField(service, "random", ThreadLocal.withInitial(() -> new java.util.Random() {
            @Override
            public double nextDouble() {
                return 0.0;
            }
        }));
    }

    /**
     * A member who already left must not be pulled back by the same-location refill: leaving deletes only the member row,
     * while actor_profile.location still names that place, so a refill that ignores the per-episode departure set
     * produces "said goodbye, spoke again" - 39 such cases across five live sessions.
     */
    @Test
    void departedMemberIsNotPulledBackInSameEpisode() {
        ReflectionTestUtils.setField(service, "orchestrateInterval", 1);
        ReflectionTestUtils.setField(service, "maxBeats", 2);
        ReflectionTestUtils.setField(service, "minBeats", 1);
        when(characterRepository.findByProjectIdAndTypeAndDeletedOrderByIdAsc(1L, "special", 0))
                .thenReturn(List.of(character(1, "罗小黑", 4), character(2, "鹿野", 3)));
        when(npcRepository.findByProjectIdAndTypeOrderByIdAsc(1L, "common"))
                .thenReturn(List.of(npc(10, "摊贩甲")));
        // In-memory member table: a deleted row stops coming back from findActive, which matches the real "leaving deletes
        // the row" semantics; otherwise the refill cannot see that the member is gone.
        List<ActorConversationMember> rows = new java.util.ArrayList<>(List.of(
                member(1L, "special", 1L), member(2L, "special", 2L), member(3L, "common", 10L)));
        when(memberRepository.findActiveByConversationId(anyLong()))
                .thenAnswer(inv -> new java.util.ArrayList<>(rows));
        when(memberRepository.save(any(ActorConversationMember.class))).thenAnswer(inv -> {
            ActorConversationMember m = inv.getArgument(0);
            if (m.getId() == null) {
                m.setId(100L + rows.size());
            }
            rows.add(m);
            return m;
        });
        org.mockito.Mockito.doAnswer(inv -> {
            Long id = inv.getArgument(0);
            rows.removeIf(r -> id.equals(r.getId()));
            return null;
        }).when(memberRepository).deleteById(anyLong());
        // Awake filtering projects the live member table, so a departed member drops out of the awake list.
        when(roleplayService.filterAwakeMembers(anyLong(), any(), any())).thenAnswer(inv -> {
            List<com.holzyn.actor.shared.dto.dialogue.ConversationMemberView> views = new java.util.ArrayList<>();
            for (ActorConversationMember r : rows) {
                views.add(memberView(r.getId(), r.getMemberType(), r.getCharacterId()));
            }
            return views;
        });
        when(roleplayService.runAutonomousGroupRound(any(), any(), any(), any())).thenReturn(2);
        when(messageRepository.findByConversationIdOrderByIdAsc(anyLong())).thenReturn(List.of());
        when(conversationRepository.findByProjectIdAndConversationTypeAndStatus(eq(1L), anyString(), anyString()))
                .thenReturn(List.of());
        when(promptTemplateService.render(anyLong(), anyLong(), anyString(), any())).thenReturn("编排 prompt");
        when(promptTemplateService.systemMessage(anyLong(), anyLong(), anyString(), any())).thenReturn("system");
        // Beat 1: member 1 says goodbye without finishing the episode, so beat 2 refreshes members once more; nobody leaves
        // afterwards, which keeps a later departure from masking the "not pulled back" assertion.
        java.util.concurrent.atomic.AtomicInteger orchestrateCalls =
                new java.util.concurrent.atomic.AtomicInteger();
        when(aiChatGateway.chatCompletion(anyLong(), anyLong(), any(), any(AiChatRequest.class)))
                .thenAnswer(inv -> {
                    String json = orchestrateCalls.incrementAndGet() == 1
                            ? "{\"leaves\":[{\"memberIndex\":1,\"reason\":\"家里还有活\"}],"
                            + "\"shouldFinish\":false,\"finishReason\":\"\"}"
                            : "{\"leaves\":[],\"shouldFinish\":false,\"finishReason\":\"\"}";
                    return new AiChatResult(json, "test-model", 10, 20, 30, 1L);
                });

        Map<String, Object> r = service.runEpisode(1L, 1L, 1L, "城东市场", 100L, "probability", null);

        assertEquals("finished", r.get("status"));
        assertTrue((Integer) r.get("beats") >= 2, "第 1 拍告辞后仍应推进到第 2 拍");
        assertTrue(rows.stream().noneMatch(m -> Long.valueOf(1L).equals(m.getCharacterId())),
                "已告辞的成员不得在同一场闲聊里被重新加回成员表");
        assertTrue(rows.stream().anyMatch(m -> Long.valueOf(2L).equals(m.getCharacterId())),
                "其他在场成员不受影响");
    }

    /**
     * The daily per-location cap on probabilistic small talk, configurable since layer A of the social dialogue fix on
 * with a cap of 3, the first, second and third triggers of the day each advance one round, with two saves
     * per trigger for creating and archiving the conversation, and the fourth is skipped by the cap. The trigger hours are
     * 130, 131, 132 and 133, which fall in the daytime of game day 5, since probabilistic small talk is skipped entirely
     * during the late-night window.
     */
    @Test
    void probabilityCappedPerGameDayPerLocation() {
        ReflectionTestUtils.setField(service, "dailyCapPerLocation", 3);
        stubTwoMembers();
        when(locationRepository.locationsOf(1L)).thenReturn(List.of(location()));
        alwaysRollHit();

        service.maybeTriggerProbability(project(), 130L);
        service.maybeTriggerProbability(project(), 131L);
        service.maybeTriggerProbability(project(), 132L);
        service.maybeTriggerProbability(project(), 133L); // The fourth call is skipped by the daily cap of 3.

        // Three rounds with three saves each, one for creating the conversation, one for refreshing the closing narrative
        // and one for archiving, give nine, and the fourth call creates no conversation because the daily cap of 3 is
        // reached.
        verify(conversationRepository, times(9)).save(any(ActorConversation.class));
    }

    /**
     * A cap of 1 keeps the pre-fix semantics of one round per location per day, locking the regression that making the
     * cap configurable does not change the behaviour of a small cap.
     */
    @Test
    void probabilityCapOneKeepsSingleRoundPerDay() {
        ReflectionTestUtils.setField(service, "dailyCapPerLocation", 1);
        stubTwoMembers();
        when(locationRepository.locationsOf(1L)).thenReturn(List.of(location()));
        alwaysRollHit();

        service.maybeTriggerProbability(project(), 130L); // The first round succeeds.
        service.maybeTriggerProbability(project(), 131L); // The second call of the day is skipped by the cap of 1.

        // Only one round opens, with three saves, and the second call creates no conversation.
        verify(conversationRepository, times(3)).save(any(ActorConversation.class));
    }

    /**
     * An episode skipped for having fewer than two NPCs at the same location does not consume the daily cap: a morning
     * skip at an empty location still allows a normal round in the afternoon once two people are present, which locks the
     * layer A design that only successful openings are counted.
     */
    @Test
    void skippedEpisodeDoesNotConsumeDailyCap() {
        ReflectionTestUtils.setField(service, "dailyCapPerLocation", 1);
        stubTwoMembers();
        when(locationRepository.locationsOf(1L)).thenReturn(List.of(location()));
        // The first call has only one special character at the location, so it is skipped with insufficient-members.
        when(characterRepository.findByProjectIdAndTypeAndDeletedOrderByIdAsc(1L, "special", 0))
                .thenReturn(List.of(character(1, "罗小黑", 4)));
        when(npcRepository.findByProjectIdAndTypeOrderByIdAsc(1L, "common")).thenReturn(List.of());
        when(memberRepository.findActiveByConversationId(anyLong())).thenReturn(List.of(
                member(1L, "special", 1L)));

        service.maybeTriggerProbability(project(), 130L);
        verify(conversationRepository, never()).save(any(ActorConversation.class));

        // The second call has a second person, and the cap was not wasted by the empty location, so a round can open.
        stubTwoMembers();
        alwaysRollHit();
        service.maybeTriggerProbability(project(), 131L);

        verify(conversationRepository, times(3)).save(any(ActorConversation.class));
    }

    /**
 * Adapting to the P0 fix: probabilistic small talk is no longer gated by the engine tick budget, so 
     * the engine budget exhausted and one unit left, probabilistic small talk still advances through its own episode
     * budget window and never starves the group chat.
     */
    @Test
    void probabilityProceedsWithIndependentBudgetWhenEngineBudgetLow() {
        stubTwoMembers();
        when(locationRepository.locationsOf(1L)).thenReturn(List.of(location()));
        // Only one unit is left in the engine tick budget window, already consumed by the engine decisions, and it must
        // not block probabilistic small talk.
        budgetGuard.beginTick(1L, 1);
        // This case verifies that exhausted budgets do not starve probabilistic small talk, not the dice result, so the
        // roll is pinned.
        alwaysRollHit();

        service.maybeTriggerProbability(project(), 130L);

        // Probabilistic small talk advances normally: one save to create, one to refresh the closing narrative and one to
        // archive, three in total.
        verify(conversationRepository, times(3)).save(any(ActorConversation.class));
    }

    // ==================== Added by the long-run P0 fix ====================

    /**
     * During the late-night window from 23 to 6 o'clock probabilistic small talk is skipped entirely because the
     * residents are asleep: no location is queried, no conversation is created and nothing advances.
     */
    @Test
    void probabilitySkippedInDeepNight() {
        stubTwoMembers();
        when(locationRepository.locationsOf(1L)).thenReturn(List.of(location()));
        budgetGuard.beginTick(1L, 5);
        when(roleplayService.isDeepNightHour(anyLong())).thenReturn(true); // The late-night window, since the later registration wins.

        service.maybeTriggerProbability(project(), 25L); // One o'clock on game day 1, which is late at night.

        verify(conversationRepository, never()).save(any(ActorConversation.class));
        verify(roleplayService, never()).runAutonomousGroupRound(any(), any(), any(), any());
        verify(locationRepository, never()).locationsOf(1L);
    }

    /**
     * With fewer than two awake members, whether because they are asleep or it is late at night, the episode skips the
     * opening, advances no group chat round and publishes no event.
     */
    @Test
    void runEpisodeSkipsWhenAwakeMembersInsufficient() {
        stubTwoMembers();
        // Only one member is awake, which simulates the others being asleep.
        when(roleplayService.filterAwakeMembers(anyLong(), any(), any()))
                .thenReturn(List.of(memberView(1L, "special", 1L)));

        Map<String, Object> r = service.runEpisode(1L, 1L, 1L, "城东市场", 130L, "event", "事件");

        assertEquals("skipped", r.get("status"));
        assertEquals("members-asleep", r.get("skipReason"));
        verify(roleplayService, never()).runAutonomousGroupRound(any(), any(), any(), any());
    }

    /**
 * The fix from of the long run, covering the leaked idle conversations of acceptance item 5: 
     * fewer than two awake NPCs at a location the round is skipped before the conversation is created, so a late-night
     * event response no longer leaves a conversation with zero messages. The long run proved this with three
     * conversations at Yunlai teahouse, the Qinghe market and the bamboo grove behind the hill, all with zero messages,
     * every one of them produced by the path that created the conversation first and judged the awake members afterwards.
     */
    @Test
    void awakePrecheckSkipsWithoutCreatingConversation() {
        stubTwoMembers();
        // All three NPCs at the location are asleep or it is late at night, so the awake pre-check does not pass.
        when(roleplayService.isAwakeCharacter(any(com.holzyn.actor.shared.dto.character.CharacterProfileView.class), any()))
                .thenReturn(false);

        Map<String, Object> r = service.runEpisode(1L, 1L, 1L, "城东市场", 130L, "event", "事件");

        assertEquals("skipped", r.get("status"));
        assertEquals("members-asleep", r.get("skipReason"));
        verify(conversationRepository, never()).save(any(ActorConversation.class));
        verify(roleplayService, never()).runAutonomousGroupRound(any(), any(), any(), any());
    }

    /**
 * The fallback rule of the same fix: when the pre-check passes and the conversation is already created but
     * too few members are awake, the round is skipped and the zero-message conversation is reclaimed, deleting both the
     * member relationships and the conversation row, which is the same rule as layer D.
     */
    @Test
    void asleepSkipAfterCreationRecyclesEmptyConversation() {
        stubTwoMembers();
        when(roleplayService.filterAwakeMembers(anyLong(), any(), any()))
                .thenReturn(List.of(memberView(1L, "special", 1L)));

        Map<String, Object> r = service.runEpisode(1L, 1L, 1L, "城东市场", 130L, "event", "事件");

        assertEquals("skipped", r.get("status"));
        assertEquals("members-asleep", r.get("skipReason"));
        verify(conversationRepository, atLeastOnce()).delete(any(ActorConversation.class));
        verify(memberRepository, atLeastOnce()).deleteByConversationId(anyLong());
        verify(roleplayService, never()).runAutonomousGroupRound(any(), any(), any(), any());
    }

    /**
 * The data-loss regression locked by the same fix: when the awake check skips the round but the conversation
     * already holds historical messages, because internal NPC groups are reused across episodes, the conversation must
     * never be deleted, and only an empty conversation with zero messages is reclaimed.
     */
    @Test
    void asleepSkipKeepsConversationWithHistory() {
        stubTwoMembers();
        when(roleplayService.filterAwakeMembers(anyLong(), any(), any()))
                .thenReturn(List.of(memberView(1L, "special", 1L)));
        com.holzyn.actor.domain.dialogue.entity.ActorMessage history =
                new com.holzyn.actor.domain.dialogue.entity.ActorMessage();
        history.setId(60L);
        history.setConversationId(99L);
        history.setRole("assistant");
        history.setType("text");
        history.setStatus("done");
        history.setContent("上一场留下的对话");
        when(messageRepository.findByConversationIdOrderByIdAsc(anyLong())).thenReturn(List.of(history));

        Map<String, Object> r = service.runEpisode(1L, 1L, 1L, "城东市场", 130L, "event", "事件");

        assertEquals("skipped", r.get("status"));
        assertEquals("members-asleep", r.get("skipReason"));
        verify(conversationRepository, never()).delete(any(ActorConversation.class));
    }

    /**
     * The real-time duration cap for an episode: exceeding it wraps the scene up, which together with the per-round cap
     * forms a double guardrail that keeps a long episode from occupying the thread and blocking the world.
     */
    @Test
    void runEpisodeFinishesOnWallClockCap() throws Exception {
        stubTwoMembers();
        ReflectionTestUtils.setField(service, "episodeMaxWallMs", 50L);
        when(roleplayService.runAutonomousGroupRound(any(), any(), any(), any())).thenAnswer(inv -> {
            Thread.sleep(60);
            return 2;
        });

        Map<String, Object> r = service.runEpisode(1L, 1L, 1L, "城东市场", 130L, "probability", null);

        assertEquals("finished", r.get("status"));
        assertTrue(String.valueOf(r.get("finishReason")).contains("现实时长上限"));
        assertEquals(1, r.get("beats"), "首个节拍后超限收尾，不再续拍");
    }

    /**
     * When the world stops, whether the sandbox is closed, the world is stopped manually or it was never active, the
     * episode in progress winds down, since group chat in real time follows the running world.
     */
    @Test
    void runEpisodeFinishesWhenWorldStopped() {
        stubTwoMembers();
        RealtimeDecisionActivationService gate = Mockito.mock(RealtimeDecisionActivationService.class);
        when(gate.isActive(1L)).thenReturn(false);
        ReflectionTestUtils.setField(service, "runtimeGate", gate);

        Map<String, Object> r = service.runEpisode(1L, 1L, 1L, "城东市场", 130L, "probability", null);

        assertEquals("finished", r.get("status"));
        assertTrue(String.valueOf(r.get("finishReason")).contains("世界已停止"));
        verify(roleplayService, never()).runAutonomousGroupRound(any(), any(), any(), any());
    }

    /**
     * A round where nobody wants to take up the conversation, or which produces zero replies, closes the episode
     * naturally instead of extending rounds without end.
     */
    @Test
    void runEpisodeFinishesWhenNoRepliesInRound() {
        stubTwoMembers();
        when(roleplayService.runAutonomousGroupRound(any(), any(), any(), any())).thenReturn(0);

        Map<String, Object> r = service.runEpisode(1L, 1L, 1L, "城东市场", 130L, "probability", null);

        assertEquals("finished", r.get("status"));
        assertTrue(String.valueOf(r.get("finishReason")).contains("无人想接话"));
        verify(roleplayService, times(1)).runAutonomousGroupRound(any(), any(), any(), any());
    }

    /**
 * Layer D of the speaking willingness fix: an idle episode with zero speech in the whole scene is not
     * archived but reclaimed, deleting the member relationships and the conversation row, and no closing roleplay event is
     * published. This keeps conversations of type npc_group with zero messages from piling up in the conversation list, as
     * seen in smoke runs where conversations 1, 65, 67, 68 and 69 were all of that kind, occupying the list and carrying
     * no information at all.
     */
    @Test
    void emptyEpisodeIsRecycledNotArchived() {
        stubTwoMembers();
        when(roleplayService.runAutonomousGroupRound(any(), any(), any(), any())).thenReturn(0);

        Map<String, Object> r = service.runEpisode(1L, 1L, 1L, "城东市场", 130L, "probability", null);

        assertEquals("finished", r.get("status"));
        assertEquals("no-messages", r.get("skipReason"), "空转剧集以 no-messages 收尾");
        assertNull(r.get("eventId"), "空转剧集不发布收尾事件");
        // The conversation is reclaimed through delete and was never saved with status archived.
        verify(conversationRepository, atLeastOnce()).delete(any(ActorConversation.class));
        ArgumentCaptor<ActorConversation> cap = ArgumentCaptor.forClass(ActorConversation.class);
        verify(conversationRepository, atLeastOnce()).save(cap.capture());
        assertTrue(cap.getAllValues().stream().noneMatch(c -> "archived".equals(c.getStatus())),
                "空转剧集不得归档");
        verify(memberRepository, atLeastOnce()).deleteByConversationId(anyLong());
        verify(worldEventBus, never()).publish(anyLong(), eq(1L), any(EventSpec.class));
    }

    /**
     * The data-loss regression that the same layer D fix locked after a self-review: an internal NPC group at one
     * location is reused across episodes, so when the scene produces no reply but the conversation already holds
     * historical messages it must be archived as usual and never reclaimed or deleted, which would wipe the history of
     * the reused conversation.
     */
    @Test
    void reusedConversationWithHistoryIsNotRecycled() {
        stubTwoMembers();
        when(roleplayService.runAutonomousGroupRound(any(), any(), any(), any())).thenReturn(0);
        // The conversation already holds historical messages because it is reused, so zero replies do not make it empty.
        com.holzyn.actor.domain.dialogue.entity.ActorMessage history =
                new com.holzyn.actor.domain.dialogue.entity.ActorMessage();
        history.setId(50L);
        history.setConversationId(99L);
        history.setRole("assistant");
        history.setType("text");
        history.setStatus("done");
        history.setContent("上一场留下的对话");
        when(messageRepository.findByConversationIdOrderByIdAsc(anyLong())).thenReturn(List.of(history));

        Map<String, Object> r = service.runEpisode(1L, 1L, 1L, "城东市场", 130L, "probability", null);

        assertEquals("finished", r.get("status"));
        assertNull(r.get("skipReason"), "有历史消息的会话不得走空转回收口径");
        verify(conversationRepository, never()).delete(any(ActorConversation.class));
        ArgumentCaptor<ActorConversation> cap = ArgumentCaptor.forClass(ActorConversation.class);
        verify(conversationRepository, atLeastOnce()).save(cap.capture());
        assertEquals("archived", cap.getAllValues().get(cap.getAllValues().size() - 1).getStatus(),
                "复用会话必须照常归档");
    }

    /**
     * The episode budget has its own namespace: an asynchronous episode opens its own window and neither overwrites nor
     * consumes the engine tick budget, so when an episode and the engine advance concurrently the AI decisions of the
     * engine are not starved, which locks the regression of an overwriting beginTick.
     */
    @Test
    void episodeBudgetIsolatedFromEngineTickWindow() {
        stubTwoMembers();
        // The engine tick window is opened with a budget of 5.
        budgetGuard.beginTick(1L, 5);

        service.runEpisode(1L, 1L, 1L, "城东市场", 130L, "probability", null);

        // The engine window was neither overwritten nor removed, so 5 units remain.
        assertEquals(5, budgetGuard.remaining(1L), "引擎 tick 预算不受剧集影响");
        // The episode window is closed in the finally block through endEpisode.
        assertEquals(0, budgetGuard.remainingEpisode(1L), "剧集窗口应已关闭");
    }

    /**
     * The event response round through triggerEventResponse: with a sufficient budget and at least two NPCs at the same
     * location it advances one round and archives, while with the master switch off it is skipped and publishes no event.
     */
    @Test
    void eventResponseTriggeredOrDisabled() {
        stubTwoMembers();
        budgetGuard.beginTick(1L, 5);

        service.triggerEventResponse(1L, 1L, 1L, "城东市场", 100L, "妖灵会馆异动");

        ArgumentCaptor<EventSpec> cap = ArgumentCaptor.forClass(EventSpec.class);
        verify(worldEventBus, atLeastOnce()).publish(anyLong(), eq(1L), cap.capture());
        assertTrue(cap.getAllValues().stream().anyMatch(s -> "roleplay".equals(s.getKind())),
                "逐轮/收尾事件均为 kind=roleplay");

        // With the master switch off the round is skipped: no conversation is created and nothing is published.
        Mockito.clearInvocations(worldEventBus);
        ReflectionTestUtils.setField(service, "enabled", false);
        service.triggerEventResponse(1L, 1L, 1L, "城东市场", 100L, "x");
        verify(worldEventBus, never()).publish(anyLong(), eq(1L), any(EventSpec.class));
    }

    /**
     * The event response round follows an independent asynchronous path without a budget window, so it is not blocked by
     * the pre-check reading a remaining budget of 0 because no window exists. A manually injected event runs
     * asynchronously outside the HTTP thread and has no engine tick window, so the pre-check must pass and runEpisode
     * opens its own small ASYNC_EPISODE_BUDGET window, which is the real defect found in the smoke run.
     */
    @Test
    void eventResponseWithoutBudgetWindowProceeds() {
        stubTwoMembers();
        // beginTick is not called, which simulates the independent asynchronous path of a manually injected event with no
        // engine tick window.

        service.triggerEventResponse(1L, 1L, 1L, "城东市场", 100L, "异动");

        ArgumentCaptor<EventSpec> cap = ArgumentCaptor.forClass(EventSpec.class);
        verify(worldEventBus, atLeastOnce()).publish(anyLong(), eq(1L), cap.capture());
        assertTrue(cap.getAllValues().stream().anyMatch(s -> "roleplay".equals(s.getKind())),
                "无窗口异步路径应正常推进并发布 roleplay 事件");
        verify(roleplayService, atLeastOnce()).runAutonomousGroupRound(any(), any(), any(), any());
        // The budget of the self-opened window is finally cleared, since endTick removes it.
        assertEquals(-1, budgetGuard.budgetTotal(1L), "runEpisode 结束后应关闭自开窗口");
    }

    /**
     * Conversation reuse: when an active internal NPC group already exists at the location no new one is created, only
     * reused lazily, and it is saved once at archiving.
     */
    @Test
    void runEpisodeReusesExistingNpcGroupConversation() {
        when(characterRepository.findByProjectIdAndTypeAndDeletedOrderByIdAsc(1L, "special", 0))
                .thenReturn(List.of(character(1, "罗小黑", 4), character(2, "鹿野", 3)));
        when(npcRepository.findByProjectIdAndTypeOrderByIdAsc(1L, "common")).thenReturn(List.of());
        when(memberRepository.findActiveByConversationId(anyLong())).thenReturn(List.of(
                member(1L, "special", 1L), member(2L, "special", 2L)));
        when(memberRepository.save(any(ActorConversationMember.class))).thenAnswer(inv -> inv.getArgument(0));
        when(messageRepository.findByConversationIdOrderByIdAsc(anyLong())).thenReturn(List.of());
        when(roleplayService.runAutonomousGroupRound(any(), any(), any(), any())).thenReturn(2);
        when(roleplayService.filterAwakeMembers(anyLong(), any(), any()))
                .thenReturn(List.of(memberView(1L, "special", 1L), memberView(2L, "special", 2L)));
        // An active internal NPC group already exists at the same location, id=1.
        ActorConversation existing = new ActorConversation();
        existing.setId(9L);
        existing.setProjectId(1L);
        existing.setUserId(1L);
        existing.setMode("group");
        existing.setConversationType("npc_group");
        existing.setStatus("active");
        existing.setLocationId(1L);
        existing.setLocation("城东市场");
        when(conversationRepository.findByProjectIdAndConversationTypeAndStatus(eq(1L), anyString(), anyString()))
                .thenReturn(List.of(existing));
        // The adapter reads back by ID, since archiving goes through findById and save, so the existing conversation is
        // put into the table.
        conversationStore.put(9L, existing);

        Map<String, Object> r = service.runEpisode(1L, 1L, 1L, "城东市场", 100L, "event", "事件");

        assertEquals(9L, r.get("conversationId"), "复用既有 NPC 内群");
        // Creation is not repeated, so there is no save for a new conversation; archiving and the system message refresh
        // each save once, both on the same existing conversation.
        ArgumentCaptor<ActorConversation> cap = ArgumentCaptor.forClass(ActorConversation.class);
        verify(conversationRepository, atLeastOnce()).save(cap.capture());
        assertEquals(9L, cap.getAllValues().get(0).getId(), "复用的既有会话（未新建 id=99）");
        assertTrue(cap.getAllValues().stream().anyMatch(c -> "archived".equals(c.getStatus())),
                "复用会话收尾归档");
    }

    /**
 * The smoke fix of layer B: the pre-check of an event response round is read only and creates no
     * conversation and spends no quota. It returns true with at least two eligible NPCs at the location and false with
     * only one, or with the switch off.
     */
    @Test
    void canTriggerEventResponseChecksSwitchesAndHeadcount() {
        // Two special characters at the location allow a round to open.
        when(characterRepository.findByProjectIdAndTypeAndDeletedOrderByIdAsc(1L, "special", 0))
                .thenReturn(List.of(character(1, "罗小黑", 4), character(2, "鹿野", 3)));
        when(npcRepository.findByProjectIdAndTypeOrderByIdAsc(1L, "common")).thenReturn(List.of());
        assertTrue(service.canTriggerEventResponse(1L, 1L, "城东市场"), "同地点 2 名合格 NPC 可开轮");

        // Only one character is present, so no round can open; this round would not have opened anyway, and the
        // subscriber therefore spends no daily quota.
        when(characterRepository.findByProjectIdAndTypeAndDeletedOrderByIdAsc(1L, "special", 0))
                .thenReturn(List.of(character(1, "罗小黑", 4)));
        assertFalse(service.canTriggerEventResponse(1L, 1L, "城东市场"), "同地点仅 1 名不可开轮");

        // The event response switch is off, so no round can open.
        ReflectionTestUtils.setField(service, "eventResponseEnabled", false);
        assertFalse(service.canTriggerEventResponse(1L, 1L, "城东市场"), "开关关闭不可开轮");

        // Read-only semantics: no conversation may be created or saved at any point.
        verify(conversationRepository, never()).save(any(ActorConversation.class));
    }

    /**
 * The smoke-run reordering of layer A: probabilistic small talk first checks that at least two eligible
     * NPCs are at the location and only then rolls the dice, so an empty location with a single person consumes no random
     * number and creates no conversation. Before the fix the dice were rolled first and the skip came after, which filled
     * the log with trigger followed by skip noise. The assertion is that only the populated location is rolled, so
     * nextDouble is called once.
     */
    @Test
    void probabilityRollsOnlyForLocationsWithEnoughNpcs() {
        // Location 1 is the east market with a single NPC, which must be skipped without rolling, and location 2 is the
        // west tea shed with two NPCs at the same place, which must roll.
        var empty = location(1L, "城东市场");
        var busy = location(2L, "城西茶棚");
        when(locationRepository.locationsOf(1L)).thenReturn(List.of(empty, busy));
        ActorCharacter a = character(1, "罗小黑", 4);
        a.setLocationId(2L);
        a.setLocation("城西茶棚");
        ActorCharacter b = character(2, "鹿野", 3);
        b.setLocationId(2L);
        b.setLocation("城西茶棚");
        when(characterRepository.findByProjectIdAndTypeAndDeletedOrderByIdAsc(1L, "special", 0))
                .thenReturn(List.of(a, b));
        when(npcRepository.findByProjectIdAndTypeOrderByIdAsc(1L, "common")).thenReturn(List.of());
        when(memberRepository.findActiveByConversationId(anyLong())).thenReturn(List.of());
        when(memberRepository.save(any(ActorConversationMember.class))).thenAnswer(inv -> inv.getArgument(0));
        when(conversationRepository.findByProjectIdAndConversationTypeAndStatus(eq(1L), anyString(), anyString()))
                .thenReturn(List.of());
        // The roll counter, since nextDouble is always called when probability is 1.0.
        java.util.concurrent.atomic.AtomicInteger rolls = new java.util.concurrent.atomic.AtomicInteger();
        java.util.Random counting = new java.util.Random() {
            @Override
            public double nextDouble() {
                rolls.incrementAndGet();
                return 0.0; // Below a probability of 1.0, so the roll always triggers.
            }
        };
        ReflectionTestUtils.setField(service, "random", ThreadLocal.withInitial(() -> counting));
        // The populated location opens a round and then winds down because fewer than two members are awake, which avoids
        // reaching the rule-based departure and consuming more random numbers.
        when(roleplayService.filterAwakeMembers(anyLong(), any(), any()))
                .thenReturn(List.of(memberView(1L, "special", 1L)));

        service.maybeTriggerProbability(project(), 100L);

        assertEquals(1, rolls.get(), "只有同地点 ≥2 名 NPC 的地点才掷骰（空地点不掷、不刷日志）");
        // The empty location must not create an internal NPC group, whose location name snapshot would be the east market.
        ArgumentCaptor<ActorConversation> cap = ArgumentCaptor.forClass(ActorConversation.class);
        verify(conversationRepository, atLeastOnce()).save(cap.capture());
        assertTrue(cap.getAllValues().stream().noneMatch(c -> "城东市场".equals(c.getLocation())),
                "同地点仅 1 名的地点不得创建空 NPC 内群");
    }

    // ==================== 2026-10 long-run fixes: natural wrap-up and cleanup of empty placeholders ====================

    /**
     * The fix for unnatural endings: when the scene holds substantive dialogue, the wrap-up writes a natural closing
     * narrative inside the chat as a system message starting with an opening parenthesis, so no technical reason for the
     * close is exposed. The content of the summary event uses natural narration as well, so the timeline no longer shows
     * technical wording such as the AI budget running out and the chat closing there.
     */
    @Test
    void runEpisodeWritesNaturalClosingMessage() {
        stubTwoMembers();
        // The mocked round returns two replies per beat, so it runs the full maxBeats of 20 and wraps up at the story
        // limit, while the mocked budget is never consumed.
        Map<String, Object> r = service.runEpisode(1L, 1L, 1L, "城东市场", 100L, "probability", null);

        assertEquals("finished", r.get("status"));
        // A natural closing narrative appears in the chat as a system message starting with an opening parenthesis and
        // carrying no technical reason.
        verify(messageRepository, atLeastOnce()).save(argThat(
                (com.holzyn.actor.domain.dialogue.entity.ActorMessage m) ->
                        "system".equals(m.getRole()) && m.getContent() != null
                                && m.getContent().startsWith("（")
                                && !m.getContent().contains("AI 预算")
                                && !m.getContent().contains("现实时长上限")));
        // The content of the summary event is in-world natural narration as well.
        ArgumentCaptor<EventSpec> specCap = ArgumentCaptor.forClass(EventSpec.class);
        verify(worldEventBus, atLeastOnce()).publish(anyLong(), eq(1L), specCap.capture());
        boolean hasFinishEvent = specCap.getAllValues().stream()
                .anyMatch(s -> s.getSourceKey() != null && s.getSourceKey().contains("finish"));
        assertTrue(hasFinishEvent, "应收尾总括事件");
        boolean finishNatural = specCap.getAllValues().stream()
                .filter(s -> s.getSourceKey() != null && s.getSourceKey().contains("finish"))
                .allMatch(s -> s.getContent() != null && s.getContent().contains("（")
                        && !s.getContent().contains("AI 预算") && !s.getContent().contains("现实时长上限"));
        assertTrue(finishNatural, "收尾总括事件内容应使用世界内自然叙述");
    }

    /**
     * The fix for abrupt departures and jarring narration: on a rule-based departure, which is the fallback when the
     * budget is short, a member that never spoke leaves silently, without a system message saying that someone had
     * business and left the scene, so the background figure simply disappears.
     */
    @Test
    void ruleBasedLeaveSilentForNeverSpokenMember() {
        stubTwoMembers(); // The members are special1 Luo Xiaohei, special2 Luye and common10, a stall vendor.
        // Controlling the importance: Luo Xiaohei has importance 2 and Luye importance 1, so the lowest importance belongs
        // to Luye, special2.
        when(characterRepository.findById(1L)).thenReturn(Optional.of(character(1, "罗小黑", 2)));
        when(characterRepository.findById(2L)).thenReturn(Optional.of(character(2, "鹿野", 1)));
        // The message history holds speech only from member 1, Luo Xiaohei, so the removed Luye, who never spoke, must
        // leave silently.
        com.holzyn.actor.domain.dialogue.entity.ActorMessage spoke =
                new com.holzyn.actor.domain.dialogue.entity.ActorMessage();
        spoke.setCharacterId(1L);
        spoke.setRole("assistant");
        spoke.setStatus("done");
        spoke.setContent("我说过话");
        when(messageRepository.findByConversationIdOrderByIdAsc(anyLong())).thenReturn(List.of(spoke));
        com.holzyn.actor.shared.dto.dialogue.ConversationView conv = convView(9L, 1L);
        java.util.Random rng = new java.util.Random() {
            @Override
            public double nextDouble() {
                return 0.1; // Triggers the branch where 50 percent of the members leave.
            }
        };

        java.util.Set<String> departed = new java.util.HashSet<>();
        ReflectionTestUtils.invokeMethod(service, "ruleBasedLeave", conv, rng, departed);

        // The member that never spoke leaves silently, so no new system message is added.
        verify(messageRepository, never()).save(argThat(
                (com.holzyn.actor.domain.dialogue.entity.ActorMessage m) -> "system".equals(m.getRole())));
        // The member really was removed, though.
        verify(memberRepository, atLeastOnce()).deleteById(anyLong());
        // The departed member joins the per-episode departure set, so a later refill cannot pull it back.
        assertTrue(departed.contains("npc:2"), "离场的鹿野应记入本场离场集合");
    }

    /**
     * The counterpart of the departure fix: a member that has spoken still gets a system message with natural wording
     * when it leaves, instead of the uniform line saying it had business and left the scene.
     */
    @Test
    void ruleBasedLeaveWritesMessageForSpokenMember() {
        stubTwoMembers();
        when(characterRepository.findById(1L)).thenReturn(Optional.of(character(1, "罗小黑", 2)));
        when(characterRepository.findById(2L)).thenReturn(Optional.of(character(2, "鹿野", 1)));
        // The message history holds speech from Luye, special2, as well, so the departure must write a system narrative.
        com.holzyn.actor.domain.dialogue.entity.ActorMessage spoke =
                new com.holzyn.actor.domain.dialogue.entity.ActorMessage();
        spoke.setCharacterId(2L);
        spoke.setRole("assistant");
        spoke.setStatus("done");
        spoke.setContent("鹿野也说了两句");
        when(messageRepository.findByConversationIdOrderByIdAsc(anyLong())).thenReturn(List.of(spoke));
        com.holzyn.actor.shared.dto.dialogue.ConversationView conv = convView(9L, 1L);
        java.util.Random rng = new java.util.Random() {
            @Override
            public double nextDouble() {
                return 0.1;
            }
        };

        java.util.Set<String> departed = new java.util.HashSet<>();
        ReflectionTestUtils.invokeMethod(service, "ruleBasedLeave", conv, rng, departed);

        // A member that has spoken leaves with a system narrative, instead of the uniform business-and-left line.
        verify(messageRepository, atLeastOnce()).save(argThat(
                (com.holzyn.actor.domain.dialogue.entity.ActorMessage m) ->
                        "system".equals(m.getRole()) && m.getContent() != null
                                && m.getContent().contains("【鹿野】")
                                && !m.getContent().contains("有事离开现场")));
        verify(memberRepository, atLeastOnce()).deleteById(anyLong());
        assertTrue(departed.contains("npc:2"), "离场的鹿野应记入本场离场集合");
    }

    /**
     * Fixing the rule for reclaiming idle conversations: when a conversation holds only failed or streaming placeholder
     * rows with empty content it counts as idle, so the conversation is reclaimed and the placeholder rows are cleaned
     * up. Previously such rows counted as messages, so empty conversations piled up in the list and the front end showed
     * only a character name with no content.
     */
    @Test
    void emptyEpisodeWithOnlyBlankRowsIsRecycled() {
        stubTwoMembers();
        when(roleplayService.runAutonomousGroupRound(any(), any(), any(), any())).thenReturn(0);
        com.holzyn.actor.domain.dialogue.entity.ActorMessage blankFailed =
                new com.holzyn.actor.domain.dialogue.entity.ActorMessage();
        blankFailed.setRole("assistant");
        blankFailed.setType("text");
        blankFailed.setStatus("failed");
        blankFailed.setContent(null);
        com.holzyn.actor.domain.dialogue.entity.ActorMessage blankStreaming =
                new com.holzyn.actor.domain.dialogue.entity.ActorMessage();
        blankStreaming.setRole("assistant");
        blankStreaming.setType("text");
        blankStreaming.setStatus("streaming");
        blankStreaming.setContent("");
        when(messageRepository.findByConversationIdOrderByIdAsc(anyLong()))
                .thenReturn(List.of(blankFailed, blankStreaming));

        Map<String, Object> r = service.runEpisode(1L, 1L, 1L, "城东市场", 130L, "probability", null);

        assertEquals("finished", r.get("status"));
        assertEquals("no-messages", r.get("skipReason"), "仅含空占位行的会话应回收而非归档");
        verify(conversationRepository, atLeastOnce()).delete(any(ActorConversation.class));
        // The empty placeholder rows are cleaned up together with the conversation; since the deleteConversation
        // contract deletes messages by conversation.
        verify(messageRepository, atLeastOnce()).deleteByConversationId(anyLong());
        verify(worldEventBus, never()).publish(anyLong(), eq(1L), any(EventSpec.class));
    }

    // ==================== Orchestration injection context (fixed at the root) ====================

    /** The orchestration injection holds the worldview brief plus the character core card of each member, at most three people. */
    @Test
    void buildOrchestrateInjectedContext_combinesWorldAndMemberCards() throws Exception {
        com.holzyn.actor.domain.agent.context.AiContextInjector injector =
                Mockito.mock(com.holzyn.actor.domain.agent.context.AiContextInjector.class);
        ReflectionTestUtils.setField(service, "aiContextInjector", injector);
        when(injector.worldBrief(1L)).thenReturn("青禾村四面环山，灵脉沉寂。");
        when(injector.characterCard(eq(1L), eq("npc:11"))).thenReturn("姓名：钱串子（集市商人）");
        when(injector.characterCard(eq(1L), eq("npc:12"))).thenReturn("姓名：沈砚秋（青禾村村长）");

        com.holzyn.actor.shared.dto.dialogue.ConversationView conv = convView(1L, 1L);
        com.holzyn.actor.shared.dto.dialogue.ConversationMemberView m1 = memberView(1L, "special", 11L);
        com.holzyn.actor.shared.dto.dialogue.ConversationMemberView m2 = memberView(2L, "special", 12L);

        String ctx = invokeBuildOrchestrateInjectedContext(conv, List.of(m1, m2));
        assertTrue(ctx.contains("[World setting]"));
        assertTrue(ctx.contains("青禾村四面环山"));
        assertTrue(ctx.contains("【Member 1】"));
        assertTrue(ctx.contains("钱串子"));
        assertTrue(ctx.contains("【Member 2】"));
        assertTrue(ctx.contains("沈砚秋"));
        // The worldview comes before the member cards.
        assertTrue(ctx.indexOf("[World setting]") < ctx.indexOf("【Member 1】"));
    }

    /** Batch 2 of the dialogue chain, the wrap-up orchestration injects segment 2D current world dynamics, so the departure and wrap-up decisions rest on the world instant. */
    @Test
    void buildOrchestrateInjectedContext_injectsWorldDynamics() throws Exception {
        com.holzyn.actor.domain.agent.context.AiContextInjector injector =
                Mockito.mock(com.holzyn.actor.domain.agent.context.AiContextInjector.class);
        ReflectionTestUtils.setField(service, "aiContextInjector", injector);
        when(injector.worldBrief(1L)).thenReturn("青禾村四面环山，灵脉沉寂。");
        when(injector.worldDynamicsLine(1L)).thenReturn("青禾村历 0420年05月15日 22时00分 · 夏季");
        when(injector.characterCard(eq(1L), eq("npc:11"))).thenReturn("姓名：钱串子（集市商人）");

        com.holzyn.actor.shared.dto.dialogue.ConversationView conv = convView(1L, 1L);
        com.holzyn.actor.shared.dto.dialogue.ConversationMemberView m1 = memberView(1L, "special", 11L);

        String ctx = invokeBuildOrchestrateInjectedContext(conv, List.of(m1));
        assertTrue(ctx.contains("[World now]"));
        assertTrue(ctx.contains("青禾村历 0420年05月15日 22时00分"), "收尾编排应注入世界历时刻（退场/收尾依据）");
        // World dynamics come before the member cards and after the worldview.
        assertTrue(ctx.indexOf("[World now]") > ctx.indexOf("[World setting]"));
    }

    /** Without the injector wired up the result is empty, which blocks nothing and keeps the existing behaviour. */
    @Test
    void buildOrchestrateInjectedContext_emptyWhenInjectorMissing() throws Exception {
        ReflectionTestUtils.setField(service, "aiContextInjector", com.holzyn.actor.testsupport.PortStubs.stub(com.holzyn.actor.domain.agent.context.AiContextInjector.class));
        com.holzyn.actor.shared.dto.dialogue.ConversationView conv = convView(1L, 1L);
        com.holzyn.actor.shared.dto.dialogue.ConversationMemberView m1 = memberView(1L, "special", 11L);
        assertEquals("", invokeBuildOrchestrateInjectedContext(conv, List.of(m1)));
    }

    /** Without members, or with an empty project, the result is empty. */
    @Test
    void buildOrchestrateInjectedContext_emptyWhenNoMembers() throws Exception {
        com.holzyn.actor.domain.agent.context.AiContextInjector injector =
                Mockito.mock(com.holzyn.actor.domain.agent.context.AiContextInjector.class);
        ReflectionTestUtils.setField(service, "aiContextInjector", injector);
        com.holzyn.actor.shared.dto.dialogue.ConversationView conv = convView(1L, 1L);
        assertEquals("", invokeBuildOrchestrateInjectedContext(conv, List.of()));
    }

    private String invokeBuildOrchestrateInjectedContext(com.holzyn.actor.shared.dto.dialogue.ConversationView conv,
                                                         List<com.holzyn.actor.shared.dto.dialogue.ConversationMemberView> members)
            throws Exception {
        java.lang.reflect.Method m = AutonomousChatService.class.getDeclaredMethod(
                "buildOrchestrateInjectedContext", com.holzyn.actor.shared.dto.dialogue.ConversationView.class, List.class);
        m.setAccessible(true);
        return (String) m.invoke(service, conv, members);
    }
}
