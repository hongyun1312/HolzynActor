package com.holzyn.actor.domain.agent.memory;

import com.holzyn.actor.shared.dto.ai.AiChatRequest;
import com.holzyn.actor.shared.dto.ai.AiChatResult;
import com.holzyn.actor.ai.spring.AiSpringChatGateway;
import com.holzyn.actor.domain.conversation.service.ConversationService;
import com.holzyn.actor.domain.memory.service.AgentMemoryService;
import com.holzyn.actor.domain.memory.service.MemoryArchiveService;
import com.holzyn.actor.domain.memory.service.MemoryWorkingService;
import com.holzyn.actor.domain.dialogue.entity.ActorConversation;
import com.holzyn.actor.domain.dialogue.entity.ActorConversationMember;
import com.holzyn.actor.domain.dialogue.entity.ActorMessage;
import com.holzyn.actor.domain.dialogue.repository.ActorConversationMemberRepository;
import com.holzyn.actor.domain.dialogue.repository.ActorMessageRepository;
import com.holzyn.actor.domain.memory.entity.ActorMemory;
import com.holzyn.actor.domain.memory.repository.ActorMemoryRepository;
import com.holzyn.actor.domain.npc.profile.entity.ActorCharacter;
import com.holzyn.actor.domain.npc.profile.repository.ActorCharacterRepository;
import com.holzyn.actor.shared.port.PromptCatalog;
import com.holzyn.actor.domain.usage.service.UsageLogService;
import com.holzyn.actor.shared.dto.world.WorldMemoryRouteCandidate;
import com.holzyn.actor.shared.port.world.WorldMemoryPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for the triple mechanism of memory extraction from the memory refactor of 
 * domain/agent/memory.
 *
 * It verifies the three mechanisms of extractAfterRound. The first is importance grading, where 1 is dropped, 2 goes to
 * an L1 draft and 3 or more goes straight to L2. The second is the operation decision, where update builds a version
 * chain through supersedes and archives the old row, while invalidate soft-deletes and archives the old row without
 * writing a new one. The third is the dual-channel routing, where target=world goes to
 * WorldMemoryService.routeFromExtraction, plus the trigger of the on-demand AI review.
 *
 * The design reference is section 3.2, 3.4 and 4.2 of the design document V1.0 for the memory refactor and the world
 * time and season system.
 */
class AgentMemoryTripleMechanismTest {

    private ActorMemoryRepository memoryRepository;
    private ActorMessageRepository messageRepository;
    private ActorConversationMemberRepository memberRepository;
    private com.holzyn.actor.domain.dialogue.repository.ActorConversationRepository conversationRepository;
    private ActorCharacterRepository characterRepository;
    private PromptCatalog promptTemplateService;
    private com.holzyn.actor.shared.port.AiGateway aiChatGateway;
    private com.holzyn.actor.shared.port.UsageMeter usageLogService;
    private MemoryWorkingService workingService;
    private MemoryArchiveService archiveService;
    private WorldMemoryPort worldMemoryPort;
    private AgentMemoryService service;

    @BeforeEach
    void setUp() {
        memoryRepository = Mockito.mock(ActorMemoryRepository.class);
        messageRepository = Mockito.mock(ActorMessageRepository.class);
        memberRepository = Mockito.mock(ActorConversationMemberRepository.class);
        conversationRepository = Mockito.mock(
                com.holzyn.actor.domain.dialogue.repository.ActorConversationRepository.class);
        characterRepository = Mockito.mock(ActorCharacterRepository.class);
        promptTemplateService = Mockito.mock(PromptCatalog.class);
        aiChatGateway = Mockito.mock(com.holzyn.actor.shared.port.AiGateway.class);
        usageLogService = Mockito.mock(com.holzyn.actor.shared.port.UsageMeter.class);
        workingService = Mockito.mock(MemoryWorkingService.class);
        archiveService = Mockito.mock(MemoryArchiveService.class);
        worldMemoryPort = Mockito.mock(WorldMemoryPort.class);
        service = new AgentMemoryService(memoryRepository);
        ReflectionTestUtils.setField(service, "memoryEnabled", true);
        ReflectionTestUtils.setField(service, "gateEnabled", false); // Focus on the triple mechanism and skip the small-talk gate.
        ReflectionTestUtils.setField(service, "extractDropBelow", 1);
        ReflectionTestUtils.setField(service, "extractDraftBelow", 3);
        ReflectionTestUtils.setField(service, "extractReviewThreshold", 3);
        ReflectionTestUtils.setField(service, "extractReviewEnabled", false); // Most cases disable the review call.
        ReflectionTestUtils.setField(service, "supersedeMatchThreshold", 0.4);
        ReflectionTestUtils.setField(service, "dedupThreshold", 0.6);
        ReflectionTestUtils.setField(service, "summaryInterval", 100);
        ReflectionTestUtils.setField(service, "budget", 50);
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
        ReflectionTestUtils.setField(service, "archiveService", archiveService);
        ReflectionTestUtils.setField(service, "worldMemoryPort", worldMemoryPort);

        ActorConversation conv = new ActorConversation();
        conv.setId(1L);
        conv.setProjectId(100L);
        conv.setMode("single");
        conv.setLastMessageAt(LocalDateTime.now());
        conv.setUserId(1L);
        when(conversationRepository.findById(1L)).thenReturn(java.util.Optional.of(conv));
        ActorCharacter ch = new ActorCharacter();
        ch.setId(10L);
        ch.setName("沈砚秋");
        when(characterRepository.findById(10L)).thenReturn(java.util.Optional.of(ch));
        ActorMessage userMsg = new ActorMessage();
        userMsg.setRole("user");
        userMsg.setContent("沈村长，村口的老槐树昨夜被雷劈断了大半，惊动了好些人。");
        ActorMessage asstMsg = new ActorMessage();
        asstMsg.setRole("assistant");
        asstMsg.setStatus("done");
        asstMsg.setCharacterId(10L);
        asstMsg.setContent("竟有此事？我这就去村口看看，怕是百年古树要就此折损了。");
        when(messageRepository.findByConversationIdOrderByIdAsc(1L)).thenReturn(List.of(userMsg, asstMsg));
        ActorConversationMember member = new ActorConversationMember();
        member.setConversationId(1L);
        member.setCharacterId(10L);
        member.setMemberType("special");
        when(memberRepository.findActiveByConversationId(1L)).thenReturn(List.of(member));
        when(memoryRepository.findByProjectIdAndCharacterIdAndTypeInAndDeletedOrderByCreatedAtDesc(
                anyLong(), anyLong(), anyList(), eq(0))).thenReturn(List.of());
        when(promptTemplateService.render(anyLong(), anyLong(), anyString(), any())).thenReturn("prompt");
        when(workingService.writeDraft(anyLong(), anyString(), anyString(), anyString(), any())).thenReturn(true);
        when(memoryRepository.save(any(ActorMemory.class))).thenAnswer(inv -> {
            ActorMemory m = inv.getArgument(0);
            if (m.getId() == null) {
                m.setId(99L);
            }
            return m;
        });
        com.holzyn.actor.testsupport.PortStubs.fill(service);
    }

    private void stubExtract(String aiJson) {
        when(aiChatGateway.chatCompletion(eq(1L), eq(100L), any(), any(AiChatRequest.class)))
                .thenReturn(new AiChatResult(aiJson, "test-model", 10, 10, 20, 1L));
    }

    /**
     * Importance grading 1: importance=1 is dropped immediately, writing neither a draft nor an L2 row.
     */
    @Test
    void importanceOneIsDropped() {
        stubExtract("[{\"content\":\"今天的天气不错\",\"importance\":1}]");
        service.extractAfterRound(1L, 1L);
        verify(workingService, never()).writeDraft(anyLong(), anyString(), anyString(), anyString(), any());
        verify(memoryRepository, never()).save(any(ActorMemory.class));
    }

    /**
     * Importance grading 2: importance=2 goes to an L1 draft, which is reviewed and promoted when the conversation
     * ends.
     */
    @Test
    void importanceTwoGoesToDraft() {
        stubExtract("[{\"content\":\"沈村长说今年秋收后要修村口的石桥\",\"importance\":2}]");
        service.extractAfterRound(1L, 1L);
        verify(workingService).writeDraft(eq(100L), eq("npc:10"), eq("1"),
                eq("沈村长说今年秋收后要修村口的石桥"), eq(2));
        verify(memoryRepository, never()).save(any(ActorMemory.class));
    }

    /**
     * Importance grading 3: importance=3 goes straight to L2 as semantic without landing in a draft first.
     */
    @Test
    void importanceThreeGoesDirectToL2() {
        stubExtract("[{\"content\":\"村口老槐树被雷劈断了大半\",\"importance\":4}]");
        service.extractAfterRound(1L, 1L);
        verify(workingService, never()).writeDraft(anyLong(), anyString(), anyString(), anyString(), any());
        verify(memoryRepository).save(Mockito.argThat(m -> m instanceof ActorMemory
                && "semantic".equals(((ActorMemory) m).getType())
                && "村口老槐树被雷劈断了大半".equals(((ActorMemory) m).getContent())
                && ((ActorMemory) m).getImportance() == 4));
    }

    /**
     * Operation decision update: a match with the old row writes a new one that supersedes it and carries a version
     * increased by one, and the old row is soft-deleted and archived.
     */
    @Test
    void updateWritesVersionChainAndArchivesOld() {
        ActorMemory old = new ActorMemory();
        old.setId(5L);
        old.setProjectId(100L);
        old.setCharacterId(10L);
        old.setCharacterRef("npc:10");
        old.setType("semantic");
        old.setContent("张屠户在村西卖肉");
        old.setDeleted(0);
        old.setVersion(1);
        when(memoryRepository.findByProjectIdAndCharacterIdAndTypeInAndDeletedOrderByCreatedAtDesc(
                anyLong(), anyLong(), anyList(), eq(0))).thenReturn(List.of(old));
        // The update content naturally contains the subject of the old fact, so the Dice coefficient reaches the
        // supersede match threshold of 0.4 and the old row is matched.
        stubExtract("[{\"operation\":\"update\","
                + "\"content\":\"张屠户在村西卖肉，如今铺子改成了卖布\",\"importance\":4}]");
        service.extractAfterRound(1L, 1L);
        // The new row is written to L2 with supersedes_id=5 and version=2.
        verify(memoryRepository).save(Mockito.argThat(m -> m instanceof ActorMemory
                && ((ActorMemory) m).getSupersedesId() != null && ((ActorMemory) m).getSupersedesId() == 5L
                && ((ActorMemory) m).getVersion() != null && ((ActorMemory) m).getVersion() == 2
                && "张屠户在村西卖肉，如今铺子改成了卖布".equals(((ActorMemory) m).getContent())));
        // The old row is soft-deleted and archived.
        verify(memoryRepository).save(Mockito.argThat(m -> m instanceof ActorMemory
                && ((ActorMemory) m).getId() == 5L && ((ActorMemory) m).getDeleted() == 1));
        verify(archiveService).archiveL2Memory(old, "superseded");
    }

    /**
     * Operation decision invalidate: a match with the old row soft-deletes and archives it without writing a new one.
     */
    @Test
    void invalidateArchivesOldWithoutNewRow() {
        ActorMemory old = new ActorMemory();
        old.setId(6L);
        old.setProjectId(100L);
        old.setCharacterId(10L);
        old.setCharacterRef("npc:10");
        old.setType("semantic");
        old.setContent("沈村长与巫祝因祭典安排起了争执");
        old.setDeleted(0);
        old.setVersion(1);
        when(memoryRepository.findByProjectIdAndCharacterIdAndTypeInAndDeletedOrderByCreatedAtDesc(
                anyLong(), anyLong(), anyList(), eq(0))).thenReturn(List.of(old));
        stubExtract("[{\"operation\":\"invalidate\",\"content\":\"沈村长与巫祝的争执已和解\",\"importance\":3}]");
        service.extractAfterRound(1L, 1L);
        verify(memoryRepository).save(Mockito.argThat(m -> m instanceof ActorMemory
                && ((ActorMemory) m).getId() == 6L && ((ActorMemory) m).getDeleted() == 1));
        verify(archiveService).archiveL2Memory(old, "superseded");
        // No new row is written, so there is only one save besides the soft-delete of the old row.
        verify(memoryRepository, Mockito.times(1)).save(Mockito.argThat(m -> m instanceof ActorMemory));
    }

    /**
     * invalidate without a matching old row is dropped and writes nothing.
     */
    @Test
    void invalidateWithoutMatchDrops() {
        stubExtract("[{\"operation\":\"invalidate\",\"content\":\"某个从未记过的旧约定作废了\",\"importance\":3}]");
        service.extractAfterRound(1L, 1L);
        verify(memoryRepository, never()).save(any(ActorMemory.class));
    }

    /**
     * Dual-channel routing: an entry with target=world goes to WorldMemoryService.routeFromExtraction and nothing is
     * written on the character side.
     */
    @Test
    void worldTargetRoutesToWorldMemory() {
        stubExtract("[{\"target\":\"world\",\"kind\":\"event\","
                + "\"content\":\"村口古树遭雷击，乡邻议论纷纷\",\"importance\":4}]");
        service.extractAfterRound(1L, 1L);
        verify(worldMemoryPort).routeFromExtraction(eq(1L), eq(100L), any(),
                Mockito.argThat(list -> list.size() == 1
                        && "event".equals(((WorldMemoryRouteCandidate) list.get(0)).kind())));
        verify(workingService, never()).writeDraft(anyLong(), anyString(), anyString(), anyString(), any());
    }

    /**
     * target=both routes to the world side and records a personal experience on the character side, which goes straight
     * to L2 as episodic.
     */
    @Test
    void bothTargetRoutesBothSides() {
        stubExtract("[{\"target\":\"both\",\"kind\":\"episodic\","
                + "\"content\":\"我和村长一起扑灭了粮仓的火\",\"importance\":4}]");
        service.extractAfterRound(1L, 1L);
        verify(worldMemoryPort).routeFromExtraction(eq(1L), eq(100L), any(), anyList());
        verify(memoryRepository).save(Mockito.argThat(m -> m instanceof ActorMemory
                && "episodic".equals(((ActorMemory) m).getType())
                && "我和村长一起扑灭了粮仓的火".equals(((ActorMemory) m).getContent())));
    }

    /**
     * On-demand review: candidates with importance at least 3 trigger a batch call to memory_extract_review, and a drop
     * verdict from the review means nothing is written.
     */
    @Test
    void reviewCandidatesInvokesReviewAndDrops() {
        ReflectionTestUtils.setField(service, "extractReviewEnabled", true);
        // The first call is the extraction returning candidates and the second is the review returning drop.
        when(aiChatGateway.chatCompletion(eq(1L), eq(100L), any(), any(AiChatRequest.class)))
                .thenReturn(new AiChatResult("[{\"content\":\"村口老槐树被雷劈断了大半\",\"importance\":4}]",
                                "test-model", 10, 10, 20, 1L),
                        new AiChatResult("[{\"index\":0,\"action\":\"drop\"}]", "test-model",
                                10, 10, 20, 1L));
        service.extractAfterRound(1L, 1L);
        verify(aiChatGateway, Mockito.times(2)).chatCompletion(eq(1L), eq(100L), any(), any(AiChatRequest.class));
        verify(memoryRepository, never()).save(Mockito.argThat(m -> m instanceof ActorMemory
                && "村口老槐树被雷劈断了大半".equals(((ActorMemory) m).getContent())));
    }

    /**
     * An on-demand review failure falls back silently: an exception from the review call still lets the initial verdict
     * go straight to L2, so nothing is blocked.
     */
    @Test
    void reviewFailureFallsBackToInitialJudgment() {
        ReflectionTestUtils.setField(service, "extractReviewEnabled", true);
        when(aiChatGateway.chatCompletion(eq(1L), eq(100L), any(), any(AiChatRequest.class)))
                .thenReturn(new AiChatResult("[{\"content\":\"村口老槐树被雷劈断了大半\",\"importance\":4}]",
                                "test-model", 10, 10, 20, 1L))
                .thenThrow(new RuntimeException("复核服务不可用"));
        service.extractAfterRound(1L, 1L);
        verify(memoryRepository).save(Mockito.argThat(m -> m instanceof ActorMemory
                && "村口老槐树被雷劈断了大半".equals(((ActorMemory) m).getContent())));
    }

    /**
     * Batch 4 alignment of the memory and reflection chain with segment 2F: the extraction request, identified as
     * memory_extract, is prefixed with memoryChainContext made of segment 1A worldview, segment 1C character card,
     * segment 2D world dynamics and segment 2E state.
     */
    @Test
    void extractPrependsMemoryChainContextToPrompt() {
        com.holzyn.actor.domain.agent.context.AiContextInjector injector =
                Mockito.mock(com.holzyn.actor.domain.agent.context.AiContextInjector.class);
        when(injector.memoryChainContext(eq(100L), eq("npc:10"), any()))
                .thenReturn("【World setting】\n青禾村四面环山。\n\n【Who you are】\n姓名：沈砚秋\n\n"
                        + "【World now】\n世界历 0420-05-15 06时00分 · 夏季\n\n【Current state】\n- 需求：饥饿 68/100（略饿）");
        ReflectionTestUtils.setField(service, "agentContextProvider",
                com.holzyn.actor.testsupport.ViewFixtures.provider(
                        com.holzyn.actor.testsupport.ViewFixtures.contextPort(injector)));
        stubExtract("[{\"content\":\"村口老槐树被雷劈断了大半\",\"importance\":4}]");
        service.extractAfterRound(1L, 1L);
        // Capture the real request: the user message must be prefixed with the memory chain segments.
        org.mockito.ArgumentCaptor<AiChatRequest> reqCaptor = org.mockito.ArgumentCaptor.forClass(AiChatRequest.class);
        verify(aiChatGateway).chatCompletion(eq(1L), eq(100L), any(), reqCaptor.capture());
        String user = reqCaptor.getValue().messages().get(1).content();
        org.junit.jupiter.api.Assertions.assertTrue(user.contains("【World setting】"), "应含段1A世界观: " + user);
        org.junit.jupiter.api.Assertions.assertTrue(user.contains("【Who you are】"), "应含段1C角色卡: " + user);
        org.junit.jupiter.api.Assertions.assertTrue(user.contains("【World now】"), "应含段2D世界动态: " + user);
        org.junit.jupiter.api.Assertions.assertTrue(user.contains("【Current state】"), "应含段2E当前状态: " + user);
        org.junit.jupiter.api.Assertions.assertTrue(user.contains("prompt"), "模板仍在注入段之后: " + user);
    }

    /**
     * Batch 4 alignment of the memory and reflection chain with segment 2F: the on-demand review request, identified as
     * memory_extract_review, is prefixed with memoryChainContext.
     */
    @Test
    void reviewPrependsMemoryChainContextToPrompt() {
        ReflectionTestUtils.setField(service, "extractReviewEnabled", true);
        com.holzyn.actor.domain.agent.context.AiContextInjector injector =
                Mockito.mock(com.holzyn.actor.domain.agent.context.AiContextInjector.class);
        when(injector.memoryChainContext(eq(100L), eq("npc:10"), any()))
                .thenReturn("【World setting】\n青禾村四面环山。\n\n【Who you are】\n姓名：沈砚秋\n\n"
                        + "【World now】\n世界历 0420-05-15 06时00分 · 夏季\n\n【Current state】\n- 需求：饥饿 68/100（略饿）");
        ReflectionTestUtils.setField(service, "agentContextProvider",
                com.holzyn.actor.testsupport.ViewFixtures.provider(
                        com.holzyn.actor.testsupport.ViewFixtures.contextPort(injector)));
        // The first call is the extraction returning candidates and the second is the review returning drop.
        when(aiChatGateway.chatCompletion(eq(1L), eq(100L), any(), any(AiChatRequest.class)))
                .thenReturn(new AiChatResult("[{\"content\":\"村口老槐树被雷劈断了大半\",\"importance\":4}]",
                                "test-model", 10, 10, 20, 1L),
                        new AiChatResult("[{\"index\":0,\"action\":\"drop\"}]", "test-model",
                                10, 10, 20, 1L));
        service.extractAfterRound(1L, 1L);
        org.mockito.ArgumentCaptor<AiChatRequest> reqCaptor = org.mockito.ArgumentCaptor.forClass(AiChatRequest.class);
        verify(aiChatGateway, Mockito.times(2)).chatCompletion(eq(1L), eq(100L), any(), reqCaptor.capture());
        // The second call is the review request, whose user message must be prefixed with the memory chain segments.
        String user = reqCaptor.getAllValues().get(1).messages().get(1).content();
        org.junit.jupiter.api.Assertions.assertTrue(user.contains("【World setting】"), "应含段1A世界观: " + user);
        org.junit.jupiter.api.Assertions.assertTrue(user.contains("【Who you are】"), "应含段1C角色卡: " + user);
        org.junit.jupiter.api.Assertions.assertTrue(user.contains("【World now】"), "应含段2D世界动态: " + user);
        org.junit.jupiter.api.Assertions.assertTrue(user.contains("【Current state】"), "应含段2E当前状态: " + user);
    }
}
