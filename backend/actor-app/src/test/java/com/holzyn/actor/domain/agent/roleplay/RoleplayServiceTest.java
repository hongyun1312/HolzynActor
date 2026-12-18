package com.holzyn.actor.domain.agent.roleplay;

import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.domain.agent.context.AiContextInjector;
import com.holzyn.actor.domain.memory.service.AgentMemoryService;
import com.holzyn.actor.domain.agent.perception.PerceptionService;
import com.holzyn.actor.domain.agent.runtime.AgentRuntime;
import com.holzyn.actor.domain.npc.profile.entity.ActorCharacter;
import com.holzyn.actor.domain.npc.profile.repository.ActorCharacterRepository;
import com.holzyn.actor.domain.npc.profile.service.NpcTypeResolver;
import com.holzyn.actor.domain.npc.state.entity.ActorNpcState;
import com.holzyn.actor.domain.npc.state.repository.ActorNpcStateRepository;
import com.holzyn.actor.domain.npc.state.service.NpcActivityStateService;
import com.holzyn.actor.shared.port.platform.PromptScenePort;
import com.holzyn.actor.domain.growth.persona.service.PersonaService;
import com.holzyn.actor.domain.dialogue.entity.ActorConversation;
import com.holzyn.actor.domain.dialogue.entity.ActorConversationMember;
import com.holzyn.actor.domain.dialogue.entity.ActorMessage;
import com.holzyn.actor.domain.dialogue.repository.ActorConversationMemberRepository;
import com.holzyn.actor.domain.dialogue.repository.ActorConversationRepository;
import com.holzyn.actor.domain.dialogue.repository.ActorMessageRepository;
import com.holzyn.actor.domain.conversation.service.ConversationContextService;
import com.holzyn.actor.domain.conversation.service.ConversationService;
import com.holzyn.actor.domain.conversation.service.GroupChatConfigService;
import com.holzyn.actor.shared.port.PromptCatalog;
import com.holzyn.actor.shared.port.UsageMeter;
import com.holzyn.actor.domain.world.repository.ActorEvolutionTurnRepository;
import com.holzyn.actor.domain.world.repository.ActorSceneRepository;
import com.holzyn.actor.domain.world.repository.ActorWorldSettingRepository;
import com.holzyn.actor.domain.world.service.WorldClockService;
import com.holzyn.actor.shared.dto.ai.AiChatRequest;
import com.holzyn.actor.shared.dto.ai.AiChatResult;
import com.holzyn.actor.shared.dto.ai.AiUsage;
import com.holzyn.actor.ai.spring.AiSpringChatGateway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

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
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import com.holzyn.actor.domain.agent.roleplay.service.RoleplayService;

/**
 * Unit tests for the roleplay component, which C2 made take over the orchestration of ChatService, GroupChatService and
 * WorldEvolutionService, in the same package domain/agent/roleplay.
 *
 * It verifies the message mapping in the static toAiMessage method, where an event becomes a system message, user input
 * stays user and a finished assistant message stays assistant; the assembly of a one-to-one reply in buildReplyMessages,
 * combining the system_prompt, the scene and the injected event history; the confirmation of a crowd member in
 * ensureCrowdMember; and the parsing of the evolution plan in the static parsePlan.
 */
class RoleplayServiceTest {

    private ActorConversationMemberRepository memberRepository;
    private com.holzyn.actor.domain.dialogue.repository.ActorConversationRepository conversationRepository;
    private ActorCharacterRepository characterRepository;
    private ActorMessageRepository messageRepository;
    private ActorNpcStateRepository stateRepository;
    private com.holzyn.actor.shared.port.dialogue.ConversationPort conversationPort;
    /** The in-memory message table; since the port adapter reads back through findById and deletes through deleteById, so the stub behaves like a real table. */
    private final java.util.Map<Long, com.holzyn.actor.domain.dialogue.entity.ActorMessage> messageStore =
            new java.util.LinkedHashMap<>();
    private NpcTypeResolver npcTypeResolver;
    private ConversationContextService conversationContextService;
    private AgentMemoryService agentMemoryService;
    private com.holzyn.actor.shared.port.world.WorldClockReadPort worldClockService;
    private RoleplayContextService roleplayContextService;
    private GroupChatConfigService groupChatConfigService;
    private AiSpringChatGateway aiChatGateway;
    private UsageMeter usageLogService;
    private PromptScenePort promptService;
    private RoleplayService service;

    /** The conversation message stub, left empty by stubGroupRound to mean an opening round, as in layer C of the speaking willingness fix. */
    private List<com.holzyn.actor.domain.dialogue.entity.ActorMessage> groupHistory = List.of();

    /** The N3 social willingness gate, injected as an @Autowired(required=false) field that the unit test fills with a mock; since the field type is the P103 contract. */
    private com.holzyn.actor.shared.port.decision.DecisionGatePort socialWillingnessGate;
    private com.holzyn.actor.shared.port.growth.GrowthCompliancePort compliancePort;

    /** The identity port, which reads for the player profile text; it defaults to an empty string so playerProfileText cannot return null and cause a null pointer exception. */
    private IdentityPort identityPort;

    @BeforeEach
    void setUp() {
        memberRepository = Mockito.mock(ActorConversationMemberRepository.class);
        conversationRepository = Mockito.mock(com.holzyn.actor.domain.dialogue.repository.ActorConversationRepository.class);
        characterRepository = Mockito.mock(ActorCharacterRepository.class);
        stateRepository = Mockito.mock(ActorNpcStateRepository.class);
        messageRepository = Mockito.mock(ActorMessageRepository.class);
        conversationContextService = Mockito.mock(ConversationContextService.class);
        agentMemoryService = Mockito.mock(AgentMemoryService.class);
        worldClockService = Mockito.mock(com.holzyn.actor.shared.port.world.WorldClockReadPort.class);
        roleplayContextService = Mockito.mock(RoleplayContextService.class);
        groupChatConfigService = Mockito.mock(GroupChatConfigService.class);
        identityPort = Mockito.mock(IdentityPort.class);
        Mockito.lenient().when(identityPort.playerProfileText()).thenReturn("");
        aiChatGateway = Mockito.mock(AiSpringChatGateway.class);
        usageLogService = Mockito.mock(UsageMeter.class);
        promptService = Mockito.mock(PromptScenePort.class);
        // O6 G1a: npc:{id} no longer encodes the type, so the real NpcTypeResolver reads actor_profile.type and falls
        // back to special when it cannot resolve. The routine runtime state of an ordinary character now comes from
        // NpcActivityStateService reading actor_state.activity_state, because the state column of the main table is gone.
        npcTypeResolver = new NpcTypeResolver(characterRepository);
        // the service now goes through the P125 and P126 contracts, with the real adapter wrapping the same
        // repository and service mocks, so the existing stubs still apply and the tests cover production semantics
        // instead of restating the port behaviour.
        conversationPort = new com.holzyn.actor.domain.dialogue.plugin.ConversationPortAdapter(
                com.holzyn.actor.testsupport.ViewFixtures.provider(conversationRepository),
                com.holzyn.actor.testsupport.ViewFixtures.provider(messageRepository),
                com.holzyn.actor.testsupport.ViewFixtures.provider(memberRepository),
                com.holzyn.actor.testsupport.ViewFixtures.provider(groupChatConfigService));
        com.holzyn.actor.shared.port.platform.PromptContextPort promptContextPort =
                new com.holzyn.actor.domain.dialogue.plugin.PromptContextPortAdapter(
                        com.holzyn.actor.testsupport.ViewFixtures.provider(conversationContextService));
        // The message table behaves like a real one: save fills in the key and adds the row, findById reads it back, and
        // deleteById or delete removes it.
        when(messageRepository.save(any(com.holzyn.actor.domain.dialogue.entity.ActorMessage.class)))
                .thenAnswer(inv -> {
                    com.holzyn.actor.domain.dialogue.entity.ActorMessage m = inv.getArgument(0);
                    if (m.getId() == null) {
                        m.setId(99L);
                    }
                    messageStore.put(m.getId(), m);
                    return m;
                });
        when(messageRepository.findById(anyLong()))
                .thenAnswer(inv -> Optional.ofNullable(messageStore.get((Long) inv.getArgument(0))));
        Mockito.doAnswer(inv -> {
            messageStore.remove((Long) inv.getArgument(0));
            return null;
        }).when(messageRepository).deleteById(anyLong());
        Mockito.doAnswer(inv -> {
            com.holzyn.actor.domain.dialogue.entity.ActorMessage m = inv.getArgument(0);
            if (m != null) {
                messageStore.remove(m.getId());
            }
            return null;
        }).when(messageRepository).delete(any(com.holzyn.actor.domain.dialogue.entity.ActorMessage.class));
        service = new RoleplayService(
                conversationPort,
                promptContextPort,
                com.holzyn.actor.testsupport.ViewFixtures.queryPort(characterRepository, null),
                aiChatGateway,
                promptService,
                usageLogService,
                Mockito.mock(AgentRuntime.class),
                com.holzyn.actor.testsupport.ViewFixtures.memoryQueryPort(agentMemoryService),
                com.holzyn.actor.testsupport.ViewFixtures.memoryPort(agentMemoryService),
                Mockito.mock(PerceptionService.class),
                worldClockService,
                roleplayContextService,
                identityPort,
                Mockito.mock(PromptCatalog.class),
                Mockito.mock(com.holzyn.actor.shared.port.worldgen.WorldSeedPort.class),
                Mockito.mock(com.holzyn.actor.shared.port.world.WorldEvolutionPort.class),
                new ObjectMapper(),
                new com.holzyn.actor.domain.npc.plugin.NpcActivityPortAdapter(
                        com.holzyn.actor.testsupport.ViewFixtures.provider(
                                // the event bus and the clock were added as dependencies, and this test does not
                                // exercise events, so null means nothing is published.
                                new NpcActivityStateService(stateRepository, null, null))));
        // @Value fields are not injected in unit tests, so the production defaults are filled in explicitly.
        ReflectionTestUtils.setField(service, "perceptionEnabled", true);
        // G1a: persona reads come from PersonaService alone, injected as an @Autowired(required=false) field that the
        // unit test fills with a mock.
        ReflectionTestUtils.setField(service, "personaService",
                Mockito.mock(com.holzyn.actor.shared.port.growth.PersonaPort.class));
        // The N3 social willingness gate is field injected; left unstubbed it returns an empty list, so everyone passes
        // under fail-open.
        socialWillingnessGate = Mockito.mock(com.holzyn.actor.shared.port.decision.DecisionGatePort.class);
        ReflectionTestUtils.setField(service, "socialWillingnessGate", socialWillingnessGate);
        // Layer B of the speaking willingness fix: the @Value threshold field is not injected in unit tests,
        // so the production default of 3 is filled in.
        ReflectionTestUtils.setField(service, "desireThreshold", 3);
        // The stage hard gate lets every character speak: the contract reads null as "not blocked", so the answer has
        // to be null rather than the empty string a neutral stub would return.
        compliancePort = Mockito.mock(com.holzyn.actor.shared.port.growth.GrowthCompliancePort.class);
        Mockito.lenient().when(compliancePort.dialogueBlockReason(anyLong(), anyLong(), any(), any()))
                .thenReturn(null);
        ReflectionTestUtils.setField(service, "compliancePort", compliancePort);
        com.holzyn.actor.testsupport.PortStubs.fill(service);
    }

    /**
     * The conversation message stub for a scene that already has substantive speech, which makes it a non-opening
     * round: it returns the given sessionHistory for the opening-round check and for context assembly, ordered by id.
     */
    private void stubGroupHistory(com.holzyn.actor.domain.dialogue.entity.ActorMessage... messages) {
        groupHistory = List.of(messages);
    }

    /** A finished character speech message, used to decide that a round is not an opening one. */
    private com.holzyn.actor.domain.dialogue.entity.ActorMessage speakerMessage(Long characterId, String name,
                                                                                    String content) {
        com.holzyn.actor.domain.dialogue.entity.ActorMessage m =
                new com.holzyn.actor.domain.dialogue.entity.ActorMessage();
        m.setId(98L);
        m.setConversationId(9L);
        m.setCharacterId(characterId);
        m.setRole("assistant");
        m.setType("text");
        m.setStatus("done");
        m.setContent(content);
        return m;
    }

    /** A gate stub where everyone refuses to speak; the keys are generated as npc:{id} to match the implementation, so a key format drift cannot silently distort the case. */
    private void stubAllUnwilling() {
        when(socialWillingnessGate.evaluateSocialWillingnessBatch(anyLong(), anyList())).thenAnswer(inv -> {
            List<com.holzyn.actor.shared.dto.decision.SocialWillingnessQuery> queries = inv.getArgument(1);
            List<com.holzyn.actor.shared.dto.decision.SocialWillingnessView> out = new java.util.ArrayList<>();
            for (com.holzyn.actor.shared.dto.decision.SocialWillingnessQuery q : queries) {
                out.add(new com.holzyn.actor.shared.dto.decision.SocialWillingnessView(
                        q.key(), false, "RULE", "unwilling", 0.1, 0.2, 1L));
            }
            return out;
        });
    }

    private com.holzyn.actor.domain.dialogue.entity.ActorMessage msg(String role, String type, String status,
                                                                        String content) {
        com.holzyn.actor.domain.dialogue.entity.ActorMessage m =
                new com.holzyn.actor.domain.dialogue.entity.ActorMessage();
        m.setId(99L);
        m.setRole(role);
        m.setType(type);
        m.setStatus(status);
        m.setContent(content);
        return m;
    }

    private com.holzyn.actor.shared.dto.dialogue.ConversationView convView(long id, long projectId, String location) {
        return new com.holzyn.actor.shared.dto.dialogue.ConversationView(id, projectId, 1L, "single", "会话",
                location, null, null, 0, null, "active", null, null, null, null);
    }

    /** The message view fixture; since the static mapping and the port return values use views, while repository stubs still use the entity from msg. */
    private com.holzyn.actor.shared.dto.dialogue.ConversationTurnView msgView(String role, String type, String status,
                                                                    String content) {
        return new com.holzyn.actor.shared.dto.dialogue.ConversationTurnView(99L, 9L, null, role, type, content, null,
                status, null);
    }

    // ==================== Message mapping (static toAiMessage, taken over from ChatService.toAiMessage by C2) ====================

    /** A world event message becomes a system message headed as a world event and followed by the content. */
    @Test
    void worldEventMapsToSystemMessage() {
        AiChatRequest.ChatMessage ai = RoleplayService.toAiMessage(msgView("system", "event", "done", "城东市场发生骚乱"));
        assertNotNull(ai);
        assertEquals("system", ai.role());
        assertEquals("【World event】城东市场发生骚乱", ai.content());
    }

    /** A user message stays user, a finished assistant message stays assistant, and a streaming placeholder is skipped. */
    @Test
    void messageMappingRules() {
        assertEquals("user", RoleplayService.toAiMessage(msgView("user", "text", "done", "你好")).role());
        assertEquals("assistant", RoleplayService.toAiMessage(msgView("assistant", "text", "done", "你好呀")).role());
        assertNull(RoleplayService.toAiMessage(msgView("assistant", "text", "streaming", "")), "streaming 占位跳过");
    }

    // ==================== One-to-one reply assembly (buildReplyMessages, taken over from ChatService.buildMessages by C2) ====================

    /**
     * One-to-one assembly combines the system_prompt carrying the character card, the scene, the currently seen text from
     * perception and the history whose events are injected as system messages.
     */
    @Test
    void buildReplyMessagesAssemblesSystemSceneAndHistory() {
        com.holzyn.actor.shared.dto.dialogue.ConversationView conv = convView(200L, 100L, "城东茶馆");
        when(memberRepository.findActiveByConversationId(200L))
                .thenReturn(List.of(memberRow(1L, "special", 3L, null)));
        when(roleplayContextService.resolveCharacterPrompt(100L, "special", 3L)).thenReturn("你是茶馆掌柜玄铁。");
        when(worldClockService.currentGameHour(100L)).thenReturn(100L);
        when(worldClockService.gameTimeTextOf(100L, 100L)).thenReturn("第三日午时");
        when(conversationContextService.buildContext(anyLong(), anyLong(), any(), anyString())).thenReturn("");
        // D2 C-16: the new signature, which takes an excludeTexts list, is stubbed to an empty string too.
        when(conversationContextService.buildContext(anyLong(), anyLong(), any(), anyString(), any())).thenReturn("");
        when(agentMemoryService.conversationSummaryContext(anyLong(), any())).thenReturn("");
        when(messageRepository.findByConversationIdOrderByIdAsc(200L)).thenReturn(List.of(
                msg("user", "text", "done", "掌柜，来壶茶"),
                msg("system", "event", "done", "城东市场发生骚乱")));
        when(characterRepository.findById(3L)).thenReturn(Optional.of(character()));

        List<AiChatRequest.ChatMessage> messages = service.buildReplyMessages(conv, 100L, 3L, 1L);

        assertNotNull(messages);
        // the character card moved from the system message to the first user message, because the gateway
        // appends all caller system content to the end of the last user message, which kept the card section out of the
        // prefix cache; in a group chat the card ended up in the last 2,250 characters of the prompt.
        assertTrue("user".equals(messages.get(0).role())
                        && messages.get(0).content().contains("你是茶馆掌柜玄铁。"),
                "角色卡应挂在首条 user（前缀缓存修复：卡段前置、与常驻段连成一条长前缀）");
        assertTrue(messages.stream().anyMatch(m -> "user".equals(m.role()) && m.content().contains("第三日午时")),
                "应含场景注入（O4 分层：场景变化段在 user 触发消息中，随时钟刷新）");
        assertTrue(messages.stream().anyMatch(m -> "user".equals(m.role()) && "掌柜，来壶茶".equals(m.content())));
        assertTrue(messages.stream().anyMatch(m -> "user".equals(m.role()) && m.content().contains("【World event】城东市场发生骚乱")),
                "历史世界事件（O4 分层：事件→user 角色，避免 system 合并污染稳定前缀）");
        assertTrue(messages.stream().anyMatch(m -> "user".equals(m.role()) && m.content().contains("—— TASK ——")),
                "应含分层 TASK 段（O4 六层结构）");
        assertTrue(messages.stream().anyMatch(m -> "user".equals(m.role()) && m.content().contains("—— OUTPUT_FORMAT ——")),
                "应含分层 OUTPUT_FORMAT 段（O4 六层结构）");
    }

    /**
 * Batch 2 of the dialogue chain, one-to-one assembly injects the V2.0 segments, namely segment 1A
     * worldview as a system prefix, segment 2D current world dynamics, segment 2F few-shot from the real history and
     * segment 3I post-history behaviour guardrails.
     */
    @Test
    void buildReplyMessagesWithInjector_injectsV2DialogueSegments() {
        com.holzyn.actor.shared.dto.dialogue.ConversationView conv = convView(200L, 100L, "城东茶馆");
        when(memberRepository.findActiveByConversationId(200L))
                .thenReturn(List.of(memberRow(1L, "special", 3L, null)));
        when(roleplayContextService.resolveCharacterPrompt(100L, "special", 3L)).thenReturn("你是茶馆掌柜玄铁。");
        when(worldClockService.currentGameHour(100L)).thenReturn(100L);
        when(worldClockService.gameTimeTextOf(100L, 100L)).thenReturn("第三日午时");
        when(conversationContextService.buildContext(anyLong(), anyLong(), any(), anyString())).thenReturn("");
        when(conversationContextService.buildContext(anyLong(), anyLong(), any(), anyString(), any())).thenReturn("");
        when(agentMemoryService.conversationSummaryContext(anyLong(), any())).thenReturn("");
        when(messageRepository.findByConversationIdOrderByIdAsc(200L)).thenReturn(List.of(
                msg("user", "text", "done", "掌柜，来壶茶")));
        when(characterRepository.findById(3L)).thenReturn(Optional.of(character()));

        AiContextInjector inj = Mockito.mock(AiContextInjector.class);
        when(inj.worldBrief(100L)).thenReturn("青禾村是大雍朝青岳山东麓的仙凡混居村落。");
        when(inj.worldDynamicsLine(100L)).thenReturn("青禾村历 0420年05月15日 06时00分 · 夏季");
        when(inj.dialogueFewShot(100L, "npc:3"))
                .thenReturn("【Sample exchange】\n对方（钱串子）：集市今天散得早。\n你（玄铁）：可不是，我正收拾摊子。");
        ReflectionTestUtils.setField(service, "aiContextInjector", inj);

        ActorMessage pending = new ActorMessage();
        pending.setId(100L);
        pending.setCharacterId(3L);
        List<AiChatRequest.ChatMessage> messages = service.buildReplyMessages(conv, 100L, 3L, 1L);

        // segment 1A and the character card both moved to the first user message, with the card section
        // first, and no longer go into the system prefix.
        assertTrue("user".equals(messages.get(0).role())
                        && messages.get(0).content().contains("[World setting]")
                        && messages.get(0).content().contains("青禾村是大雍朝"),
                "段 1A 世界观（common_knowledge 精炼常识）应拼入首条 user 卡段（前缀缓存修复）");
        String trigger = messages.stream().filter(m -> "user".equals(m.role()))
                .map(AiChatRequest.ChatMessage::content).collect(Collectors.joining("\n"));
        assertTrue(trigger.contains("[World now]"), "段 2D 世界动态应注入触发消息");
        assertTrue(trigger.contains("青禾村历 0420年05月15日"), "段 2D 应含精简行内容");
        assertTrue(trigger.contains("【Sample exchange】"), "段 2F few-shot 应注入触发消息");
        assertTrue(trigger.contains("你（玄铁）：可不是"), "few-shot 应含该角色真实发言");
        assertTrue(trigger.contains("—— POST_HISTORY_GUARD ——"), "段 3I 行为护栏应在触发消息中（Post-History 位）");
        assertTrue(trigger.contains("Speak as 玄铁 in the first person"), "段 3I 护栏文本应注入");
        assertTrue(trigger.indexOf("—— POST_HISTORY_GUARD ——") > trigger.indexOf("—— TASK ——"),
                "段 3I 应在 TASK（段 2H）之后（历史之后高权重位）");
    }

    // ==================== Crowd member confirmation (ensureCrowdMember, the F4 bridge) ====================

    /**
     * The result is true when the member appears in the conversation with member_type=common, the historical crowd
     * value, and false otherwise.
     */
    @Test
    void ensureCrowdMemberChecksMembership() {
        when(memberRepository.findActiveByConversationId(9L))
                .thenReturn(List.of(memberRow(1L, "common", 38L, null)));
        // G1a: whether a character is ordinary comes from actor_profile.type, since the reference no longer encodes the
        // type; 38 is common and 3 is special.
        when(characterRepository.findById(38L)).thenReturn(Optional.of(npc(38L, "common")));
        when(characterRepository.findById(3L)).thenReturn(Optional.of(character()));

        assertTrue(service.ensureCrowdMember(9L, "npc:38"));
        assertFalse(service.ensureCrowdMember(9L, "npc:39"), "非在会成员 false");
        assertFalse(service.ensureCrowdMember(9L, "npc:3"), "special 成员不算普通型（common）");
        assertFalse(service.ensureCrowdMember(null, "npc:38"));
    }

    // ==================== Evolution plan parsing (static parsePlan, taken over from WorldEvolutionService.parsePlan by C2) ====================

    /** Legal plan JSON is parsed into the messages of the characters that are present, with joins, leaves and shouldFinish passed through. */
    @Test
    void parsePlanKeepsActiveMessagesOnly() {
        String json = "{\"messages\":[{\"characterId\":1,\"type\":\"text\",\"content\":\"来了\"},"
                + "{\"characterId\":2,\"type\":\"action\",\"content\":\"（离开）\"}],"
                + "\"sceneEvent\":\"起风了\",\"joins\":[],\"leaves\":[],"
                + "\"shouldFinish\":false,\"finishReason\":\"\",\"summary\":\"\"}";
        Map<String, Object> plan = RoleplayService.parsePlan(json, List.of(1L));
        assertNotNull(plan);
        assertEquals(1, ((List<?>) plan.get("messages")).size(), "仅保留在场角色 1 的消息");
        assertEquals("起风了", plan.get("sceneEvent"));
    }

    /** Invalid JSON yields null, and the fallback is the caller's responsibility. */
    @Test
    void parsePlanReturnsNullOnInvalidJson() {
        assertNull(RoleplayService.parsePlan("这不是JSON", List.of(1L)));
        assertNull(RoleplayService.parsePlan(null, List.of(1L)));
    }

    // ==================== llama.cpp compatibility normalisation (normalizeForLlm, the fix for empty responses with several system messages) ====================

    private static AiChatRequest.ChatMessage cm(String role, String content) {
        return new AiChatRequest.ChatMessage(role, content);
    }

    /** The structure that really failed in a group chat, several consecutive system messages plus the assistant history plus a trailing system message saying whose turn it is, is merged into one system message followed by a trailing user message. */
    @Test
    void normalizeMergesConsecutiveSystemsAndConvertsTrailingInstructionToUser() {
        List<AiChatRequest.ChatMessage> in = List.of(
                cm("system", "你是钱串子，走南闯北的货郎。"),
                cm("system", "【Core memory】常跑青岳山一线。"),
                cm("system", "【Current state】在青禾村客栈躲雨。"),
                cm("assistant", "李姐：这雨下得邪乎。"),
                cm("assistant", "王婆：可不是。"),
                cm("system", "当前轮到【钱串子】发言。请接话。"));
        List<AiChatRequest.ChatMessage> out = RoleplayService.normalizeForLlm(in);
        assertEquals(4, out.size(), "4 system + 2 assistant + 1 指示 → 合并后 1 system + 2 assistant + 1 user");
        assertEquals("system", out.get(0).role());
        assertTrue(out.get(0).content().contains("你是钱串子"), "身份保留");
        assertTrue(out.get(0).content().contains("【Core memory】"), "记忆保留");
        assertTrue(out.get(0).content().contains("【Current state】"), "状态保留");
        assertTrue(out.get(0).content().contains("\n\n"), "system 以空行拼接");
        assertEquals("assistant", out.get(1).role());
        assertEquals("assistant", out.get(2).role());
        assertEquals("user", out.get(3).role(), "末尾「当前轮到」指示应转为 user 触发生成");
        assertEquals("当前轮到【钱串子】发言。请接话。", out.get(3).content());
    }

    /** The evolution step structure, all system messages holding the persona, the context, the memories, the per-step history and the instruction, is merged into one system paragraph followed by a trailing user message. */
    @Test
    void normalizeEvolutionBeatShape() {
        List<AiChatRequest.ChatMessage> in = List.of(
                cm("system", "你是茶馆掌柜。"),
                cm("system", "【World setting】小镇设定。"),
                cm("system", "【记忆】昨天的事。"),
                cm("system", "钱串子：明儿个赶集。"),
                cm("system", "当前轮到【你】。这一拍是【对话】。"));
        List<AiChatRequest.ChatMessage> out = RoleplayService.normalizeForLlm(in);
        assertEquals(2, out.size());
        assertEquals("system", out.get(0).role());
        assertTrue(out.get(0).content().contains("你是茶馆掌柜") && out.get(0).content().contains("钱串子：明儿个赶集"));
        assertEquals("user", out.get(1).role());
        assertTrue(out.get(1).content().contains("这一拍是【对话】"));
    }

    /** When the message before the trailing instruction is already user, because the player has just spoken, the instruction is appended as a separate user message, since consecutive user messages are compatible in practice. */
    @Test
    void normalizeAppendsTrailingInstructionAsSeparateUser() {
        List<AiChatRequest.ChatMessage> in = List.of(
                cm("system", "身份段。"),
                cm("user", "掌柜，来壶茶"),
                cm("system", "当前轮到【掌柜】发言。请回应。"));
        List<AiChatRequest.ChatMessage> out = RoleplayService.normalizeForLlm(in);
        assertEquals(3, out.size());
        assertEquals("system", out.get(0).role());
        assertEquals("user", out.get(1).role());
        assertEquals("掌柜，来壶茶", out.get(1).content(), "玩家消息原样保留");
        assertEquals("user", out.get(2).role(), "末尾指示转为独立 user 触发消息");
        assertEquals("当前轮到【掌柜】发言。请回应。", out.get(2).content());
    }

    /** When the input is already one system message plus one user message, as in a JSON evaluation request, the structure is left unchanged. */
    @Test
    void normalizeKeepsSingleSystemUserShape() {
        List<AiChatRequest.ChatMessage> in = List.of(
                cm("system", "你只输出严格的 JSON。"),
                cm("user", "评估各成员发言欲望。"));
        List<AiChatRequest.ChatMessage> out = RoleplayService.normalizeForLlm(in);
        assertEquals(2, out.size());
        assertEquals("system", out.get(0).role());
        assertEquals("user", out.get(1).role());
        assertEquals("你只输出严格的 JSON。", out.get(0).content());
    }

    /** A world event in the middle of the history, with a system message between user and assistant messages and a user message at the end, is collected into the single leading system section. */
    @Test
    void normalizeCollectsMidHistorySystemsToTop() {
        List<AiChatRequest.ChatMessage> in = List.of(
                cm("system", "身份段。"),
                cm("user", "掌柜，来壶茶"),
                cm("assistant", "客官稍等。"),
                cm("system", "【World event】城东市场发生骚乱"),
                cm("user", "再上盘点心。"));
        List<AiChatRequest.ChatMessage> out = RoleplayService.normalizeForLlm(in);
        assertEquals(4, out.size());
        assertEquals("system", out.get(0).role());
        assertTrue(out.get(0).content().contains("身份段") && out.get(0).content().contains("【World event】城东市场发生骚乱"),
                "中途事件应收集进唯一前置 system（llama.cpp 禁止非开头 system）");
        assertEquals("user", out.get(1).role());
        assertEquals("assistant", out.get(2).role());
        assertEquals("user", out.get(3).role(), "末尾 user 保持原位");
    }

    /** An empty or single-element input is returned unchanged. */
    @Test
    void normalizeHandlesEmptyAndSingle() {
        assertNull(RoleplayService.normalizeForLlm(null));
        assertTrue(RoleplayService.normalizeForLlm(List.of()).isEmpty());
        List<AiChatRequest.ChatMessage> one = List.of(cm("system", "单独一段。"));
        List<AiChatRequest.ChatMessage> out = RoleplayService.normalizeForLlm(one);
        assertEquals(1, out.size());
        assertEquals("user", out.get(0).role(), "仅一段 system → 转 user 保证模型产出");
    }

    // ==================== Helpers ====================

    private ActorCharacter character() {
        ActorCharacter ch = new ActorCharacter();
        ch.setId(3L);
        ch.setProjectId(100L);
        ch.setName("玄铁");
        return ch;
    }

    /** The ordinary NPC fixture; under G1a and the single main table it must set type to common explicitly, because the entity default is special. */
    private ActorCharacter npc(Long id, String type) {
        ActorCharacter n = new ActorCharacter();
        n.setId(id);
        n.setProjectId(100L);
        n.setName("摊贩甲");
        n.setType(type);
        return n;
    }

    // ==================== P0 fix from the long run: guard against runaway loops in group chats without a player ====================

    private com.holzyn.actor.shared.dto.dialogue.ConversationMemberView gmember(long id, String type, Long characterId,
                                                                      String name) {
        return new com.holzyn.actor.shared.dto.dialogue.ConversationMemberView(id, 9L, characterId, type, name, null);
    }

    /** The member row fixture for stubbing at the repository, where the real adapter projects the entity into a view. */
    private com.holzyn.actor.domain.dialogue.entity.ActorConversationMember memberRow(long id, String type,
                                                                                          Long characterId,
                                                                                          String name) {
        com.holzyn.actor.domain.dialogue.entity.ActorConversationMember m =
                new com.holzyn.actor.domain.dialogue.entity.ActorConversationMember();
        m.setId(id);
        m.setConversationId(9L);
        m.setMemberType(type);
        m.setCharacterId(characterId);
        m.setMemberName(name);
        return m;
    }

    private com.holzyn.actor.shared.dto.dialogue.ConversationView gconv() {
        return new com.holzyn.actor.shared.dto.dialogue.ConversationView(9L, 100L, 1L, "group", "城东茶馆 · 群聊",
                "城东茶馆", null, null, 0, null, "active", null, null, null, null);
    }

    /** The conversation row behind the port, so the ownership lookup of the stream endpoint resolves. */
    private com.holzyn.actor.domain.dialogue.entity.ActorConversation conversationRow(long id, Long userId,
                                                                                      String mode) {
        com.holzyn.actor.domain.dialogue.entity.ActorConversation c =
                new com.holzyn.actor.domain.dialogue.entity.ActorConversation();
        c.setId(id);
        c.setProjectId(100L);
        c.setUserId(userId);
        c.setMode(mode);
        c.setTitle("城东茶馆 · 群聊");
        c.setStatus("active");
        return c;
    }

    private ActorCharacter characterWithActivity(String currentActivity) {
        ActorCharacter ch = character();
        ch.setCurrentActivity(currentActivity);
        return ch;
    }

    /**
     * The general stub for a group chat round: daytime at 12 o'clock with everyone awake, the AI that evaluates the
     * speaker, the AI that generates the reply, and the member profiles.
     *
     * The members are the conversation members, decideJson is the output of the speaker evaluation, where null means the
     * evaluation failed, and replyText is the generated reply, where null means that no reply is generated.
     */
    private void stubGroupRound(List<com.holzyn.actor.shared.dto.dialogue.ConversationMemberView> members, String decideJson,
                                String replyText) {
        when(memberRepository.findActiveByConversationId(9L))
                .thenReturn(members.stream()
                        .map(v -> memberRow(v.id() == null ? 0L : v.id(), v.memberType(), v.characterId(),
                                v.memberName()))
                        .toList());
        when(groupChatConfigService.getMaxReplies(1L)).thenReturn(5);
        // The per-round awake filter uses the position the engine actually advanced to, not the flow clock, which is the
        // P0 fix.
        when(worldClockService.currentEngineGameHour(100L)).thenReturn(12L);
        // The conversation messages default to empty, which means an opening round per layer C of the
        // speaking willingness fix; cases that need a scene where somebody already spoke set it through
        // stubGroupHistory(...).
        groupHistory = List.of();
        when(messageRepository.findByConversationIdOrderByIdAsc(9L)).thenAnswer(inv -> groupHistory);
        when(characterRepository.findById(anyLong())).thenAnswer(inv -> {
            Long id = inv.getArgument(0);
            return Optional.of(characterWithActivity(null));
        });
        when(promptService.groupOrchestrator(anyLong(), anyLong(), anyString(), anyString(), any()))
                .thenReturn("评估各成员发言欲望，输出 JSON。");
        when(roleplayContextService.resolveCharacterPrompt(eq(100L), eq("special"), eq(3L), anyLong(), anyList()))
                .thenReturn("你是茶馆掌柜玄铁。");
        when(roleplayContextService.resolveCharacterPrompt(eq(100L), eq("special"), eq(4L), anyLong(), anyList()))
                .thenReturn("你是货郎钱串子。");
        // The fourth argument, lastUserText, may be null for an empty history, so any() must be used, since anyString()
        // does not match null.
        when(conversationContextService.buildContext(anyLong(), anyLong(), any(), any())).thenReturn("");
        when(conversationContextService.buildContext(anyLong(), anyLong(), any(), anyString(), any())).thenReturn("");
        when(agentMemoryService.conversationSummaryContext(anyLong(), any())).thenReturn("");
        // O4 prompt engineering, both the group chat evaluation and the reply generation go through a
        // non-streaming chatCompletion and are told apart by the request content. A reply request carries the
        // OUTPUT_FORMAT enforcement sentence and returns the DIALOG_JSON contract, otherwise the request is a speaker
        // evaluation and returns decideJson.
        String replyJson = replyText == null ? null
                : "{\"dialogue\":\"" + replyText + "\",\"action\":\"\","
                + "\"emotion_update\":{\"emotion\":\"平淡\",\"intensity\":1},\"internal_thought\":\"\"}";
        when(aiChatGateway.chatCompletion(anyLong(), anyLong(), any(), any(AiChatRequest.class)))
                .thenAnswer(inv -> {
                    AiChatRequest req = inv.getArgument(3);
                    boolean replyRequest = req != null && req.messages() != null
                            && req.messages().stream().anyMatch(m -> m.content() != null
                            && m.content().contains("DO NOT OUTPUT ANYTHING OTHER THAN VALID JSON"));
                    if (replyRequest) {
                        return replyJson == null ? new AiChatResult("不是JSON", "test-model", 10, 5, 0, 1L)
                                : new AiChatResult(replyJson, "test-model", 10, 5, 0, 1L);
                    }
                    return decideJson == null ? new AiChatResult("不是JSON", "test-model", 10, 5, 0, 1L)
                            : new AiChatResult(decideJson, "test-model", 10, 5, 0, 1L);
                });
    }

    // ==================== Player-triggered group chat reaches the round (regression: the dispatch was lost) ====================

    /**
 * The move dropped the dispatch of the group round from {@code stream}, so a group chat opened an SSE
     * stream that never produced a frame and the page waited for the timeout with no reply.
     *
     * The round runs on its own thread, so the case waits for the reply row instead of sleeping a fixed time, and it
     * runs with no world clock running on purpose: the player path must not depend on the world being advanced.
     */
    @Test
    void streamDispatchesGroupRound() throws Exception {
        when(conversationRepository.findById(9L)).thenReturn(Optional.of(conversationRow(9L, 1L, "group")));
        when(identityPort.currentUserId()).thenReturn(1L);
        stubGroupRound(List.of(gmember(1L, "special", 3L, "玄铁"), gmember(2L, "special", 4L, "钱串子")),
                "{\"memberIndex\":1,\"desire\":5,\"reason\":\"想聊\"}", "今晚的月色真不错。");

        SseEmitter emitter = service.stream(9L, null);

        assertNotNull(emitter, "群聊必须返回一条流");
        long deadline = System.currentTimeMillis() + 5_000;
        boolean replied = false;
        while (System.currentTimeMillis() < deadline) {
            replied = messageStore.values().stream().anyMatch(m -> "done".equals(m.getStatus())
                    && m.getCharacterId() != null && m.getCharacterId() == 3L);
            if (replied) {
                break;
            }
            Thread.sleep(20);
        }
        assertTrue(replied, "群聊 /stream 没有驱动任何角色发言：群聊轮没有派发（世界停止与玩家群聊无关）");
    }

    /**
     * P0 core fix 1: when the AI states that nobody wants to take up the conversation, with desire=2 below the threshold
     * of 3, the round ends with no reply, instead of falling into the polling fallback that forces the first member to
     * speak, which was the root cause of the endless loop in the v1 long run; this case locks the regression.
     *
 * Layer C of the speaking willingness fix requires this case to be a scene where somebody already spoke,
     * which makes it a non-opening round: in an opening round desire is only used for ordering and is no longer a gate,
     * as covered by autonomousKickoffRoundStillGetsFirstSpeaker.
     */
    @Test
    void autonomousRoundEndsWhenNobodyWantsToSpeak() {
        stubGroupRound(List.of(gmember(1L, "special", 3L, "玄铁"), gmember(2L, "special", 4L, "钱串子")),
                "{\"memberIndex\":1,\"desire\":2,\"reason\":\"困了，不想接话\"}", null);
        stubGroupHistory(speakerMessage(4L, "钱串子", "天色不早了，我先收摊。"));

        int replies = service.runAutonomousGroupRound(gconv(), 1L, new AtomicBoolean(true));

        assertEquals(0, replies, "无人想接话必须结束本轮（本场已有人发言）");
        verify(aiChatGateway, never()).chatCompletionStream(anyLong(), anyLong(), any(), any(AiChatRequest.class), any(), any());
    }

    // ==================== N6 bidirectional linkage between LOD and group chat participation ====================

    /**
     * The dialogue-side bonus of the N6 bidirectional linkage: in a non-opening round the AI judges desire=2, below the
     * threshold of 3, but the member sits in participation tier 2, having spoken several times in the last six game
     * hours, so a procedural +1 brings desire to 3 and the member speaks as usual, because someone already in the
     * conversation is more willing to answer. The bonus only adds points and changes neither the parsing of desire nor
     * the threshold semantics, so layers B and C of the speaking willingness work are unaffected.
     */
    @Test
    void desireParticipationBoostCrossesThreshold() {
        stubGroupRound(List.of(gmember(1L, "special", 3L, "玄铁"), gmember(2L, "special", 4L, "钱串子")),
                "{\"memberIndex\":1,\"desire\":2,\"reason\":\"有点累，不太想开口\"}", "既然都在这儿，我来说两句。");
        stubGroupHistory(speakerMessage(4L, "钱串子", "今天集市上人真多。"));
        com.holzyn.actor.shared.port.growth.AttentionPort provider =
                Mockito.mock(com.holzyn.actor.shared.port.growth.AttentionPort.class);
        when(provider.tierOf(anyLong(), anyString())).thenReturn("ambient");
        when(provider.participationLevel(anyLong(), anyString())).thenReturn(2);
        ReflectionTestUtils.setField(service, "attentionPort", provider);

        int replies = service.runAutonomousGroupRound(gconv(), 1L, new AtomicBoolean(true));

        assertTrue(replies >= 1, "参与度档 2 → desire 2+1=3 ≥ 阈值 3 → 应发言（非开场轮）");
    }

    /**
     * The no-signal fallback of the N6 bidirectional linkage: in a non-opening round the AI judges desire=2 but the
     * member is in participation tier 0 or is not the focus, so no points are added and the round still closes naturally
     * as nobody wanting to answer, leaving the existing semantics strictly unchanged.
     */
    @Test
    void desireBoostNoSignalKeepsOldBehavior() {
        stubGroupRound(List.of(gmember(1L, "special", 3L, "玄铁"), gmember(2L, "special", 4L, "钱串子")),
                "{\"memberIndex\":1,\"desire\":2,\"reason\":\"困了\"}", null);
        stubGroupHistory(speakerMessage(4L, "钱串子", "我先收摊了。"));
        com.holzyn.actor.shared.port.growth.AttentionPort provider =
                Mockito.mock(com.holzyn.actor.shared.port.growth.AttentionPort.class);
        when(provider.tierOf(anyLong(), anyString())).thenReturn("ambient");
        when(provider.participationLevel(anyLong(), anyString())).thenReturn(0);
        ReflectionTestUtils.setField(service, "attentionPort", provider);

        int replies = service.runAutonomousGroupRound(gconv(), 1L, new AtomicBoolean(true));

        assertEquals(0, replies, "无参与度信号时 desire 不加分 → 保持无人想接话收束");
    }

    /**
     * The signal source of the N6 bidirectional linkage: after a successful group chat speech the speaker records spoke
     * and the other present members record attended, which is the dialogue-side entry point that feeds participation back
     * into attention, entirely in memory and with no side effects.
     */
    @Test
    void groupReplyRecordsParticipation() {
        stubGroupRound(List.of(gmember(1L, "special", 3L, "玄铁"), gmember(2L, "special", 4L, "钱串子")),
                "{\"memberIndex\":1,\"desire\":5,\"reason\":\"想聊\"}", "今晚的月色真不错。");
        stubGroupHistory(speakerMessage(4L, "钱串子", "集市今天散得早。"));
        when(worldClockService.currentEngineGameSecond(100L)).thenReturn(1_000_000L);
        com.holzyn.actor.shared.port.growth.AttentionPort provider =
                Mockito.mock(com.holzyn.actor.shared.port.growth.AttentionPort.class);
        when(provider.tierOf(anyLong(), anyString())).thenReturn("ambient");
        when(provider.participationLevel(anyLong(), anyString())).thenReturn(0);
        ReflectionTestUtils.setField(service, "attentionPort", provider);

        service.runAutonomousGroupRound(gconv(), 1L, new AtomicBoolean(true));

        // The speaker records spoke at least once and the other present members record attended at least once. A round
        // may hold several steps, so atLeastOnce locks that the signal source is really written, while the ref format is
        // matched loosely with anyString.
        verify(provider, atLeastOnce()).recordParticipation(eq(100L), anyString(),
                eq(com.holzyn.actor.shared.port.growth.AttentionPort.PARTICIPATION_SPOKE),
                eq(1_000_000L));
        verify(provider, atLeastOnce()).recordParticipation(eq(100L), anyString(),
                eq(com.holzyn.actor.shared.port.growth.AttentionPort.PARTICIPATION_ATTENDED),
                eq(1_000_000L));
    }

    /**
 * Batch 2 of the dialogue chain, the per-character reply assembly in a group chat, including autonomous
     * dialogue without a player, injects the V2.0 segments, namely segment 1A worldview as a system prefix, segment 2D
     * current world dynamics, segment 2F few-shot and segment 3I post-history behaviour guardrails. The wrap-up of
     * autonomous dialogue reuses the same chain through generateGroupMemberSink and buildCharacterMessages.
     */
    @Test
    void groupReplyWithInjector_injectsV2DialogueSegments() {
        stubGroupRound(List.of(gmember(1L, "special", 3L, "玄铁"), gmember(2L, "special", 4L, "钱串子")),
                "{\"memberIndex\":1,\"desire\":5,\"reason\":\"想聊\"}", "今晚的月色真不错。");
        stubGroupHistory(speakerMessage(4L, "钱串子", "集市今天散得早。"));
        AiContextInjector inj = Mockito.mock(AiContextInjector.class);
        when(inj.worldBrief(100L)).thenReturn("青禾村是大雍朝青岳山东麓的仙凡混居村落。");
        when(inj.worldDynamicsLine(100L)).thenReturn("青禾村历 0420年05月15日 06时00分 · 夏季");
        when(inj.dialogueFewShot(100L, "npc:3"))
                .thenReturn("【Sample exchange】\n对方（钱串子）：集市今天散得早。\n你（玄铁）：可不是。");
        ReflectionTestUtils.setField(service, "aiContextInjector", inj);

        int replies = service.runAutonomousGroupRound(gconv(), 1L, new AtomicBoolean(true));

        assertTrue(replies >= 1, "开场轮应产生回复（V2.0 段位注入不阻断生成）");
        ArgumentCaptor<AiChatRequest> captor = ArgumentCaptor.forClass(AiChatRequest.class);
        verify(aiChatGateway, atLeastOnce()).chatCompletion(anyLong(), anyLong(), any(), captor.capture());
        AiChatRequest replyReq = captor.getAllValues().stream()
                .filter(r -> r.messages() != null && r.messages().stream()
                        .anyMatch(m -> m.content() != null
                                && m.content().contains("DO NOT OUTPUT ANYTHING OTHER THAN VALID JSON")))
                .findFirst().orElse(null);
        assertNotNull(replyReq, "应捕获群聊逐角色回复请求（DIALOG_JSON 契约）");
        String all = replyReq.messages().stream()
                .map(m -> m.role() + "|" + (m.content() == null ? "" : m.content()))
                .collect(Collectors.joining("\n"));
        assertTrue(all.contains("[World setting]"), "群聊 system 前缀应含段 1A 世界观");
        assertTrue(all.contains("[World now]"), "群聊触发消息应含段 2D 世界动态");
        assertTrue(all.contains("【Sample exchange】"), "群聊触发消息应含段 2F few-shot");
        assertTrue(all.contains("—— POST_HISTORY_GUARD ——"), "群聊触发消息应含段 3I 行为护栏（Post-History 位）");
        assertTrue(all.contains("Speak as 玄铁 in the first person"), "段 3I 护栏文本应注入");
    }

    @Test
    void groupHistoryKeepsOnlyCurrentSpeakerOnAssistantRole() {
        stubGroupRound(List.of(gmember(1L, "special", 3L, "玄铁"), gmember(2L, "special", 4L, "钱串子")),
                "{\"memberIndex\":1,\"desire\":5,\"reason\":\"接话\"}", "我也这么想。");
        ActorMessage own = speakerMessage(3L, "玄铁", "我先说一句。");
        own.setId(96L);
        ActorMessage other = speakerMessage(4L, "钱串子", "我接着说一句。");
        other.setId(97L);
        stubGroupHistory(own, other);
        ActorCharacter otherCharacter = character();
        otherCharacter.setId(4L);
        otherCharacter.setName("钱串子");
        when(characterRepository.findById(4L)).thenReturn(Optional.of(otherCharacter));

        service.runAutonomousGroupRound(gconv(), 1L, new AtomicBoolean(true));

        ArgumentCaptor<AiChatRequest> captor = ArgumentCaptor.forClass(AiChatRequest.class);
        verify(aiChatGateway, atLeastOnce()).chatCompletion(anyLong(), anyLong(), any(), captor.capture());
        AiChatRequest reply = captor.getAllValues().stream()
                .filter(r -> r.messages() != null && r.messages().stream()
                        .anyMatch(m -> m.content() != null
                                && m.content().contains("DO NOT OUTPUT ANYTHING OTHER THAN VALID JSON")))
                .findFirst().orElse(null);
        assertNotNull(reply);

        AiChatRequest.ChatMessage ownHistory = reply.messages().stream()
                .filter(m -> "assistant".equals(m.role()) && m.content().contains("我先说一句。"))
                .findFirst().orElse(null);
        assertNotNull(ownHistory, "当前说话人的历史必须仍是 assistant");
        assertEquals("我先说一句。", ownHistory.content(), "自己的历史不应再带姓名前缀");
        assertFalse(reply.messages().stream()
                .filter(m -> "assistant".equals(m.role()))
                .anyMatch(m -> m.content().contains("钱串子")), "其他角色不得进入 assistant 历史");
        assertTrue(reply.messages().stream()
                .anyMatch(m -> "user".equals(m.role())
                        && "钱串子：我接着说一句。".equals(m.content())),
                "其他角色的历史应以带说话人前缀的 user 上下文出现");
    }

    @Test
    void groupReplyRemovesCatchphraseMetadataFromCardAndDynamicContext() {
        stubGroupRound(List.of(gmember(1L, "special", 3L, "玄铁"), gmember(2L, "special", 4L, "钱串子")),
                "{\"memberIndex\":1,\"desire\":5,\"reason\":\"接话\"}", "我也这么想。");
        stubGroupHistory(speakerMessage(4L, "钱串子", "集市今天散得早。"));
        when(conversationContextService.buildContext(eq(1L), eq(100L), eq(3L), anyString()))
                .thenReturn("人物知识卡：语气基调：利落。 口头禅：旧话甲、旧话乙。"
                        + " 用词习惯：从不用文言词,偶尔冒一句父亲的口头禅'旧话丙'; 不说脏话。");
        when(roleplayContextService.resolveCharacterPrompt(eq(100L), eq("special"), eq(3L), anyLong(), anyList()))
                .thenReturn("你是玄铁。\n口头禅：旧话丁\n[Catchphrase] Occasional catchphrase: \"新话\"");

        service.runAutonomousGroupRound(gconv(), 1L, new AtomicBoolean(true));

        ArgumentCaptor<AiChatRequest> captor = ArgumentCaptor.forClass(AiChatRequest.class);
        verify(aiChatGateway, atLeastOnce()).chatCompletion(anyLong(), anyLong(), any(), captor.capture());
        AiChatRequest reply = captor.getAllValues().stream()
                .filter(r -> r.messages() != null && r.messages().stream()
                        .anyMatch(m -> m.content() != null
                                && m.content().contains("DO NOT OUTPUT ANYTHING OTHER THAN VALID JSON")))
                .findFirst().orElse(null);
        assertNotNull(reply);
        String all = reply.messages().stream().map(m -> m.content() == null ? "" : m.content())
                .collect(Collectors.joining("\n"));

        assertFalse(all.contains("口头禅"), "最终请求不得残留中文口头禅元信息");
        assertEquals(1, all.split("\\[Catchphrase\\]", -1).length - 1, "每名角色只保留一个配额标记");
        assertTrue(all.contains("\"新话\""), "配额保留选中的口头禅");
        assertTrue(all.contains("不说脏话"), "非口头禅的口吻信息应保留");
    }

    /**
 * Layer C of the speaking willingness fix, which is the core of it: in an opening round, where the scene
     * has no substantive speech yet, somebody must start even when the model gives desire=2, below the threshold of 3.
     * Otherwise the whole scene dies stillborn with zero messages, which is the direct mechanism behind the long runs and
     * smoke tests where four of six event response scenes produced zero or one message.
     */
    @Test
    void autonomousKickoffRoundStillGetsFirstSpeaker() {
        stubGroupRound(List.of(gmember(1L, "special", 3L, "玄铁"), gmember(2L, "special", 4L, "钱串子")),
                "{\"memberIndex\":1,\"desire\":2,\"reason\":\"还没什么想说的\"}", "这天色看着要变，怕是要落雨。");
        // An opening round: the conversation is empty, which is the stubGroupRound default, so there is no substantive
        // speech.

        int replies = service.runAutonomousGroupRound(gconv(), 1L, new AtomicBoolean(true));

        assertTrue(replies >= 1, "开场轮必须有人起头（desire 仅排序，不作开门闸门）");
        verify(messageRepository, atLeastOnce()).save(argThat((ActorMessage m) ->
                "done".equals(m.getStatus()) && m.getCharacterId() != null && m.getCharacterId() == 3L));
    }

    /**
 * Layer A of the speaking willingness fix: the scene background, meaning the reason this conversation was
     * triggered, must be injected into the speaker selection evaluation, because previously the opening round had an
     * empty context and the model had nothing to go on, so it could only answer that nobody wanted to answer.
     */
    @Test
    void autonomousRoundPassesChatBackgroundToOrchestrator() {
        stubGroupRound(List.of(gmember(1L, "special", 3L, "玄铁"), gmember(2L, "special", 4L, "钱串子")),
                "{\"memberIndex\":1,\"desire\":4,\"reason\":\"有事可议\"}", null);

        service.runAutonomousGroupRound(gconv(), 1L, new AtomicBoolean(true),
                "世界事件后的自发回应——村口老槐树被雷劈了（此刻在城东茶馆）");

        // The scene background must be injected into the speaker selection evaluation; since 2026-10 an empty reply
        // triggers skip and reselect, so the evaluation may run several times and atLeastOnce is used.
        verify(promptService, atLeastOnce()).groupOrchestrator(anyLong(), anyLong(), anyString(), anyString(),
                argThat((String bg) -> bg != null && bg.contains("村口老槐树被雷劈了")));
    }

    /**
 * The second gate of layer C in the speaking willingness fix: in an opening round the N3 social
     * willingness gate refusing for everyone must not kill the scene either, so the candidates are kept and the most
     * relevant member starts, while a non-opening round keeps the natural close semantics.
     */
    @Test
    void autonomousKickoffRoundSurvivesAllUnwillingGate() {
        stubGroupRound(List.of(gmember(1L, "special", 3L, "玄铁"), gmember(2L, "special", 4L, "钱串子")),
                "{\"memberIndex\":1,\"desire\":2,\"reason\":\"大家都不想说话\"}", "既然都闷着，我先开个口。");
        stubAllUnwilling();
        // An opening round: the conversation is empty.

        int replies = service.runAutonomousGroupRound(gconv(), 1L, new AtomicBoolean(true));

        assertTrue(replies >= 1, "开场轮全员不愿接话也必须有人起头");
    }

    /**
     * The non-opening counterpart: the scene already has speech and the social willingness gate refuses for everyone, so
     * the round closes naturally with zero messages and the semantics are unchanged.
     */
    @Test
    void nonKickoffRoundEndsWhenAllUnwilling() {
        stubGroupRound(List.of(gmember(1L, "special", 3L, "玄铁"), gmember(2L, "special", 4L, "钱串子")),
                "{\"memberIndex\":1,\"desire\":5,\"reason\":\"想接话\"}", null);
        stubGroupHistory(speakerMessage(4L, "钱串子", "我先说一句。"));
        stubAllUnwilling();

        int replies = service.runAutonomousGroupRound(gconv(), 1L, new AtomicBoolean(true));

        assertEquals(0, replies, "非开场轮全员不愿接话 → 自然收束");
    }

    /**
 * The boundary of layer C in the speaking willingness fix, where event routing reaches an internal NPC
     * group: when the conversation holds only one world event message of type=event, the situation injected by event
     * routing, and nobody has spoken, the round still counts as an opening one and somebody must start. Otherwise the old
     * problem returns, where the event is injected, nobody answers and the round closes with zero messages.
     */
    @Test
    void eventContextOnlyConversationStillCountsAsKickoff() {
        stubGroupRound(List.of(gmember(1L, "special", 3L, "玄铁"), gmember(2L, "special", 4L, "钱串子")),
                "{\"memberIndex\":2,\"desire\":1,\"reason\":\"还没想好\"}", "听说村口那棵树被雷劈了？");
        ActorMessage eventMsg = new ActorMessage();
        eventMsg.setId(97L);
        eventMsg.setConversationId(9L);
        eventMsg.setRole("system");
        eventMsg.setType("event");
        eventMsg.setStatus("done");
        eventMsg.setContent("村口老槐树被雷劈了");
        stubGroupHistory(eventMsg);

        int replies = service.runAutonomousGroupRound(gconv(), 1L, new AtomicBoolean(true));

        assertTrue(replies >= 1, "只有事件情境、无人开口 → 仍须保证开场首个发言者");
    }

    /**
 * Layer B of the speaking willingness fix: desire is clamped to the range 1 to 5, because the old wording
     * of the orchestration template said 1 to 10, which did not match the thresholds calibrated on 1 to 5, and the old
     * code let a desire of 9 on a ten-point scale through directly. With the threshold raised above the top of the scale,
     * to 8, a model answer of 9 must be clamped to 5, which stays below 8, so a non-opening round closes as usual.
     */
    @Test
    void desireIsClampedToFivePointScale() {
        ReflectionTestUtils.setField(service, "desireThreshold", 8);
        stubGroupRound(List.of(gmember(1L, "special", 3L, "玄铁"), gmember(2L, "special", 4L, "钱串子")),
                "{\"memberIndex\":1,\"desire\":9,\"reason\":\"按十分制给分\"}", null);
        stubGroupHistory(speakerMessage(4L, "钱串子", "我先说一句。"));

        int replies = service.runAutonomousGroupRound(gconv(), 1L, new AtomicBoolean(true));

        assertEquals(0, replies, "desire=9 收敛为 5 < 阈值 8 → 非开场轮收束");
    }

    /**
     * P0 core fix 2: when the speaker evaluation returns empty output or cannot be parsed, which happens with an
     * unstable local model, a round without a player ends instead of falling into the polling fallback that forces
     * somebody to speak, which was the root cause of the endless loop in the v1 long run; this case locks the regression.
     */
    @Test
    void autonomousRoundEndsOnEvalFailure() {
        stubGroupRound(List.of(gmember(1L, "special", 3L, "玄铁"), gmember(2L, "special", 4L, "钱串子")),
                "不是合法 JSON", null);

        int replies = service.runAutonomousGroupRound(gconv(), 1L, new AtomicBoolean(true));

        assertEquals(0, replies, "评估失败必须结束本轮");
        verify(aiChatGateway, never()).chatCompletionStream(anyLong(), anyLong(), any(), any(AiChatRequest.class), any(), any());
    }

    /**
     * Suppressing asleep or late-night members from scheduling: when the current_activity of a special NPC matches a
     * sleep keyword it is dropped from the speaker candidates, while an awake member speaks normally with one reply.
     */
    @Test
    void autonomousRoundSkipsSleepingMembers() {
        // Member 1, Xuantie, is asleep because current_activity matches resting and going to bed, while member 2, Qian
        // Chuanzi, is awake.
        stubGroupRound(List.of(gmember(1L, "special", 3L, "玄铁"), gmember(2L, "special", 4L, "钱串子")),
                "{\"memberIndex\":1,\"desire\":5,\"reason\":\"精神好\"}", "今晚月色真好");
        // Overrides the general profile stub so that Xuantie is asleep, since the later registration wins.
        when(characterRepository.findById(3L)).thenReturn(Optional.of(characterWithActivity("深夜在驻地歇息就寝")));

        int replies = service.runAutonomousGroupRound(gconv(), 1L, new AtomicBoolean(true));

        // Only the awake Qian Chuanzi remains, at index 1, so there is at least one reply and every reply comes from an
        // awake member, while the sleeping Xuantie, id=3, is never scheduled to speak. The argThat matcher is evaluated
        // at call time so that a second save of the same instance cannot distort the count.
        assertTrue(replies >= 1, "清醒成员应至少发言一次");
        verify(messageRepository, atLeastOnce()).save(argThat((ActorMessage m) ->
                "done".equals(m.getStatus()) && m.getCharacterId() != null && m.getCharacterId() == 4L));
        verify(messageRepository, never()).save(argThat((ActorMessage m) ->
                "done".equals(m.getStatus()) && m.getCharacterId() != null && m.getCharacterId() == 3L));
    }

    /**
     * When everyone is asleep, during the late-night window from 23 to 6 o'clock, the round is skipped outright with no
     * reply and no AI evaluation at all.
     */
    @Test
    void autonomousRoundSkipsWhenAllAsleepInDeepNight() {
        stubGroupRound(List.of(gmember(1L, "special", 3L, "玄铁"), gmember(2L, "special", 4L, "钱串子")),
                null, null);
        // Overrides the daytime stub with the engine position at 23 o'clock, late at night, since the later registration
        // wins.
        when(worldClockService.currentEngineGameHour(100L)).thenReturn(23L);

        int replies = service.runAutonomousGroupRound(gconv(), 1L, new AtomicBoolean(true));

        assertEquals(0, replies, "深夜全员休息，本轮跳过");
        verify(aiChatGateway, never()).chatCompletion(anyLong(), anyLong(), any(), any(AiChatRequest.class));
        verify(aiChatGateway, never()).chatCompletionStream(anyLong(), anyLong(), any(), any(AiChatRequest.class), any(), any());
    }

    /**
     * The real-time duration cap for one round: once generating replies one by one exceeds it, the round ends early,
     * which keeps a long episode from occupying the thread and blocking the world.
     */
    @Test
    void autonomousRoundEndsOnWallClockCap() throws Exception {
        ReflectionTestUtils.setField(service, "roundMaxWallMs", 50L);
        stubGroupRound(List.of(gmember(1L, "special", 3L, "玄铁"), gmember(2L, "special", 4L, "钱串子")),
                "{\"memberIndex\":1,\"desire\":5,\"reason\":\"继续聊\"}", null);
        // O4: the group chat became non-streaming, so the evaluation returns immediately while a reply request, which
        // carries the OUTPUT_FORMAT enforcement sentence, returns after an injected delay of 60 milliseconds.
        Mockito.doAnswer(inv -> {
            AiChatRequest req = inv.getArgument(3);
            boolean replyRequest = req != null && req.messages() != null
                    && req.messages().stream().anyMatch(m -> m.content() != null
                    && m.content().contains("DO NOT OUTPUT ANYTHING OTHER THAN VALID JSON"));
            if (replyRequest) {
                Thread.sleep(60);
                return new AiChatResult("{\"dialogue\":\"再来一句\",\"action\":\"\","
                        + "\"emotion_update\":{\"emotion\":\"平淡\",\"intensity\":1},\"internal_thought\":\"\"}",
                        "test-model", 10, 5, 0, 1L);
            }
            return new AiChatResult("{\"memberIndex\":1,\"desire\":5,\"reason\":\"继续聊\"}",
                    "test-model", 10, 5, 0, 1L);
        }).when(aiChatGateway).chatCompletion(anyLong(), anyLong(), any(), any(AiChatRequest.class));

        int replies = service.runAutonomousGroupRound(gconv(), 1L, new AtomicBoolean(true));

        // With a cap of 50 milliseconds and a first generation taking 60, the second loop already exceeds the cap and
        // wraps up, leaving one reply where five are possible without a cap.
        assertEquals(1, replies);
    }

    /**
     * No-progress detection: two consecutive replies that are nearly word for word identical to the previous one, with a
     * Dice coefficient of at least 0.9, end the round early, which is the mechanism-level guard against the endless loop
     * of word for word repeated generation in the v1 long run.
     */
    @Test
    void autonomousRoundEndsOnNoProgress() {
        stubGroupRound(List.of(gmember(1L, "special", 3L, "玄铁"), gmember(2L, "special", 4L, "钱串子")),
                "{\"memberIndex\":1,\"desire\":5,\"reason\":\"再说一遍\"}", "金叶子换烧刀子，值！");

        int replies = service.runAutonomousGroupRound(gconv(), 1L, new AtomicBoolean(true));

        // The first reply is normal, the second and third repeat it word for word, so two consecutive no-progress replies
        // wrap the round up with three replies in total.
        assertEquals(3, replies);
    }

    /**
     * In a player-triggered group chat a failed speaker evaluation still falls back to polling and picks the first member
     * to keep speaking, because experience comes first and the behaviour is unchanged. This contrasts with the round
     * without a player, which wraps up on evaluation failure, since the P0 fix changed only the round without a player.
     */
    @Test
    void playerRoundFallsBackOnEvalFailure() {
        stubGroupRound(List.of(gmember(1L, "special", 3L, "玄铁"), gmember(2L, "special", 4L, "钱串子")),
                "不是合法 JSON", "客官稍等，这就来");

        service.runGroupRound(Mockito.mock(SseEmitter.class), gconv(), 1L, null, new AtomicBoolean(true));

        // A failed evaluation in a player round should fall back to polling and keep speaking, because experience comes
        // first, and the fallback picks the first member, Xuantie with id=3.
        verify(messageRepository, atLeastOnce()).save(argThat((ActorMessage m) ->
                "done".equals(m.getStatus()) && m.getCharacterId() != null && m.getCharacterId() == 3L));
        verify(messageRepository, never()).save(argThat((ActorMessage m) ->
                "done".equals(m.getStatus()) && m.getCharacterId() != null && m.getCharacterId() == 4L));
    }

    /**
     * Unit test for filterAwakeMembers: during the late-night window everyone is treated as resting, while in the daytime
     * the members are filtered by their state.
     */
    @Test
    void filterAwakeMembersRules() {
        com.holzyn.actor.shared.dto.dialogue.ConversationMemberView special = gmember(1L, "special", 3L, "玄铁");
        com.holzyn.actor.shared.dto.dialogue.ConversationMemberView crowd = gmember(2L, "common", 10L, "摊贩甲");
        List<com.holzyn.actor.shared.dto.dialogue.ConversationMemberView> members = List.of(special, crowd);

        // Late at night at 23 o'clock, everyone is resting.
        assertTrue(service.filterAwakeMembers(100L, members, 23L).isEmpty());
        // At the late-night boundary, exactly 6 o'clock, daylight lifts the restriction.
        assertFalse(service.filterAwakeMembers(100L, members, 6L).isEmpty());
        // Daytime at 12 o'clock with no state row, or a profile that cannot be found, means everyone is awake.
        assertEquals(2, service.filterAwakeMembers(100L, members, 12L).size());

        // Daytime with the routine runtime state of an ordinary NPC set to rest in actor_state.activity_state, so the
        // member is dropped.
        when(stateRepository.findByProjectIdAndNpcRef(100L, "npc:10"))
                .thenReturn(Optional.of(npcRest("rest")));
        List<com.holzyn.actor.shared.dto.dialogue.ConversationMemberView> awake =
                service.filterAwakeMembers(100L, members, 12L);
        assertEquals(1, awake.size(), "state=rest 的普通 NPC 应被剔除");
        assertEquals("special", awake.get(0).memberType());

        // Daytime with the resting activity of a special NPC, so the member is dropped, and since the ordinary NPCs are
        // also at rest, everyone is asleep and the list is empty.
        when(characterRepository.findById(3L)).thenReturn(Optional.of(characterWithActivity("在驻地歇息就寝")));
        assertTrue(service.filterAwakeMembers(100L, members, 12L).isEmpty(), "入睡特殊 NPC 应被剔除");

        // G1a compatibility: the historical member_type value crowd is normalised by NpcRefs.normalizeType and then
        // behaves the same way.
        com.holzyn.actor.shared.dto.dialogue.ConversationMemberView legacy = gmember(3L, "crowd", 10L, "摊贩甲");
        List<com.holzyn.actor.shared.dto.dialogue.ConversationMemberView> legacyAwake =
                service.filterAwakeMembers(100L, List.of(legacy), 12L);
        assertTrue(legacyAwake.isEmpty(), "历史 member_type=crowd 仍按普通型剔除");
    }

    /** The ordinary NPC state row fixture; under G1a the only home of the routine runtime state is actor_state. */
    private ActorNpcState npcRest(String state) {
        ActorNpcState st = new ActorNpcState();
        st.setProjectId(100L);
        st.setNpcRef("npc:10");
        st.setNpcType("common");
        st.setActivityState(state);
        return st;
    }

    // ==================== Making the memory retrieval query real (2026-10, the fix for memory_tier always querying nothing) ====================

    /**
     * The one-to-one boundary: when the history holds only finished character messages and no user message, the memory
     * retrieval query takes the last substantive message. The old implementation accepted only role=user, so the query
     * was necessarily null here, memory_tier always read as having no explicit query and L2 relevance stayed at 0.
     */
    @Test
    void buildReplyMessagesUsesLastSubstantiveTextAsMemoryQuery() {
        com.holzyn.actor.shared.dto.dialogue.ConversationView conv = convView(201L, 100L, null);
        when(memberRepository.findActiveByConversationId(201L))
                .thenReturn(List.of(memberRow(1L, "special", 3L, null)));
        when(roleplayContextService.resolveCharacterPrompt(100L, "special", 3L)).thenReturn("你是玄铁。");
        when(worldClockService.currentGameHour(100L)).thenReturn(100L);
        when(worldClockService.gameTimeTextOf(100L, 100L)).thenReturn("第三日午时");
        when(conversationContextService.buildContext(anyLong(), anyLong(), any(), anyString())).thenReturn("");
        when(conversationContextService.buildContext(anyLong(), anyLong(), any(), anyString(), any())).thenReturn("");
        when(agentMemoryService.conversationSummaryContext(anyLong(), any())).thenReturn("");
        // With a streaming placeholder left by an interruption plus a finished message, the query takes the latter.
        when(messageRepository.findByConversationIdOrderByIdAsc(201L)).thenReturn(List.of(
                msg("assistant", "text", "streaming", "（正在输入…）"),
                msg("assistant", "text", "done", "我刚刚聊到收成的事")));
        when(characterRepository.findById(3L)).thenReturn(Optional.of(character()));

        service.buildReplyMessages(conv, 100L, 3L, 1L);

        // The memory retrieval query is the last substantive message, skipping streaming placeholders, since an assistant
        // message also counts as substantive.
        // with recentTexts present the five-argument overload is used, whose fifth argument lists the recent texts to
        // exclude.
        verify(conversationContextService).buildContext(eq(1L), eq(100L), eq(3L),
                eq("我刚刚聊到收成的事"), any());
    }

    /**
     * In autonomous NPC to NPC group chat without a player the history holds no user message, only assistant and system
     * ones, so the memory retrieval query falls back to the scene background, which reads as a spontaneous response after
     * a world event and is never empty. This fixes the defect where autonomous chat, the main workload of the long runs,
     * always queried memory_tier with an empty query.
     */
    @Test
    void autonomousGroupChatUsesChatBackgroundAsMemoryQueryWhenNoSubstantiveHistory() {
        stubGroupRound(List.of(gmember(1L, "special", 3L, "玄铁"), gmember(2L, "special", 4L, "钱串子")),
                "{\"memberIndex\":1,\"desire\":4,\"reason\":\"有事可议\"}", "听说了，正要去看看。");
        String background = "世界事件后的自发回应——村口老槐树被雷劈了（此刻在城东茶馆）";

        service.runAutonomousGroupRound(gconv(), 1L, new AtomicBoolean(true), background);

        // The pure NPC group chat history holds no user message, so the memory retrieval query of the speaker falls back
        // to the scene background, which is never empty.
        // the retrieval query goes through PromptContextPort to the four-argument overload of
        // ConversationContextService.buildContext.
        verify(conversationContextService, atLeastOnce())
                .buildContext(eq(1L), eq(100L), eq(3L), eq(background));
    }

    // ==================== 2026-10 long-run fixes for group chat quality: failure must not truncate, and no self-monologue ====================

    /**
     * One failed reply generation, whether because the model returned nothing or the output could not be parsed, must not
     * truncate the whole round: a round without a player skips that speaker and moves to the next step, and the failed
     * placeholder message is deleted instead of remaining as a failed or null message holding only a character name and
     * no content. This fixes the long-run defect where one occasional empty AI reply ended the conversation after one to
     * three messages.
     */
    @Test
    void autonomousRoundSkipsFailedReplyAndContinues() {
        stubGroupRound(List.of(gmember(1L, "special", 3L, "玄铁"), gmember(2L, "special", 4L, "钱串子")),
                "{\"memberIndex\":1,\"desire\":5,\"reason\":\"先说\"}", "钱串子接上话。");
        // Overrides the general stub: the first reply generation returns non-JSON, which is a parse failure and an empty
        // reply, so the placeholder must be cleaned up, while later ones succeed. Speaker evaluation picks Xuantie at 1
        // first, then Qian Chuanzi at 2 after the reselection, and then nobody wants to answer and the round closes.
        AtomicInteger replyCall = new AtomicInteger(0);
        AtomicInteger decideCall = new AtomicInteger(0);
        when(aiChatGateway.chatCompletion(anyLong(), anyLong(), any(), any(AiChatRequest.class)))
                .thenAnswer(inv -> {
                    AiChatRequest req = inv.getArgument(3);
                    boolean replyRequest = req != null && req.messages() != null
                            && req.messages().stream().anyMatch(m -> m.content() != null
                            && m.content().contains("DO NOT OUTPUT ANYTHING OTHER THAN VALID JSON"));
                    if (replyRequest) {
                        int n = replyCall.incrementAndGet();
                        if (n == 1) {
                            return new AiChatResult("不是JSON", "test-model", 10, 5, 0, 1L);
                        }
                        return new AiChatResult("{\"dialogue\":\"钱串子接上话。\",\"action\":\"\","
                                + "\"emotion_update\":{\"emotion\":\"平淡\",\"intensity\":1},\"internal_thought\":\"\"}",
                                "test-model", 10, 5, 0, 1L);
                    }
                    int d = decideCall.incrementAndGet();
                    if (d == 1) {
                        return new AiChatResult("{\"memberIndex\":1,\"desire\":5,\"reason\":\"先说\"}",
                                "test-model", 10, 5, 0, 1L);
                    }
                    if (d == 2) {
                        return new AiChatResult("{\"memberIndex\":1,\"desire\":5,\"reason\":\"失败后改选\"}",
                                "test-model", 10, 5, 0, 1L);
                    }
                    return new AiChatResult("{\"memberIndex\":2,\"desire\":1,\"reason\":\"说完了\"}",
                            "test-model", 10, 5, 0, 1L);
                });

        int replies = service.runAutonomousGroupRound(gconv(), 1L, new AtomicBoolean(true));

        // The first reply fails, so the round skips ahead and at least Qian Chuanzi at 4 speaks successfully once, which
        // means the round was not truncated.
        assertTrue(replies >= 1, "一条失败回复不得截断整轮，应继续由其他成员发言");
        verify(messageRepository, atLeastOnce()).save(argThat((ActorMessage m) ->
                "done".equals(m.getStatus()) && m.getCharacterId() != null && m.getCharacterId() == 4L));
        // The failed placeholder is cleaned up by deletion instead of being saved as an empty failed or null message,
        // which was the root cause of the front end showing only a character name.
        verify(messageRepository, atLeastOnce()).delete(any(ActorMessage.class));
        verify(messageRepository, never()).save(argThat((ActorMessage m) ->
                "failed".equals(m.getStatus()) && m.getCharacterId() != null && m.getCharacterId() == 3L));
    }

    /**
     * Preventing self-monologue, a 2026-10 long-run fix: when the AI evaluation picks the member who spoke last again,
     * the evaluation is repeated once with a scheduling note asking to avoid that member, so somebody else is chosen and
     * the same person no longer speaks twice in a row.
     */
    @Test
    void autonomousRoundAvoidsConsecutiveSameSpeaker() {
        stubGroupRound(List.of(
                        gmember(1L, "special", 3L, "玄铁"),
                        gmember(2L, "special", 4L, "钱串子"),
                        gmember(3L, "special", 5L, "王五")),
                "{\"memberIndex\":1,\"desire\":5,\"reason\":\"继续\"}", "王五接话。");
        // The scene already had Xuantie at 3 speak, so it is a non-opening round and scheduling should avoid Xuantie
        // speaking again.
        stubGroupHistory(speakerMessage(3L, "玄铁", "我先说一句。"));
        AtomicInteger decideCall = new AtomicInteger(0);
        when(aiChatGateway.chatCompletion(anyLong(), anyLong(), any(), any(AiChatRequest.class)))
                .thenAnswer(inv -> {
                    AiChatRequest req = inv.getArgument(3);
                    boolean replyRequest = req != null && req.messages() != null
                            && req.messages().stream().anyMatch(m -> m.content() != null
                            && m.content().contains("DO NOT OUTPUT ANYTHING OTHER THAN VALID JSON"));
                    if (replyRequest) {
                        return new AiChatResult("{\"dialogue\":\"王五接话。\",\"action\":\"\","
                                + "\"emotion_update\":{\"emotion\":\"平淡\",\"intensity\":1},\"internal_thought\":\"\"}",
                                "test-model", 10, 5, 0, 1L);
                    }
                    int d = decideCall.incrementAndGet();
                    if (d == 1) {
                        // The first evaluation still points at the previous speaker Xuantie at 1, which triggers the
                        // avoidance retry.
                        return new AiChatResult("{\"memberIndex\":1,\"desire\":5,\"reason\":\"还接话\"}",
                                "test-model", 10, 5, 0, 1L);
                    }
                    if (d == 2) {
                        return new AiChatResult("{\"memberIndex\":2,\"desire\":5,\"reason\":\"回避后改选\"}",
                                "test-model", 10, 5, 0, 1L);
                    }
                    return new AiChatResult("{\"memberIndex\":2,\"desire\":1,\"reason\":\"说完了\"}",
                            "test-model", 10, 5, 0, 1L);
                });

        int replies = service.runAutonomousGroupRound(gconv(), 1L, new AtomicBoolean(true));

        // The successful speech comes from Qian Chuanzi at 4, avoiding the previous speaker Xuantie at 3, so Xuantie
        // does not speak twice.
        assertTrue(replies >= 1, "上一发言者不应被连续选中发言");
        verify(messageRepository, atLeastOnce()).save(argThat((ActorMessage m) ->
                "done".equals(m.getStatus()) && m.getCharacterId() != null && m.getCharacterId() == 4L));
        verify(messageRepository, never()).save(argThat((ActorMessage m) ->
                "done".equals(m.getStatus()) && m.getCharacterId() != null && m.getCharacterId() == 3L));
        // The avoidance note really reached the speaker evaluation prompt, since the second evaluation carries the
        // scheduling note.
        ArgumentCaptor<AiChatRequest> reqCap = ArgumentCaptor.forClass(AiChatRequest.class);
        verify(aiChatGateway, atLeastOnce()).chatCompletion(anyLong(), anyLong(), any(), reqCap.capture());
        boolean sawAvoidNote = reqCap.getAllValues().stream().anyMatch(r -> r.messages() != null
                && r.messages().stream().anyMatch(m -> m.content() != null
                        && m.content().contains("Scheduling note")));
        assertTrue(sawAvoidNote, "回避重试的评估 prompt 应包含「调度注意」段");
    }

    // ==================== Detecting paraphrased repetition, saying the same thing again in other words ====================

    /**
     * Character coverage: when almost every character of a new sentence already appeared in the old one, the sentence
     * says nothing new.
     *
     * This is the class that remains after word for word repetition was eliminated: the text is not identical, but the
     * pair "Uncle Tian, the bean seedlings have curled up like this" followed by "the seedlings have curled up like
     * this, I am afraid your field is done for" reads to a person as the same character saying the same thing.
     */
    @Test
    void coverageOf_measuresNewInformation() {
        String prev = "田叔，您这豆苗卷成这样，溪水又浅，怕撑不到秋";
        String same = "田叔，您这豆苗卷成这样，溪水又浅了，怕是撑不到秋天";
        String added = "田叔，豆苗卷成这样了，不过镇东新开了眼井，能挑水来浇";

        assertTrue(RoleplayService.coverageOf(same, prev) >= 0.8,
                "换词复述：实字几乎全在旧句里 → 覆盖率应很高: " + RoleplayService.coverageOf(same, prev));
        assertTrue(RoleplayService.coverageOf(added, prev) < 0.8,
                "补充了新信息（镇东/井/挑水）→ 覆盖率应明显下降: " + RoleplayService.coverageOf(added, prev));
        assertEquals(0d, RoleplayService.coverageOf("", prev), "空句不判");
        assertEquals(0d, RoleplayService.coverageOf(same, ""), "无旧句不判");
        assertEquals(0d, RoleplayService.coverageOf("，。！", prev), "纯标点没有实字，不判");
    }

    /** A sentence covers itself completely, giving 1.0, which is the boundary where word for word repetition also goes through the coverage branch. */
    @Test
    void coverageOf_identicalLineIsFull() {
        String line = "溪水又浅下去一截，豆苗卷得像晒蔫的草绳";
        assertEquals(1.0d, RoleplayService.coverageOf(line, line), 1e-9);
    }

    // ==================== 跨角色改写搬运（换个人把同一句改几个字再说一遍） ====================

    /**
     * 跨角色「改写搬运」：不是逐字照抄（最长重合不到 12 字），但整句仍是同一句话——
     * 真机实测孙秀兰「腰是旧毛病，推磨推的，歇一歇就好…」，下一位沈伯年接着说
     * 「腰是旧毛病，磨豆腐磨的，歇一歇就好了…」，最长重合只有 9 字，逐字判据整条漏过。
     * 这类台词按「本轮没接话」处理（占位行删除），发言权轮给下一位。
     */
    @Test
    void autonomousRoundSkipsCrossSpeakerParaphraseEcho() {
        stubGroupRound(List.of(
                        gmember(1L, "special", 3L, "孙秀兰"),
                        gmember(2L, "special", 4L, "沈伯年")),
                "{\"memberIndex\":2,\"desire\":5,\"reason\":\"接一句\"}",
                "腰是旧毛病，磨豆腐磨的，歇一歇就好了。倒是渠口那截淤得厉害，春汛一来水漫石坎，怕冲了田埂。");
        // 同场另一位角色刚说过同一件事（换了个说法）
        stubGroupHistory(speakerMessage(3L, "孙秀兰",
                "腰是旧毛病，推磨推的，歇一歇就好。倒是那渠口的淤，春汛一来水漫石坎，怕是要冲了田埂。"));

        int replies = service.runAutonomousGroupRound(gconv(), 1L, new AtomicBoolean(true));

        assertEquals(0, replies, "整句与他人台词高度相似的改写搬运不得落库");
        verify(messageRepository, never()).save(argThat((ActorMessage m) ->
                "done".equals(m.getStatus()) && m.getCharacterId() != null && m.getCharacterId() == 4L));
    }

    // ==================== 语言指纹落到回复任务（句子长短与口吻不能人人一个模子） ====================

    /**
     * 回复任务必须把句子长短与口吻交还给角色自身，而不是人人一个字数区间。
     *
     * <p>任务段原先把长度写死在「十五到五十字」，全场句子被压进同一区间，档案里的句长与口头禅
     * 形同虚设；现在按档案的【语言指纹】说，档案没写的（普通居民）才落到兜底区间。
     * 普通居民的 system prompt 不含语言指纹段，所以这里必须两套口径都写清楚，不能只指向档案。</p>
     */
    @Test
    void groupReplyTaskDefersLengthAndVoiceToPersona() {
        stubGroupRound(List.of(
                        gmember(1L, "special", 3L, "孙秀兰"),
                        gmember(2L, "common", 4L, "沈伯年")),
                "{\"memberIndex\":1,\"desire\":5,\"reason\":\"起个头\"}",
                "渠口那截又淤了，得赶在汛前挑开。");

        service.runAutonomousGroupRound(gconv(), 1L, new AtomicBoolean(true));

        ArgumentCaptor<AiChatRequest> reqCap = ArgumentCaptor.forClass(AiChatRequest.class);
        verify(aiChatGateway, atLeastOnce()).chatCompletion(anyLong(), anyLong(), any(), reqCap.capture());
        String replyTask = reqCap.getAllValues().stream()
                .filter(r -> r.messages() != null)
                .flatMap(r -> r.messages().stream())
                .map(m -> m.content() == null ? "" : m.content())
                .filter(c -> c.contains("[Voice]"))
                .findFirst()
                .orElse("");
        assertTrue(replyTask.contains("voice fingerprint"), "句子长短应优先照档案里的语言指纹");
        assertTrue(replyTask.contains("one or two sentences (fifteen to forty characters)"),
                "普通居民没有语言指纹段，必须给兜底区间");
        assertTrue(replyTask.contains("verbal tic"), "口吻段应约束口头禅使用频率");
        assertTrue(replyTask.contains("do not copy anyone else's tone"), "口吻段应禁止互相模仿腔调");
        assertFalse(replyTask.contains("十五到五十字"), "不得再用固定字数区间压平所有人的句子");
    }

    // ==================== Stop: a stopped turn is not a failed turn ====================

    /**
     * A stop while the round is still picking a speaker ends the round before anyone writes.
     *
     * <p>The loop used to depend on the caller's flag only, and the player path wired that flag to the SSE
     * connection - so the round could not be stopped at all while the page was open, and a page switch
     * aborted it as a failure instead. The stop now reaches the loop through its own ticket, which this
     * case pins by asking for the stop from inside the speaker evaluation.</p>
     */
    @Test
    void stopDuringSchedulingEndsTheRoundBeforeAnyReply() {
        stubGroupRound(List.of(gmember(1L, "special", 3L, "玄铁"), gmember(2L, "special", 4L, "钱串子")),
                "{\"memberIndex\":1,\"desire\":5,\"reason\":\"想聊\"}", "今晚的月色真不错。");
        ConversationGenerationRegistry registry = new ConversationGenerationRegistry();
        ReflectionTestUtils.setField(service, "generationRegistry", registry);
        Mockito.doAnswer(inv -> {
            // The stop lands while the speaker is being chosen, so the reply must never start
            registry.requestStop(9L);
            return new AiChatResult("{\"memberIndex\":1,\"desire\":5,\"reason\":\"想聊\"}", "test-model", 10, 5, 0, 1L);
        }).when(aiChatGateway).chatCompletion(anyLong(), anyLong(), any(), any(AiChatRequest.class));

        int replies = service.runAutonomousGroupRound(gconv(), 1L, new AtomicBoolean(true));

        assertEquals(0, replies, "停止后本轮不得再写任何回复");
        verify(aiChatGateway, never()).chatCompletionStream(anyLong(), anyLong(), any(), any(AiChatRequest.class),
                any(), any());
    }

    /**
     * Stopping a conversation with nothing running still settles the placeholder rows a restart left behind.
     *
     * <p>That is the only way out of a bubble stuck on "正在输入" after a crash: the row is honest about
     * what happened instead of pretending a turn is still on its way.</p>
     */
    @Test
    void stopSweepsStaleStreamingRowsWhenNothingIsRunning() {
        when(conversationRepository.findById(9L)).thenReturn(Optional.of(conversationRow(9L, 1L, "single")));
        ActorMessage stale = new ActorMessage();
        stale.setId(98L);
        stale.setConversationId(9L);
        stale.setCharacterId(3L);
        stale.setRole("assistant");
        stale.setType("text");
        stale.setStatus("streaming");
        stale.setContent("话说到一半");
        messageStore.put(98L, stale);
        groupHistory = List.of(stale);
        when(messageRepository.findByConversationIdOrderByIdAsc(9L)).thenAnswer(inv -> groupHistory);

        Map<String, Object> out = service.stopGeneration(9L, 1L);

        assertEquals(false, out.get("stopped"), "没有在跑的生成时 stopped 必须是 false");
        assertEquals(1, out.get("recovered"), "残留的占位行必须被结算");
        assertEquals("stopped", stale.getStatus(), "残留行应标为 stopped，而不是 failed");
        assertEquals("话说到一半", stale.getContent(), "已生成的片段必须保留");
    }
}
