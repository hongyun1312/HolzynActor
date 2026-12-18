package com.holzyn.actor.domain.agent.memory;

import com.holzyn.actor.shared.dto.ai.AiChatRequest;
import com.holzyn.actor.shared.dto.ai.AiChatResult;
import com.holzyn.actor.ai.spring.AiSpringChatGateway;
import com.holzyn.actor.domain.npc.profile.entity.ActorCharacter;
import com.holzyn.actor.domain.npc.profile.repository.ActorCharacterRepository;
import com.holzyn.actor.domain.dialogue.entity.ActorConversation;
import com.holzyn.actor.domain.dialogue.entity.ActorConversationMember;
import com.holzyn.actor.domain.dialogue.entity.ActorMessage;
import com.holzyn.actor.domain.dialogue.repository.ActorConversationMemberRepository;
import com.holzyn.actor.domain.dialogue.repository.ActorMessageRepository;
import com.holzyn.actor.domain.conversation.service.ConversationService;
import com.holzyn.actor.domain.memory.common.ActorMemoryTypes;
import com.holzyn.actor.domain.memory.service.AgentMemoryService;
import com.holzyn.actor.domain.memory.entity.ActorMemory;
import com.holzyn.actor.domain.memory.repository.ActorMemoryRepository;
import com.holzyn.actor.domain.memory.service.MemoryWorkingService;
import com.holzyn.actor.shared.port.PromptCatalog;
import com.holzyn.actor.domain.usage.service.UsageLogService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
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
 * Unit tests for the double buffering orchestration of memory, where an L1 draft is consolidated at the end of a
 * conversation into L2, in the same package domain/agent/memory.
 *
 * It verifies that per-round extraction writes a draft to L1 without dropping facts straight into L2, that
 * consolidation at the end of a conversation calls the L1 consolidation and writes a forced summary straight to L2 with
 * source=dialog and subtype=summary, and that the behaviour of writing a summary straight to L2 at a fixed interval is
 * preserved.
 *
 * The design reference is section 5.2, 5.3 and 6.2 of the design document V1.0 for the layered memory refactor covering
 * L1, L2, L3 and archiving.
 */
class AgentMemoryConsolidationTest {

    private ActorMemoryRepository memoryRepository;
    private ActorMessageRepository messageRepository;
    private ActorConversationMemberRepository memberRepository;
    private ActorCharacterRepository characterRepository;
    private com.holzyn.actor.domain.dialogue.repository.ActorConversationRepository conversationRepository;
    private PromptCatalog promptTemplateService;
    private com.holzyn.actor.shared.port.AiGateway aiChatGateway;
    private com.holzyn.actor.shared.port.UsageMeter usageLogService;
    private MemoryWorkingService workingService;
    private AgentMemoryService service;

    @BeforeEach
    void setUp() {
        memoryRepository = Mockito.mock(ActorMemoryRepository.class);
        messageRepository = Mockito.mock(ActorMessageRepository.class);
        memberRepository = Mockito.mock(ActorConversationMemberRepository.class);
        characterRepository = Mockito.mock(ActorCharacterRepository.class);
        conversationRepository = Mockito.mock(
                com.holzyn.actor.domain.dialogue.repository.ActorConversationRepository.class);
        promptTemplateService = Mockito.mock(PromptCatalog.class);
        aiChatGateway = Mockito.mock(com.holzyn.actor.shared.port.AiGateway.class);
        usageLogService = Mockito.mock(com.holzyn.actor.shared.port.UsageMeter.class);
        workingService = Mockito.mock(MemoryWorkingService.class);
        service = new AgentMemoryService(memoryRepository);
        // the three conversation repositories and ConversationService collapsed into ConversationPort, and the
        // character read side into CharacterQueryPort.
        ReflectionTestUtils.setField(service, "conversationPort",
                com.holzyn.actor.testsupport.ViewFixtures.conversationPort(
                        conversationRepository, messageRepository, memberRepository));
        ReflectionTestUtils.setField(service, "characterRepository",
                com.holzyn.actor.testsupport.ViewFixtures.queryPort(characterRepository, null));
        ReflectionTestUtils.setField(service, "npcRepository",
                com.holzyn.actor.testsupport.ViewFixtures.queryPort(characterRepository, null));
        ReflectionTestUtils.setField(service, "promptTemplateService", promptTemplateService);
        ReflectionTestUtils.setField(service, "aiChatGateway", aiChatGateway);
        ReflectionTestUtils.setField(service, "usageLogService", usageLogService);
        ReflectionTestUtils.setField(service, "workingService", workingService);
        ReflectionTestUtils.setField(service, "memoryEnabled", true);
        ReflectionTestUtils.setField(service, "topK", 8);
        ReflectionTestUtils.setField(service, "projectTopK", 4);
        ReflectionTestUtils.setField(service, "summaryInterval", 10);
        ReflectionTestUtils.setField(service, "gateEnabled", true);
        ReflectionTestUtils.setField(service, "greetingMaxLen", 20);
        ReflectionTestUtils.setField(service, "groupGreetingMaxLen", 8);
        when(memoryRepository.save(any(ActorMemory.class))).thenAnswer(inv -> inv.getArgument(0));
        when(promptTemplateService.render(anyLong(), anyLong(), anyString(), any())).thenReturn("prompt");
        com.holzyn.actor.testsupport.PortStubs.fill(service);
    }

    private ActorConversation conv(long id, String mode) {
        ActorConversation c = new ActorConversation();
        c.setId(id);
        c.setProjectId(100L);
        c.setUserId(1L);
        c.setMode(mode);
        return c;
    }

    private ActorMessage msg(String role, String type, String status, Long characterId, String content) {
        ActorMessage m = new ActorMessage();
        m.setRole(role);
        m.setType(type);
        m.setStatus(status);
        m.setCharacterId(characterId);
        m.setContent(content);
        return m;
    }

    private void stubSingleChat(long convId, List<ActorMessage> history) {
        ActorConversation c = conv(convId, "single");
        when(conversationRepository.findById(convId)).thenReturn(Optional.of(c));
        when(messageRepository.findByConversationIdOrderByIdAsc(convId)).thenReturn(history);
        ActorConversationMember member = new ActorConversationMember();
        member.setCharacterId(3L);
        member.setMemberType("special");
        when(memberRepository.findActiveByConversationId(convId)).thenReturn(List.of(member));
        ActorCharacter ch = new ActorCharacter();
        ch.setId(3L);
        ch.setName("玄铁");
        when(characterRepository.findById(3L)).thenReturn(Optional.of(ch));
    }

    /**
 * Per-round extraction, which is the triple mechanism of the memory refactor: the AI extracts a fact 
     * importance 4, and it goes straight to L2 as semantic instead of landing in a draft first, per section 3.2 of the
     * design. Only importance 2 uses the L1 draft double buffer; see the case
     * AgentMemoryTripleMechanismTest.importanceTwoGoesToDraft.
     */
    @Test
    void extractAfterRoundDirectsHighImportanceToL2() {
        stubSingleChat(9L, List.of(
                msg("user", "text", "done", null, "我们在找隐居云雾山的玄铁师傅"),
                msg("assistant", "text", "done", 3L, "玄铁师傅隐居云雾山多年，是位老铁匠")));
        when(memoryRepository.findByProjectIdAndCharacterIdAndTypeInAndDeletedOrderByCreatedAtDesc(
                eq(100L), eq(3L), anyList(), eq(0))).thenReturn(List.of());
        // The AI extraction returns one fact with importance 4; in the contract it has kind=fact, and 3 or more
        // goes straight to L2.
        when(aiChatGateway.chatCompletion(anyLong(), anyLong(), any(), any(AiChatRequest.class)))
                .thenReturn(new AiChatResult(
                        "[{\"kind\":\"fact\",\"content\":\"玄铁是隐居云雾山的铁匠\",\"importance\":4}]",
                        "test-model", 100, 50, 150, 1L));

        service.extractAfterRound(9L, 1L, false);

        // Importance 4 goes straight to L2 as semantic and no L1 draft is written.
        verify(memoryRepository).save(Mockito.argThat(m ->
                "semantic".equals(m.getType())
                        && "玄铁是隐居云雾山的铁匠".equals(m.getContent())
                        && !ActorMemoryTypes.isSummary(m.getType(), m.getContextJson())));
        verify(workingService, never()).writeDraft(anyLong(), anyString(), anyString(), anyString(), any());
    }

    /**
     * Consolidation at the end of a conversation with forceSummary: first it calls the L1 consolidation, which reviews
     * and promotes the drafts, and then it writes the forced conversation summary straight to L2 with type=semantic and
     * context_json subtype=summary, using the existing dialog summary path for the source.
     */
    @Test
    void consolidateByConversationForcesSummaryToL2() {
        stubSingleChat(9L, List.of(
                msg("user", "text", "done", null, "玄铁师傅，久仰大名"),
                msg("assistant", "text", "done", 3L, "不必多礼，我确实隐居在云雾山")));
        // The summary AI returns a content field.
        when(aiChatGateway.chatCompletion(anyLong(), anyLong(), any(), any(AiChatRequest.class)))
                .thenReturn(new AiChatResult(
                        "{\"content\":\"与玄铁师傅交谈，得知他隐居云雾山多年\"}",
                        "test-model", 100, 50, 150, 1L));

        service.consolidateByConversation(9L, 1L, true);

        // The L1 consolidation is called, and the draft promotion happens inside MemoryWorkingService.
        verify(workingService).consolidateSession("9");
        // The forced summary is written straight to L2 with subtype=summary.
        ArgumentCaptor<ActorMemory> cap = ArgumentCaptor.forClass(ActorMemory.class);
        verify(memoryRepository).save(cap.capture());
        ActorMemory summary = cap.getValue();
        assertEquals("semantic", summary.getType());
        assertTrue(ActorMemoryTypes.isSummary(summary.getType(), summary.getContextJson()),
                "会话摘要应带 context_json subtype=summary");
        assertEquals(Long.valueOf(3L), summary.getCharacterId(), "特殊角色摘要按 character_id 双轨写");
        assertEquals("与玄铁师傅交谈，得知他隐居云雾山多年", summary.getContent());
        assertNotNull(summary.getImportance());
    }

    /**
     * Consolidation at the end of a conversation with forceSummary=false, which is the archival wrap-up case: only L1
     * is consolidated and no forced summary is generated.
     */
    @Test
    void consolidateByConversationWithoutSummary() {
        stubSingleChat(9L, List.of(
                msg("user", "text", "done", null, "在集市上见到石鳞在叫卖")));

        service.consolidateByConversation(9L, 1L, false);

        verify(workingService).consolidateSession("9");
        verify(memoryRepository, never()).save(any(ActorMemory.class));
    }

    /**
     * Batch 4 alignment of the memory and reflection chain with segment 2F: the conversation summary request,
     * identified as memory_summarize, is prefixed with memoryChainContext made of segment 1A worldview, segment 1C
     * character card, segment 2D world dynamics and segment 2E state.
     */
    @Test
    void consolidateByConversationPrependsMemoryChainContextToSummary() {
        stubSingleChat(9L, List.of(
                msg("user", "text", "done", null, "玄铁师傅，久仰大名"),
                msg("assistant", "text", "done", 3L, "不必多礼，我确实隐居在云雾山")));
        com.holzyn.actor.domain.agent.context.AiContextInjector injector =
                Mockito.mock(com.holzyn.actor.domain.agent.context.AiContextInjector.class);
        when(injector.memoryChainContext(eq(100L), eq("npc:3"), any()))
                .thenReturn("【World setting】\n青禾村四面环山。\n\n【Who you are】\n姓名：玄铁\n\n"
                        + "【World now】\n世界历 0420-05-15 06时00分 · 夏季\n\n【Current state】\n- 需求：饥饿 68/100（略饿）");
        ReflectionTestUtils.setField(service, "agentContextProvider",
                com.holzyn.actor.testsupport.ViewFixtures.provider(
                        com.holzyn.actor.testsupport.ViewFixtures.contextPort(injector)));
        // The summary AI returns a content field.
        when(aiChatGateway.chatCompletion(anyLong(), anyLong(), any(), any(AiChatRequest.class)))
                .thenReturn(new AiChatResult(
                        "{\"content\":\"与玄铁师傅交谈，得知他隐居云雾山多年\"}",
                        "test-model", 100, 50, 150, 1L));

        service.consolidateByConversation(9L, 1L, true);

        // Capture the real request: the user message must be prefixed with the memory chain segments, that is segment
        // 1A worldview, segment 1C character card, segment 2D world dynamics and segment 2E state.
        org.mockito.ArgumentCaptor<AiChatRequest> reqCaptor =
                org.mockito.ArgumentCaptor.forClass(AiChatRequest.class);
        verify(aiChatGateway).chatCompletion(anyLong(), anyLong(), any(), reqCaptor.capture());
        String user = reqCaptor.getValue().messages().get(1).content();
        assertTrue(user.contains("【World setting】"), "应含段1A世界观: " + user);
        assertTrue(user.contains("【Who you are】"), "应含段1C角色卡: " + user);
        assertTrue(user.contains("【World now】"), "应含段2D世界动态: " + user);
        assertTrue(user.contains("【Current state】"), "应含段2E当前状态: " + user);
        assertTrue(user.contains("prompt"), "模板仍在注入段之后: " + user);
    }

    /**
 * Manual re-extraction extracts per round first, where importance 4 goes straight to L2, and then
     * consolidates immediately, which is a no-op when L1 holds no drafts. The added count is the change in the number of
     * L2 facts, and the mock reports no change.
     */
    @Test
    void extractForCharacterConsolidatesAfterExtract() {
        stubSingleChat(9L, List.of(
                msg("user", "text", "done", null, "我们在找隐居云雾山的玄铁师傅"),
                msg("assistant", "text", "done", 3L, "玄铁师傅隐居云雾山多年")));
        when(memoryRepository.findByProjectIdAndCharacterIdAndTypeInAndDeletedOrderByCreatedAtDesc(
                eq(100L), eq(3L), anyList(), eq(0))).thenReturn(List.of());
        when(aiChatGateway.chatCompletion(anyLong(), anyLong(), any(), any(AiChatRequest.class)))
                .thenReturn(new AiChatResult(
                        "[{\"kind\":\"fact\",\"content\":\"玄铁是隐居云雾山的铁匠\",\"importance\":4}]",
                        "test-model", 100, 50, 150, 1L));
        when(conversationRepository.findById(9L)).thenReturn(Optional.of(conv(9L, "single")));
        when(memoryRepository.findByProjectIdAndCharacterIdAndTypeAndDeletedOrderByCreatedAtDesc(
                eq(100L), eq(3L), eq("semantic"), eq(0))).thenReturn(List.of());
        com.holzyn.actor.shared.port.IdentityPort provider =
                Mockito.mock(com.holzyn.actor.shared.port.IdentityPort.class);
        ReflectionTestUtils.setField(service, "currentUserProvider", provider);
        when(provider.currentUserId()).thenReturn(1L);
        // requireProject depends on the project port.
        com.holzyn.actor.domain.project.repository.ActorProjectRepository projectRepository =
                Mockito.mock(com.holzyn.actor.domain.project.repository.ActorProjectRepository.class);
        ReflectionTestUtils.setField(service, "projectPort",
                new com.holzyn.actor.domain.project.plugin.ProjectPortAdapter(projectRepository, null, null));
        com.holzyn.actor.domain.project.entity.ActorProject project = new com.holzyn.actor.domain.project.entity.ActorProject();
        project.setId(100L);
        project.setUserId(1L);
        when(projectRepository.findByIdAndUserIdAndDeleted(100L, 1L, 0)).thenReturn(Optional.of(project));
        ActorCharacter ch = new ActorCharacter();
        ch.setId(3L);
        ch.setProjectId(100L);
        when(characterRepository.findById(3L)).thenReturn(Optional.of(ch));
        // The pre-check fails when a conversation has no members and the work is skipped, so a member is simulated to
        // reach the re-extraction.
        when(memberRepository.findByCharacterId(3L))
                .thenReturn(List.of(memberOf(9L, 3L, "special")));

        int added = service.extractForCharacter(3L);

        assertEquals(0, added, "L2 无新增（mock 返回 0 变化）");
        // Since importance 4 goes straight to L2 as semantic, while the L1 consolidation still runs and is a no-op
        // without drafts.
        verify(memoryRepository).save(Mockito.argThat(m ->
                "semantic".equals(m.getType())
                        && "玄铁是隐居云雾山的铁匠".equals(m.getContent())));
        verify(workingService).consolidateSession("9");
    }

    private ActorConversationMember memberOf(long convId, long characterId, String type) {
        ActorConversationMember m = new ActorConversationMember();
        m.setConversationId(convId);
        m.setCharacterId(characterId);
        m.setMemberType(type);
        return m;
    }
}
