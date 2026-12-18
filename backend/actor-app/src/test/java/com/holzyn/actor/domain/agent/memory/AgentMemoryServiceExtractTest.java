package com.holzyn.actor.domain.agent.memory;

import com.holzyn.actor.domain.dialogue.entity.ActorConversation;
import com.holzyn.actor.domain.dialogue.entity.ActorMessage;
import com.holzyn.actor.domain.dialogue.repository.ActorConversationMemberRepository;
import com.holzyn.actor.domain.dialogue.repository.ActorMessageRepository;
import com.holzyn.actor.domain.conversation.service.ConversationService;
import com.holzyn.actor.domain.memory.entity.ActorMemory;
import com.holzyn.actor.domain.memory.repository.ActorMemoryRepository;
import com.holzyn.actor.domain.memory.service.AgentMemoryService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.List;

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
 * Unit tests for the dialogue side of the memory component, where C2 made AgentMemoryService absorb the injection and
 * extraction of MemoryService, in the same package domain/agent/memory.
 *
 * It verifies the memoryContext injection, which covers character-level facts and observations plus the project-level
 * world chronicle, and the small-talk gate in extractAfterRound, which skips extraction when there is no substance,
 * persisting nothing and calling no AI.
 */
class AgentMemoryServiceExtractTest {

    private ActorMemoryRepository memoryRepository;
    private ActorMessageRepository messageRepository;
    private ActorConversationMemberRepository memberRepository;
    private com.holzyn.actor.domain.dialogue.repository.ActorConversationRepository conversationRepository;
    private com.holzyn.actor.domain.memory.service.MemoryWorkingService workingService;
    private com.holzyn.actor.domain.memory.service.CoreMemoryService coreService;
    private AgentMemoryService service;

    @BeforeEach
    void setUp() {
        memoryRepository = Mockito.mock(ActorMemoryRepository.class);
        messageRepository = Mockito.mock(ActorMessageRepository.class);
        memberRepository = Mockito.mock(ActorConversationMemberRepository.class);
        conversationRepository = Mockito.mock(
                com.holzyn.actor.domain.dialogue.repository.ActorConversationRepository.class);
        workingService = Mockito.mock(com.holzyn.actor.domain.memory.service.MemoryWorkingService.class);
        coreService = Mockito.mock(com.holzyn.actor.domain.memory.service.CoreMemoryService.class);
        service = new AgentMemoryService(memoryRepository);
        // The dialogue-side field is injected here because the constructor keeps its single argument and the unit test
        // fills the field in through reflection.
        // the three repositories and ConversationService collapsed into ConversationPort, and a transitional
        // adapter wraps the existing mock.
        ReflectionTestUtils.setField(service, "conversationPort",
                com.holzyn.actor.testsupport.ViewFixtures.conversationPort(
                        conversationRepository, messageRepository, memberRepository));
        ReflectionTestUtils.setField(service, "workingService", workingService);
        ReflectionTestUtils.setField(service, "coreService", coreService);
        ReflectionTestUtils.setField(service, "memoryEnabled", true);
        ReflectionTestUtils.setField(service, "topK", 8);
        ReflectionTestUtils.setField(service, "projectTopK", 4);
        ReflectionTestUtils.setField(service, "gateEnabled", true);
        ReflectionTestUtils.setField(service, "greetingMaxLen", 20);
        ReflectionTestUtils.setField(service, "groupGreetingMaxLen", 8);
        when(memoryRepository.save(any(ActorMemory.class))).thenAnswer(inv -> inv.getArgument(0));
        when(workingService.injectWorkingSegment(anyLong(), anyString())).thenReturn("");
        // The L3 core memory injection defaults to empty, so the existing cases are unaffected.
        when(coreService.renderCoreSegment(anyLong(), anyString())).thenReturn("");
        com.holzyn.actor.testsupport.PortStubs.fill(service);
    }

    /** Builds a memory; since type replaces kind and can be set per call. */
    private ActorMemory mem(long id, String type, int importance, LocalDateTime createdAt, String content) {
        ActorMemory m = new ActorMemory();
        m.setId(id);
        m.setProjectId(100L);
        m.setCharacterId(3L);
        m.setCharacterRef("npc:3");
        m.setType(type);
        m.setImportance(importance);
        m.setCreatedAt(createdAt);
        m.setDeleted(0);
        m.setContent(content);
        return m;
    }

    /**
     * memoryContext after the takeover injects the character-level facts and observations together with the
     * project-level world chronicle.
     */
    @Test
    void memoryContextIncludesObservationFactAndProjectSection() {
        LocalDateTime t = LocalDateTime.of(2026, 8, 21, 10, 0);
        when(memoryRepository.findByProjectIdAndCharacterIdAndTypeInAndDeletedOrderByCreatedAtDesc(
                eq(100L), eq(3L), anyList(), eq(0)))
                .thenReturn(List.of(
                        mem(1L, "semantic", 5, t.minusHours(1), "师傅叫玄铁，隐居云雾山"),
                        mem(2L, "episodic", 4, t.minusMinutes(5), "前往城东市场采购药材（目标：城东市场）")));
        when(memoryRepository.findByProjectIdAndCharacterIdIsNullAndDeletedOrderByCreatedAtDesc(100L, 0))
                .thenReturn(List.of(mem(3L, "semantic", 5, t.minusDays(1), "世界树枯萎引发各国动荡")));

        String ctx = service.memoryContext(1L, 100L, 3L);

        assertTrue(ctx.contains("【Long-term memory】"), "应含角色级记忆段");
        assertTrue(ctx.contains("前往城东市场采购药材"), "observation 行动经历应被注入（行动后可回忆）");
        assertTrue(ctx.contains("师傅叫玄铁"), "fact 关键事实仍注入");
        assertTrue(ctx.contains("【World chronicle】"), "应含项目级大事记段");
        assertTrue(ctx.contains("世界树枯萎引发各国动荡"));
    }

    /**
 * memoryContext in orders the injection so that the L1 current situation hot buffer comes before the long-term
     * memory section.
     */
    @Test
    void memoryContextIncludesWorkingSegment() {
        LocalDateTime t = LocalDateTime.of(2026, 8, 21, 10, 0);
        when(workingService.injectWorkingSegment(100L, "npc:3"))
                .thenReturn("【Working focus】Things this character is currently in the middle of (working memory); refer to them naturally:\n- [任务] 当前行动：巡视会馆");
        when(memoryRepository.findByProjectIdAndCharacterIdAndTypeInAndDeletedOrderByCreatedAtDesc(
                eq(100L), eq(3L), anyList(), eq(0)))
                .thenReturn(List.of(mem(1L, "semantic", 5, t.minusHours(1), "师傅叫玄铁，隐居云雾山")));
        when(memoryRepository.findByProjectIdAndCharacterIdIsNullAndDeletedOrderByCreatedAtDesc(100L, 0))
                .thenReturn(List.of());

        String ctx = service.memoryContext(1L, 100L, 3L);

        assertTrue(ctx.contains("【Working focus】"), "M2 应注入 L1 工作记忆段");
        assertTrue(ctx.contains("当前行动：巡视会馆"));
        assertTrue(ctx.indexOf("【Working focus】") < ctx.indexOf("【Long-term memory】"), "L1 段应在长期记忆之前");
    }

    /**
 * memoryContext in always injects the L3 core memory section, placing it before the L1 current situation section
     * at the head of the combined injection.
     */
    @Test
    void memoryContextIncludesCoreSegmentFirst() {
        when(coreService.renderCoreSegment(100L, "npc:3"))
                .thenReturn("【Core memory】以下是该角色恒定在上下文的核心身份信息（静态基线 + 核心块），回答时始终以此为准：\n-- Identity baseline --\n身份：阿明");
        when(workingService.injectWorkingSegment(100L, "npc:3"))
                .thenReturn("【Working focus】Things this character is currently in the middle of (working memory); refer to them naturally:\n- [任务] 当前行动：巡视会馆");
        when(memoryRepository.findByProjectIdAndCharacterIdAndTypeInAndDeletedOrderByCreatedAtDesc(
                eq(100L), eq(3L), anyList(), eq(0)))
                .thenReturn(List.of(mem(1L, "semantic", 5, LocalDateTime.now().minusHours(1), "师傅叫玄铁，隐居云雾山")));
        when(memoryRepository.findByProjectIdAndCharacterIdIsNullAndDeletedOrderByCreatedAtDesc(100L, 0))
                .thenReturn(List.of());

        String ctx = service.memoryContext(1L, 100L, 3L);

        assertTrue(ctx.contains("【Core memory】"), "M3 应注入 L3 核心记忆段");
        assertTrue(ctx.indexOf("【Core memory】") < ctx.indexOf("【Working focus】"), "L3 恒在段应在 L1 之前（注入组合首位）");
        assertTrue(ctx.indexOf("【Working focus】") < ctx.indexOf("【Long-term memory】"), "L1 段仍应在长期记忆之前");
    }

    /**
     * The small-talk gate of extractAfterRound: when the latest round is small talk, meaning at most 20 characters
     * containing a greeting phrase, extraction is skipped and no new fact is persisted, so not even the AI is called and
     * tokens are saved.
     */
    @Test
    void extractAfterRoundGreetingSkipsExtraction() {
        ActorConversation conv = new ActorConversation();
        conv.setId(9L);
        conv.setProjectId(100L);
        conv.setMode("single");
        conv.setUserId(1L);
        when(conversationRepository.findById(9L)).thenReturn(java.util.Optional.of(conv));
        ActorMessage user = new ActorMessage();
        user.setRole("user");
        user.setType("text");
        user.setStatus("done");
        user.setContent("好的");
        when(messageRepository.findByConversationIdOrderByIdAsc(9L)).thenReturn(List.of(user));
        // The first conversation member, special:3, used to resolve memory ownership and as the target of
        // character-level extraction.
        com.holzyn.actor.domain.dialogue.entity.ActorConversationMember member =
                new com.holzyn.actor.domain.dialogue.entity.ActorConversationMember();
        member.setCharacterId(3L);
        member.setMemberType("special");
        when(memberRepository.findActiveByConversationId(9L)).thenReturn(List.of(member));

        service.extractAfterRound(9L, 1L, false);

        // Small talk skips the saveMemoryFor path that would write the new fact or the summary; since type=semantic
        // replaces kind=fact.
        verify(memoryRepository, never()).save(Mockito.argThat(m -> m.getType() != null && "semantic".equals(m.getType())));
    }

    // ====================.5 micro-layer wiring: the AI intensity tier for memory extraction ====================

    /** Builds the tier gate from a mocked engine row for project=100 and injects it into the service. */
    private com.holzyn.actor.domain.agent.runtime.AiIntensityGate gateOf(String level) {
        com.holzyn.actor.shared.port.world.WorldEngineConfigPort engineConfigPort =
                Mockito.mock(com.holzyn.actor.shared.port.world.WorldEngineConfigPort.class);
        when(engineConfigPort.intensityOf(100L)).thenReturn(level);
        com.holzyn.actor.domain.agent.runtime.AiIntensityGate gate =
                new com.holzyn.actor.domain.agent.runtime.AiIntensityGate(engineConfigPort);
        ReflectionTestUtils.setField(service, "aiIntensityGate",
                new com.holzyn.actor.domain.agent.plugin.AiIntensityPortAdapter(gate));
        return gate;
    }

    /** Builds a one-to-one conversation with substance, owned by special:3. */
    private void stubConversation() {
        ActorConversation conv = new ActorConversation();
        conv.setId(9L);
        conv.setProjectId(100L);
        conv.setMode("single");
        conv.setUserId(1L);
        when(conversationRepository.findById(9L)).thenReturn(java.util.Optional.of(conv));
        ActorMessage user = new ActorMessage();
        user.setRole("user");
        user.setType("text");
        user.setStatus("done");
        user.setContent("我今天把粮仓里的陈粮都盘了一遍，打算明日低价放给村里人。");
        when(messageRepository.findByConversationIdOrderByIdAsc(9L)).thenReturn(List.of(user));
        com.holzyn.actor.domain.dialogue.entity.ActorConversationMember member =
                new com.holzyn.actor.domain.dialogue.entity.ActorConversationMember();
        member.setCharacterId(3L);
        member.setMemberType("special");
        when(memberRepository.findActiveByConversationId(9L)).thenReturn(List.of(member));
    }

    /**
     * The programmatic tier skips extraction entirely at zero AI cost: no new fact is persisted and the AI is not
     * called, since the mechanism fallback is not to extract.
     */
    @Test
    void extractAfterRound_programmaticSkipsExtractionEntirely() {
        stubConversation();
        gateOf("programmatic");

        service.extractAfterRound(9L, 1L, false);

        verify(memoryRepository, never()).save(Mockito.argThat(m -> m.getType() != null && "semantic".equals(m.getType())));
    }

    /**
     * The light tier keeps the AI extraction and skips the on-demand AI review, so there is exactly one AI call for the
     * extraction and none for the review.
     */
    @Test
    void extractAfterRound_lightSkipsAiReview() {
        stubConversation();
        gateOf("light");
        com.holzyn.actor.ai.spring.AiSpringChatGateway aiChatGateway =
                Mockito.mock(com.holzyn.actor.ai.spring.AiSpringChatGateway.class);
        com.holzyn.actor.shared.port.PromptCatalog promptTemplateService =
                Mockito.mock(com.holzyn.actor.shared.port.PromptCatalog.class);
        com.holzyn.actor.shared.port.UsageMeter usageLogService =
                Mockito.mock(com.holzyn.actor.shared.port.UsageMeter.class);
        com.holzyn.actor.shared.port.IdentityPort currentUserProvider =
                Mockito.mock(com.holzyn.actor.shared.port.IdentityPort.class);
        ReflectionTestUtils.setField(service, "aiChatGateway", aiChatGateway);
        ReflectionTestUtils.setField(service, "promptTemplateService", promptTemplateService);
        ReflectionTestUtils.setField(service, "usageLogService", usageLogService);
        ReflectionTestUtils.setField(service, "currentUserProvider", currentUserProvider);
        when(promptTemplateService.render(anyLong(), anyLong(), anyString(), any())).thenReturn("抽取 prompt");
        when(promptTemplateService.systemMessage(anyLong(), anyLong(), anyString(), any())).thenReturn(null);
        when(currentUserProvider.currentUserId()).thenReturn(1L);
        when(aiChatGateway.chatCompletion(anyLong(), anyLong(), any(), any(com.holzyn.actor.shared.dto.ai.AiChatRequest.class)))
                .thenReturn(new com.holzyn.actor.shared.dto.ai.AiChatResult(
                        "{\"memories\":[{\"target\":\"character\",\"operation\":\"add\",\"kind\":\"fact\","
                                + "\"content\":\"甲计划明日开仓放粮\",\"importance\":4}]}",
                        "test-model", 10, 10, 20, 1L));

        service.extractAfterRound(9L, 1L, false);

        // Only one AI call for the extraction and no call for the memory_extract_review, which the light tier skips.
        verify(aiChatGateway, Mockito.times(1))
                .chatCompletion(anyLong(), anyLong(), any(), any(com.holzyn.actor.shared.dto.ai.AiChatRequest.class));
    }
}
