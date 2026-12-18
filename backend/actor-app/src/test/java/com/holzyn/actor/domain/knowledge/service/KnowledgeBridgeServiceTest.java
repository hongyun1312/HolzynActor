package com.holzyn.actor.domain.knowledge.service;

import com.holzyn.actor.shared.dto.ai.AiChatRequest;
import com.holzyn.actor.shared.dto.ai.AiChatResult;
import com.holzyn.actor.ai.spring.AiSpringChatGateway;
import com.holzyn.actor.domain.agent.context.AiContextInjector;
import com.holzyn.actor.domain.knowledge.entity.ActorKnowledgeDoc;
import com.holzyn.actor.domain.knowledge.entity.KnowledgeCandidate;
import com.holzyn.actor.domain.knowledge.repository.ActorKnowledgeDocRepository;
import com.holzyn.actor.domain.knowledge.repository.KnowledgeCandidateRepository;
import com.holzyn.actor.shared.port.PromptCatalog;
import com.holzyn.actor.shared.port.UsageMeter;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.ObjectMapper;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import com.holzyn.actor.domain.knowledge.service.KnowledgeBridgeService;
import com.holzyn.actor.domain.knowledge.service.KnowledgeLifecycleService;

/**
 * Unit tests of the memory to knowledge bridge, P1 item 2.3.
 *
 * They cover the parsing of AI output, whether legal, garbage or empty, with is_knowledge defaulting to false and the
 * importance clamped, the rule-based confirmation that rejects by content length and by non-knowledge, deduplication
 * against historical candidates, against the settled documents and against what this run already wrote, the idempotent
 * upsert of the experience-digest document that creates, appends or skips a duplicate, the whole chain from AI decision
 * through automatic confirmation and document write to candidate archival, and fail-open behaviour where an unwired
 * service or a failing AI yields zero statistics and blocks nothing.
 *
 * The wiring constructs the service directly from a mocked repository, since its constructor takes the repository, the
 * candidate repository and an ObjectMapper, and injects the optional service fields with
 * ReflectionTestUtils.setField.
 */
class KnowledgeBridgeServiceTest {

    private static final long PROJECT_ID = 100L;
    private static final String CHAR_REF = "npc:7";

    private final ActorKnowledgeDocRepository docRepo = mock(ActorKnowledgeDocRepository.class);
    private final KnowledgeCandidateRepository candidateRepo = mock(KnowledgeCandidateRepository.class);
    private final ObjectMapper mapper = new ObjectMapper();
    private final KnowledgeBridgeService service = new KnowledgeBridgeService(docRepo, candidateRepo, mapper);

    // ==================== Parsing of the AI output ====================

    @Test
    void parseCandidatesValidJson() {
        String json = """
                {"knowledge_candidates":[
                  {"content":"沈氏宗族控制着镇上的粮市","importance":4,"is_knowledge":true},
                  {"content":"集市每逢初一休市","importance":3,"is_knowledge":true},
                  {"content":"今天心情不好","importance":2,"is_knowledge":false}
                ]}""";

        List<KnowledgeBridgeService.CandidateDraft> out = KnowledgeBridgeService.parseCandidates(json);

        assertEquals(3, out.size());
        assertTrue(out.get(0).isKnowledge());
        assertEquals(4, out.get(0).importance());
        assertFalse(out.get(2).isKnowledge(), "is_knowledge=false 保留（供拒绝留档）");
    }

    /** An out-of-range importance is clamped into 1 to 5, and is_knowledge defaults to false so that nothing is promoted without evidence. */
    @Test
    void parseCandidatesClampsAndDefaults() {
        String json = """
                {"knowledge_candidates":[
                  {"content":"A","importance":99,"is_knowledge":true},
                  {"content":"B","importance":-3,"is_knowledge":true},
                  {"content":"C"}
                ]}""";

        List<KnowledgeBridgeService.CandidateDraft> out = KnowledgeBridgeService.parseCandidates(json);

        assertEquals(3, out.size());
        assertEquals(5, out.get(0).importance());
        assertEquals(1, out.get(1).importance());
        assertFalse(out.get(2).isKnowledge(), "缺省 is_knowledge=false");
    }

    /** Garbage or empty output yields an empty list, keeping the call fail-open. */
    @Test
    void parseCandidatesGarbageReturnsEmpty() {
        assertTrue(KnowledgeBridgeService.parseCandidates(null).isEmpty());
        assertTrue(KnowledgeBridgeService.parseCandidates("").isEmpty());
        assertTrue(KnowledgeBridgeService.parseCandidates("今天天气不错").isEmpty());
        assertTrue(KnowledgeBridgeService.parseCandidates("{not-json").isEmpty());
        assertTrue(KnowledgeBridgeService.parseCandidates("[]").isEmpty());
    }

    // ==================== Rule-based confirmation ====================

    @Test
    void acceptRuleRejectsInvalid() {
        assertTrue(KnowledgeBridgeService.accept(
                new KnowledgeBridgeService.CandidateDraft("沈氏宗族控制着镇上的粮市", 3, true)));
        assertFalse(KnowledgeBridgeService.accept(null), "null 拒绝");
        assertFalse(KnowledgeBridgeService.accept(
                new KnowledgeBridgeService.CandidateDraft("沈氏宗族控制粮市", 3, false)), "非知识拒绝");
        assertFalse(KnowledgeBridgeService.accept(
                new KnowledgeBridgeService.CandidateDraft("短", 3, true)), "过短拒绝");
        assertFalse(KnowledgeBridgeService.accept(
                new KnowledgeBridgeService.CandidateDraft("长".repeat(301), 3, true)), "过长拒绝");
        assertFalse(KnowledgeBridgeService.accept(
                new KnowledgeBridgeService.CandidateDraft("   ", 3, true)), "空白拒绝");
    }

    // ==================== Deduplication ====================

    /** A duplicate of a historically confirmed candidate is reported as duplicate. */
    @Test
    void isDuplicateAgainstHistory() {
        KnowledgeCandidate kc = new KnowledgeCandidate();
        kc.setContent("沈氏宗族控制着镇上的粮市");
        when(candidateRepo.findByProjectIdAndCharacterRefAndStatus(PROJECT_ID, CHAR_REF,
                KnowledgeCandidate.STATUS_PROMOTED)).thenReturn(List.of(kc));

        assertTrue(service.isDuplicate(PROJECT_ID, CHAR_REF, List.of(), "沈氏宗族控制着镇上的粮市"),
                "与历史候选重复");
        assertFalse(service.isDuplicate(PROJECT_ID, CHAR_REF, List.of(), "集市每逢初一休市"), "新事实不重复");
    }

    /** A duplicate of a fact already written in this run is caught by the in-process deduplication. */
    @Test
    void isDuplicateAgainstThisRun() {
        assertTrue(service.isDuplicate(PROJECT_ID, CHAR_REF, List.of("粮价近期上涨三成"), "粮价近期上涨三成"));
    }

    /** Content already present in the existing experience-digest document counts as a duplicate. */
    @Test
    void isDuplicateAgainstSettlementDoc() {
        ActorKnowledgeDoc doc = new ActorKnowledgeDoc();
        doc.setTitle(KnowledgeBridgeService.TITLE_SETTLEMENT);
        doc.setCharacterId(7L);
        doc.setContent("【经历沉淀】以下为该角色沉淀知识。\n- [重要事实] 李掌柜对欠账格外宽容");
        when(docRepo.findByProjectIdOrderByIdAsc(PROJECT_ID)).thenReturn(List.of(doc));

        assertTrue(service.isDuplicate(PROJECT_ID, CHAR_REF, List.of(), "李掌柜对欠账格外宽容"),
                "与沉淀文档内容重复");
    }

    // ==================== Idempotent upsert of the digest document ====================

    /** A missing document is created with its lead sentence and the first fact, at hot state and a confidence of 0.6. */
    @Test
    void appendSettlementDocCreatesNew() {
        when(docRepo.findByProjectIdOrderByIdAsc(PROJECT_ID)).thenReturn(List.of());

        int n = service.appendSettlementDoc(PROJECT_ID, 7L, "沈氏宗族控制着镇上的粮市");

        assertEquals(1, n);
        ArgumentCaptor<ActorKnowledgeDoc> cap = ArgumentCaptor.forClass(ActorKnowledgeDoc.class);
        verify(docRepo).save(cap.capture());
        ActorKnowledgeDoc saved = cap.getValue();
        assertEquals(KnowledgeBridgeService.TITLE_SETTLEMENT, saved.getTitle());
        assertEquals(7L, saved.getCharacterId());
        assertEquals(KnowledgeLifecycleService.STATE_HOT, saved.getLifecycleState());
        assertEquals(0.6, saved.getConfidence(), 1e-9);
        assertTrue(saved.getContent().contains("沈氏宗族控制着镇上的粮市"), "含首条事实");
    }

    /** An existing document that lacks the content is appended and its confidence rises, idempotently, without creating a second document. */
    @Test
    void appendSettlementDocAppendsExisting() {
        ActorKnowledgeDoc doc = new ActorKnowledgeDoc();
        doc.setId(9L);
        doc.setTitle(KnowledgeBridgeService.TITLE_SETTLEMENT);
        doc.setCharacterId(7L);
        doc.setContent(KnowledgeBridgeService.ANCHOR_SETTLEMENT + "\n- [重要事实] 老事实");
        doc.setConfidence(0.5);
        when(docRepo.findByProjectIdOrderByIdAsc(PROJECT_ID)).thenReturn(List.of(doc));

        int n = service.appendSettlementDoc(PROJECT_ID, 7L, "集市每逢初一休市");

        assertEquals(1, n);
        assertTrue(doc.getContent().contains("集市每逢初一休市"), "新事实追加");
        assertEquals(0.6, doc.getConfidence(), 1e-9, "置信度提升");
        verify(docRepo).save(doc);
    }

    /** Content already present yields 0, and the caller handles it as a duplicate. */
    @Test
    void appendSettlementDocDuplicateReturnsZero() {
        ActorKnowledgeDoc doc = new ActorKnowledgeDoc();
        doc.setId(9L);
        doc.setTitle(KnowledgeBridgeService.TITLE_SETTLEMENT);
        doc.setCharacterId(7L);
        doc.setContent(KnowledgeBridgeService.ANCHOR_SETTLEMENT + "\n- [重要事实] 老事实");
        when(docRepo.findByProjectIdOrderByIdAsc(PROJECT_ID)).thenReturn(List.of(doc));

        assertEquals(0, service.appendSettlementDoc(PROJECT_ID, 7L, "老事实"));
        verify(docRepo, never()).save(any());
    }

    /** Invalid arguments yield 0 and block nothing. */
    @Test
    void appendSettlementDocInvalidReturnsZero() {
        assertEquals(0, service.appendSettlementDoc(null, 7L, "事实"));
        assertEquals(0, service.appendSettlementDoc(PROJECT_ID, null, "事实"));
        assertEquals(0, service.appendSettlementDoc(PROJECT_ID, 7L, "  "));
    }

    // ==================== Whole chain: AI decision, confirmation, document write, candidate archival ====================

    /** With the AI gateway or the template missing, the call is fail-open and reports zero statistics. */
    @Test
    void extractAndPromoteUnwiredReturnsEmpty() {
        KnowledgeBridgeService.BridgeResult r =
                service.extractAndPromote(PROJECT_ID, CHAR_REF, 1L, "角色档案", List.of("洞察一"));

        assertEquals(0, r.promoted());
        assertEquals(0, r.duplicate());
        assertEquals(0, r.rejected());
    }

    /** An AI exception also stays fail-open with zero statistics, so the reflection chain is never blocked. */
    @Test
    void extractAndPromoteAiFailureIsFailOpen() {
        PromptCatalog pts = mock(PromptCatalog.class);
        AiSpringChatGateway gateway = mock(AiSpringChatGateway.class);
        UsageMeter usage = mock(UsageMeter.class);
        ReflectionTestUtils.setField(service, "promptTemplateService", pts);
        ReflectionTestUtils.setField(service, "aiChatGateway", gateway);
        ReflectionTestUtils.setField(service, "usageLogService", usage);
        when(pts.render(anyLong(), anyLong(), anyString(), any())).thenReturn("prompt");
        when(pts.systemMessage(anyLong(), anyLong(), anyString(), any())).thenReturn("system");
        when(gateway.chatCompletion(anyLong(), anyLong(), any(), any()))
                .thenThrow(new RuntimeException("网关超时"));

        KnowledgeBridgeService.BridgeResult r =
                service.extractAndPromote(PROJECT_ID, CHAR_REF, 1L, "角色档案", List.of("洞察一"));

        assertEquals(0, r.promoted());
        assertEquals(0, r.duplicate());
        assertEquals(0, r.rejected());
    }

    /** The whole chain: the AI judges two pieces of knowledge and one non-knowledge item, giving promoted=2 and rejected=1, with the digest document written and the candidates archived. */
    @Test
    void extractAndPromoteFullFlow() {
        PromptCatalog pts = mock(PromptCatalog.class);
        AiSpringChatGateway gateway = mock(AiSpringChatGateway.class);
        UsageMeter usage = mock(UsageMeter.class);
        ReflectionTestUtils.setField(service, "promptTemplateService", pts);
        ReflectionTestUtils.setField(service, "aiChatGateway", gateway);
        ReflectionTestUtils.setField(service, "usageLogService", usage);
        when(pts.render(anyLong(), anyLong(), anyString(), any())).thenReturn("prompt");
        when(pts.systemMessage(anyLong(), anyLong(), anyString(), any())).thenReturn("system");
        when(gateway.chatCompletion(anyLong(), anyLong(), any(), any()))
                .thenReturn(new AiChatResult("""
                        {"knowledge_candidates":[
                          {"content":"沈氏宗族控制着镇上的粮市","importance":4,"is_knowledge":true},
                          {"content":"集市每逢初一休市","importance":3,"is_knowledge":true},
                          {"content":"今天有点烦躁","importance":2,"is_knowledge":false}
                        ]}""", "test-model", 100, 50, 150, 1L));
        when(docRepo.findByProjectIdOrderByIdAsc(PROJECT_ID)).thenReturn(List.of());
        when(candidateRepo.findByProjectIdAndCharacterRefAndStatus(PROJECT_ID, CHAR_REF,
                KnowledgeCandidate.STATUS_PROMOTED)).thenReturn(List.of());

        KnowledgeBridgeService.BridgeResult r =
                service.extractAndPromote(PROJECT_ID, CHAR_REF, 1L, "角色档案", List.of("洞察一", "洞察二"));

        assertEquals(2, r.promoted(), "2 条知识确认写入");
        assertEquals(0, r.duplicate());
        assertEquals(1, r.rejected(), "1 条非知识拒绝");
        // The digest document: two pieces of knowledge give two saves, the first creating it and the second appending
        verify(docRepo, times(2)).save(any(ActorKnowledgeDoc.class));
        // The archived candidates: three rows, two promoted and one rejected
        ArgumentCaptor<KnowledgeCandidate> cap = ArgumentCaptor.forClass(KnowledgeCandidate.class);
        verify(candidateRepo, times(3)).save(cap.capture());
        long promoted = cap.getAllValues().stream()
                .filter(kc -> KnowledgeCandidate.STATUS_PROMOTED.equals(kc.getStatus())).count();
        long rejected = cap.getAllValues().stream()
                .filter(kc -> KnowledgeCandidate.STATUS_REJECTED.equals(kc.getStatus())).count();
        assertEquals(2, promoted, "2 条 promoted 留档");
        assertEquals(1, rejected, "1 条 rejected 留档");
        assertEquals("npc:7", cap.getAllValues().get(0).getCharacterRef());
        assertNotNull(cap.getAllValues().get(0).getConfirmedAt(), "确认时间留档");
    }

    /** The whole chain again, where the AI decision duplicates history: the candidate is archived as duplicate and no document is written. */
    @Test
    void extractAndPromoteDuplicateFlow() {
        PromptCatalog pts = mock(PromptCatalog.class);
        AiSpringChatGateway gateway = mock(AiSpringChatGateway.class);
        UsageMeter usage = mock(UsageMeter.class);
        ReflectionTestUtils.setField(service, "promptTemplateService", pts);
        ReflectionTestUtils.setField(service, "aiChatGateway", gateway);
        ReflectionTestUtils.setField(service, "usageLogService", usage);
        when(pts.render(anyLong(), anyLong(), anyString(), any())).thenReturn("prompt");
        when(pts.systemMessage(anyLong(), anyLong(), anyString(), any())).thenReturn("system");
        when(gateway.chatCompletion(anyLong(), anyLong(), any(), any()))
                .thenReturn(new AiChatResult("""
                        {"knowledge_candidates":[
                          {"content":"沈氏宗族控制着镇上的粮市","importance":4,"is_knowledge":true}
                        ]}""", "test-model", 100, 50, 150, 1L));
        // The same fact was already confirmed earlier
        KnowledgeCandidate kc = new KnowledgeCandidate();
        kc.setContent("沈氏宗族控制着镇上的粮市");
        when(candidateRepo.findByProjectIdAndCharacterRefAndStatus(PROJECT_ID, CHAR_REF,
                KnowledgeCandidate.STATUS_PROMOTED)).thenReturn(List.of(kc));

        KnowledgeBridgeService.BridgeResult r =
                service.extractAndPromote(PROJECT_ID, CHAR_REF, 1L, "角色档案", List.of("洞察一"));

        assertEquals(0, r.promoted());
        assertEquals(1, r.duplicate());
        verify(docRepo, never()).save(any(ActorKnowledgeDoc.class));
        ArgumentCaptor<KnowledgeCandidate> cap = ArgumentCaptor.forClass(KnowledgeCandidate.class);
        verify(candidateRepo).save(cap.capture());
        assertEquals(KnowledgeCandidate.STATUS_DUPLICATE, cap.getValue().getStatus(), "duplicate 留档");
    }

    /** No insights, or a disabled switch, both mean zero work. */
    @Test
    void extractAndPromoteNoInputs() {
        KnowledgeBridgeService.BridgeResult r1 =
                service.extractAndPromote(PROJECT_ID, CHAR_REF, 1L, null, List.of());
        assertEquals(0, r1.promoted());

        ReflectionTestUtils.setField(service, "enabled", false);
        KnowledgeBridgeService.BridgeResult r2 =
                service.extractAndPromote(PROJECT_ID, CHAR_REF, 1L, null, List.of("洞察"));
        assertEquals(0, r2.promoted());
        verify(candidateRepo, never()).save(any());
    }

    // ==================== Batch 6 closeout: the AI decision request prepends the memory chain segment (segments 1A + 1C + 2D + 2E) ====================

    /** The knowledge_bridge AI decision prepends memoryChainContext to the request and keeps the original prompt behind it. */
    @Test
    void aiJudgeRequestPrependsMemoryChainContext() {
        PromptCatalog pts = mock(PromptCatalog.class);
        AiSpringChatGateway gateway = mock(AiSpringChatGateway.class);
        UsageMeter usage = mock(UsageMeter.class);
        ReflectionTestUtils.setField(service, "promptTemplateService", pts);
        ReflectionTestUtils.setField(service, "aiChatGateway", gateway);
        ReflectionTestUtils.setField(service, "usageLogService", usage);
        AiContextInjector injector = mock(AiContextInjector.class);
        when(injector.memoryChainContext(eq(PROJECT_ID), eq(CHAR_REF), any())).thenReturn("【World setting】青禾村【Who you are】族长");
        ReflectionTestUtils.setField(service, "aiContextInjector", injector);
        when(pts.render(anyLong(), anyLong(), anyString(), any())).thenReturn("prompt");
        when(pts.systemMessage(anyLong(), anyLong(), anyString(), any())).thenReturn("system");
        when(gateway.chatCompletion(anyLong(), anyLong(), any(), any(AiChatRequest.class)))
                .thenReturn(new AiChatResult("{\"knowledge_candidates\":[]}", "test-model", 100, 50, 150, 1L));
        when(candidateRepo.findByProjectIdAndCharacterRefAndStatus(PROJECT_ID, CHAR_REF,
                KnowledgeCandidate.STATUS_PROMOTED)).thenReturn(List.of());
        when(docRepo.findByProjectIdOrderByIdAsc(PROJECT_ID)).thenReturn(List.of());

        service.extractAndPromote(PROJECT_ID, CHAR_REF, 1L, "角色档案", List.of("洞察一"));

        ArgumentCaptor<AiChatRequest> cap = ArgumentCaptor.forClass(AiChatRequest.class);
        verify(gateway).chatCompletion(anyLong(), anyLong(), any(), cap.capture());
        String user = cap.getValue().messages().get(1).content();
        assertTrue(user.startsWith("【World setting】青禾村"), "前置记忆链段位 1A：" + user);
        assertTrue(user.endsWith("\n\nprompt"), "原始提示保留在后：" + user);
    }
}
