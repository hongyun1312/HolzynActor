package com.holzyn.actor.domain.growth.evolution;

import com.holzyn.actor.shared.dto.ai.AiChatRequest;
import com.holzyn.actor.shared.dto.ai.AiChatResult;
import com.holzyn.actor.shared.dto.character.NpcDiagnosticView;
import com.holzyn.actor.shared.port.character.CharacterCommandPort;
import com.holzyn.actor.shared.port.character.NpcDiagnosticsPort;
import com.holzyn.actor.ai.decision.gate.DecisionGate;
import com.holzyn.actor.ai.decision.gate.DecisionScenes;
import com.holzyn.actor.ai.spring.AiSpringChatGateway;
import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.domain.agent.context.AiContextInjector;
import com.holzyn.actor.domain.growth.config.GrowthProperties;
import com.holzyn.actor.domain.growth.mask.MaskService;
import com.holzyn.actor.domain.growth.metrics.GrowthMetricsService;
import com.holzyn.actor.domain.growth.persona.PersonaDims;
import com.holzyn.actor.domain.growth.persona.PersonaJson;
import com.holzyn.actor.domain.growth.persona.PersonaProfile;
import com.holzyn.actor.domain.growth.persona.service.PersonaRevisionService;
import com.holzyn.actor.domain.growth.stage.GrowthStage;
import com.holzyn.actor.shared.dto.decision.ChoiceVerdictView;
import com.holzyn.actor.shared.dto.decision.PersonaShiftVerdictView;
import com.holzyn.actor.shared.dto.decision.ScoreVerdictView;
import com.holzyn.actor.shared.port.decision.DecisionGatePort;
import com.holzyn.actor.shared.port.PromptCatalog;
import com.holzyn.actor.shared.port.UsageMeter;
import com.holzyn.actor.domain.world.service.WorldClockService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests of the personality evolution engine, acceptance points 1, 2 and 6 of O6 track G3.
 *
 * The acceptance rules are as follows. Point 1, truncation: a single shift is hard-clamped to the stage limit, which is
 * 0 for INFANT, then 0.20 for adolescents and 0.10 for adults, valueWeights to a magnitude of 0.05, and the lifetime
 * cumulative absolute delta stays within 0.30, shrinking by stage. Point 2, the evidence chain: every shift is written
 * to actor_growth_shift_log, its evidence_json holds the evidence summary that triggered the evaluation, namely
 * totalScore and the entry ids, and ai_reason holds the AI rationale, so the shift can be traced back. Point 6, the
 * downstream broadcast: a single absolute delta above minorShiftAlert, 0.08 by default, is pushed as the
 * npc:personality_shift SSE event, while a minor shift is not broadcast.
 *
 * The growth round of change 148 replaced the character fixture with NpcDiagnosticView and rewrote the write-back
 * assertion from inspecting a mutated entity to capturing the arguments of CharacterCommandPort.applyPersona and parsing
 * the JSON they carry. The view being immutable forces read-modify-write to close inside a single write call, which is
 * exactly the production path, as each round rereads the row from the port.
 */
@ExtendWith(MockitoExtension.class)
class PersonalityShiftServiceTest {

    @Mock
    private NpcDiagnosticsPort npcDiagnosticsPort;
    @Mock
    private CharacterCommandPort characterCommandPort;
    @Mock
    private GrowthShiftLogRepository shiftLogRepository;
    @Mock
    private ShiftEvidenceCollector evidenceCollector;
    @Mock
    private GrowthMetricsService growthMetrics;
    @Mock
    private MaskService maskService;
    @Mock
    private PromptCatalog promptTemplateService;
    @Mock
    private AiSpringChatGateway aiChatGateway;
    @Mock
    private IdentityPort currentUserProvider;
    @Mock
    private UsageMeter usageLogService;
    @Mock
    private WorldClockService worldClockService;
    @Mock
    private PersonaRevisionService personaRevisionService;
    @Mock
    private com.holzyn.actor.shared.port.map.SandboxSsePort sandboxSseHub;

    private GrowthProperties properties;
    private PersonalityShiftService service;

    @BeforeEach
    void setUp() {
        properties = new GrowthProperties();
        service = new PersonalityShiftService(npcDiagnosticsPort, characterCommandPort, shiftLogRepository,
                evidenceCollector, properties, growthMetrics, maskService, promptTemplateService, aiChatGateway,
                currentUserProvider, usageLogService, worldClockService, personaRevisionService, sandboxSseHub);
        com.holzyn.actor.testsupport.PortStubs.fill(service);
    }

    private NpcDiagnosticView ch(Long id, String stage) {
        return view(id, stage, null, null);
    }

    /** A profile carrying dimensions 4 OCEAN and 5 valueWeights, with openness at 0.50 and the clan value at 0.60, at version 1. */
    private NpcDiagnosticView chWithPersona(Long id, String stage) {
        PersonaProfile p = PersonaProfile.empty(1L, id);
        PersonaDims.Ocean ocean = new PersonaDims.Ocean();
        ocean.setOpenness(0.50);
        ocean.setConscientiousness(0.50);
        ocean.setExtraversion(0.50);
        ocean.setAgreeableness(0.50);
        ocean.setNeuroticism(0.50);
        p.getDims().setPersonality(new PersonaDims.Personality());
        p.getDims().getPersonality().setOcean(ocean);
        p.getDims().setValues(new PersonaDims.Values());
        p.getDims().getValues().getValueWeights().put("宗族", 0.60);
        return view(id, stage, PersonaJson.write(p), 1);
    }

    private NpcDiagnosticView view(Long id, String stage, String personaJson, Integer personaVersion) {
        return new NpcDiagnosticView(id, 1L, "测试角色", "special", null, null, null, null,
                null, null, null, null, 30, null, stage, null, null, null, null, personaVersion,
                personaJson, null, null, null, null, null, null);
    }

    private ShiftEvidenceCollector.CollectResult sufficientEvidence() {
        return new ShiftEvidenceCollector.CollectResult(20.0,
                List.of(new ShiftEvidenceCollector.Evidence("l2:9", "event", "当众受辱后强作镇定", 4, 8.0)));
    }

    // ==================== Acceptance 1: programmatic truncation ====================

    @Test
    @DisplayName("验收①：INFANT 单次偏移上限 0（婴儿人格不变）")
    void truncateInfantZero() {
        NpcDiagnosticView infant = ch(1L, GrowthStage.INFANT.name());
        assertEquals(0.0, service.truncate(1L, infant, "ocean", "openness", 0.3), 0.0001);
        assertEquals(0.0, service.truncate(1L, infant, "ocean", "openness", -0.3), 0.0001);
    }

    @Test
    @DisplayName("验收①：成年 OCEAN 单次上限 min(阶段 0.10, 配置 0.10)=0.10")
    void truncateAdultOceanCap() {
        NpcDiagnosticView adult = chWithPersona(2L, GrowthStage.PRIME.name());
        assertEquals(0.10, service.truncate(1L, adult, "ocean", "openness", 0.5), 0.0001);
        assertEquals(-0.10, service.truncate(1L, adult, "ocean", "openness", -0.5), 0.0001);
    }

    @Test
    @DisplayName("验收①：valueWeights 单次 ±0.05（价值观更刚性，每次只微调）")
    void truncateValuesCap() {
        NpcDiagnosticView adult = chWithPersona(3L, GrowthStage.PRIME.name());
        assertEquals(0.05, service.truncate(1L, adult, "values", "宗族", 0.3), 0.0001);
        assertEquals(-0.05, service.truncate(1L, adult, "values", "宗族", -0.3), 0.0001);
    }

    @Test
    @DisplayName("验收①：生命周期累计 |ΣΔ| ≤ 阶段累计上限（成年 0.30；已累计 0.25 → 本次最多 0.05）")
    void truncateCumulativeCap() {
        NpcDiagnosticView adult = chWithPersona(4L, GrowthStage.PRIME.name());
        GrowthShiftLog l1 = new GrowthShiftLog();
        l1.setDim("ocean");
        l1.setField("openness");
        l1.setDelta(0.15);
        GrowthShiftLog l2 = new GrowthShiftLog();
        l2.setDim("ocean");
        l2.setField("openness");
        l2.setDelta(0.10);
        when(shiftLogRepository.findTop200ByProjectIdAndNpcRefOrderByIdDesc(1L, "npc:4"))
                .thenReturn(List.of(l2, l1));
        // 0.25 has already accumulated, leaving 0.05
        assertEquals(0.05, service.truncate(1L, adult, "ocean", "openness", 0.5), 0.0001);
        // The cap of 0.30 accumulated is already reached, so the allowance is 0
        GrowthShiftLog l3 = new GrowthShiftLog();
        l3.setDim("ocean");
        l3.setField("openness");
        l3.setDelta(0.05);
        when(shiftLogRepository.findTop200ByProjectIdAndNpcRefOrderByIdDesc(1L, "npc:4"))
                .thenReturn(List.of(l3, l2, l1));
        assertEquals(0.0, service.truncate(1L, adult, "ocean", "openness", 0.5), 0.0001);
    }

    @Test
    @DisplayName("验收①：不同字段的累计互不干扰（extraversion 未累计 → 满额 0.10）")
    void truncateCumulativePerField() {
        NpcDiagnosticView adult = chWithPersona(5L, GrowthStage.PRIME.name());
        GrowthShiftLog l1 = new GrowthShiftLog();
        l1.setDim("ocean");
        l1.setField("openness");
        l1.setDelta(0.25);
        when(shiftLogRepository.findTop200ByProjectIdAndNpcRefOrderByIdDesc(1L, "npc:5"))
                .thenReturn(List.of(l1));
        assertEquals(0.10, service.truncate(1L, adult, "ocean", "extraversion", 0.5), 0.0001);
    }

    // ==================== Acceptance 2 and 6: the whole flow, from evidence through AI and truncation to the ledger and the broadcast ====================

    @Test
    @DisplayName("验收②⑥：AI 判定偏移 0.20 → 截断 0.10 → 写回档案（版本+1）+ shift_log 证据链 + |Δ|>0.08 下行")
    void assessAppliesShiftAndPublishes() {
        NpcDiagnosticView adult = chWithPersona(6L, GrowthStage.PRIME.name());
        when(npcDiagnosticsPort.characterOf(6L)).thenReturn(adult);
        when(shiftLogRepository.lastAssessedGameSecond(1L, "npc:6")).thenReturn(null);
        when(evidenceCollector.collect(eq(1L), eq("npc:6"), any(), eq(1_000_000L), eq(6.0), eq(20)))
                .thenReturn(sufficientEvidence());
        when(currentUserProvider.currentUserId()).thenReturn(1L);
        when(promptTemplateService.render(eq(1L), eq(1L), eq(PersonalityShiftService.SCENE_SHIFT_EVAL), any()))
                .thenReturn("评估提示");
        when(promptTemplateService.systemMessage(eq(1L), eq(1L), eq(PersonalityShiftService.SCENE_SHIFT_EVAL), any()))
                .thenReturn("");
        when(aiChatGateway.chatCompletion(eq(1L), eq(1L), any(), any(AiChatRequest.class)))
                .thenReturn(new AiChatResult(
                        "{\"shifts\":[{\"dim\":\"ocean\",\"field\":\"openness\",\"delta\":0.2,"
                                + "\"why\":\"长期隐忍后学会掩饰情绪\"}],\"summary\":\"更内敛\"}",
                        "test-model", 10, 5, 15, 67L));

        Map<String, Object> result = service.assess(1L, "npc:6", GrowthShiftLog.TRIGGER_MANUAL, 1_000_000L);

        assertNotNull(result);
        List<?> shifts = (List<?>) result.get("shifts");
        assertEquals(1, shifts.size());
        Map<?, ?> first = (Map<?, ?>) shifts.get(0);
        assertEquals("openness", first.get("field"));
        assertEquals(0.10, ((Number) first.get("delta")).doubleValue(), 0.0001); // after truncation
        // Write-back: openness rises from 0.50 to 0.60 and the version from 1 to 2
        ArgumentCaptor<String> personaJson = ArgumentCaptor.forClass(String.class);
        verify(characterCommandPort).applyPersona(eq(6L), personaJson.capture(), eq(2));
        PersonaProfile after = PersonaJson.readQuietly(personaJson.getValue());
        assertEquals(0.60, after.getDims().getPersonality().getOcean().getOpenness(), 0.0001);
        // The revision snapshot leaves a trail
        verify(personaRevisionService).snapshot(eq(1L), eq(6L), eq(2), eq(personaJson.getValue()), eq("evolution"),
                any(), eq(PersonalityShiftService.SCENE_SHIFT_EVAL), anyString());
        // Acceptance 2, the evidence chain in shift_log: evidence_json holds totalScore and the evidence ids, and
        // ai_reason holds the AI rationale
        ArgumentCaptor<GrowthShiftLog> captor = ArgumentCaptor.forClass(GrowthShiftLog.class);
        verify(shiftLogRepository).save(captor.capture());
        GrowthShiftLog log = captor.getValue();
        assertEquals("ocean", log.getDim());
        assertEquals("openness", log.getField());
        assertEquals(0.10, log.getDelta(), 0.0001);
        assertEquals("0.5000", log.getOldValue());
        assertEquals("0.6000", log.getNewValue());
        assertEquals("长期隐忍后学会掩饰情绪", log.getAiReason());
        assertEquals(GrowthShiftLog.SOURCE_AI, log.getSource());
        assertNotNull(log.getEvidenceJson());
        assertTrue(log.getEvidenceJson().contains("totalScore"));
        assertTrue(log.getEvidenceJson().contains("l2:9"));
        // Acceptance 6, a delta of 0.10 above 0.08, so the shift is broadcast
        verify(sandboxSseHub).publish(eq(1L), eq(com.holzyn.actor.shared.port.map.SandboxSsePort.EVENT_NPC_PERSONALITY_SHIFT),
                anyString());
        verify(growthMetrics).recordShiftAssessOk();
    }

    @Test
    @DisplayName("验收⑥：小幅偏移（|Δ|=0.05 ≤ 0.08）不下行")
    void smallShiftNoPublish() {
        NpcDiagnosticView adult = chWithPersona(7L, GrowthStage.PRIME.name());
        when(npcDiagnosticsPort.characterOf(7L)).thenReturn(adult);
        when(shiftLogRepository.lastAssessedGameSecond(1L, "npc:7")).thenReturn(null);
        when(evidenceCollector.collect(eq(1L), eq("npc:7"), any(), eq(2_000_000L), eq(6.0), eq(20)))
                .thenReturn(sufficientEvidence());
        when(currentUserProvider.currentUserId()).thenReturn(1L);
        when(promptTemplateService.render(eq(1L), eq(1L), eq(PersonalityShiftService.SCENE_SHIFT_EVAL), any()))
                .thenReturn("评估提示");
        when(promptTemplateService.systemMessage(eq(1L), eq(1L), eq(PersonalityShiftService.SCENE_SHIFT_EVAL), any()))
                .thenReturn("");
        when(aiChatGateway.chatCompletion(eq(1L), eq(1L), any(), any(AiChatRequest.class)))
                .thenReturn(new AiChatResult(
                        "{\"shifts\":[{\"dim\":\"ocean\",\"field\":\"agreeableness\",\"delta\":0.05,"
                                + "\"why\":\"温和了些\"}],\"summary\":\"略\"}",
                        "test-model", 10, 5, 15, 67L));

        Map<String, Object> result = service.assess(1L, "npc:7", GrowthShiftLog.TRIGGER_MANUAL, 2_000_000L);

        assertNotNull(result);
        Map<?, ?> first = (Map<?, ?>) ((List<?>) result.get("shifts")).get(0);
        assertEquals(0.05, ((Number) first.get("delta")).doubleValue(), 0.0001);
        verify(sandboxSseHub, never()).publish(eq(1L),
                eq(com.holzyn.actor.shared.port.map.SandboxSsePort.EVENT_NPC_PERSONALITY_SHIFT), anyString());
    }

    @Test
    @DisplayName("证据不足（总分 < 6.0）：本轮跳过，零 AI 调用，零偏移")
    void insufficientEvidenceSkips() {
        NpcDiagnosticView adult = chWithPersona(8L, GrowthStage.PRIME.name());
        when(npcDiagnosticsPort.characterOf(8L)).thenReturn(adult);
        when(shiftLogRepository.lastAssessedGameSecond(1L, "npc:8")).thenReturn(null);
        when(evidenceCollector.collect(eq(1L), eq("npc:8"), any(), eq(3_000_000L), eq(6.0), eq(20)))
                .thenReturn(new ShiftEvidenceCollector.CollectResult(2.0, List.of()));

        Map<String, Object> result = service.assess(1L, "npc:8", GrowthShiftLog.TRIGGER_MANUAL, 3_000_000L);

        assertNotNull(result);
        assertEquals("evidence_insufficient", result.get("skipped"));
        verify(aiChatGateway, never()).chatCompletion(any(), any(), any(), any());
        verify(shiftLogRepository, never()).save(any());
    }

    // ==================== N5 persona_shift gate: sharp adoption, otherwise the call escalates to Qwen ====================

    /** Injects a mock of the judge port through field injection, leaving the constructor unchanged. */
    private DecisionGatePort injectGate() {
        DecisionGatePort gate = org.mockito.Mockito.mock(DecisionGatePort.class);
        org.springframework.test.util.ReflectionTestUtils.setField(service, "decisionGate", gate);
        return gate;
    }

    @Test
    @DisplayName("N5 persona_shift：决策模型 尖锐采纳（强度 3 + 正向）→ 三维偏移落账，零 Qwen 调用")
    void decisionAdoptedAppliesShifts() {
        DecisionGatePort gate = injectGate();
        when(gate.judgePersonaShift(eq(1L), eq(9L), any())).thenReturn(new PersonaShiftVerdictView(true,
                new ScoreVerdictView(true, true, 3, 2.6),
                new ChoiceVerdictView(true, true, "positive", List.of())));

        NpcDiagnosticView adult = chWithPersona(9L, GrowthStage.PRIME.name());
        when(npcDiagnosticsPort.characterOf(9L)).thenReturn(adult);
        when(shiftLogRepository.lastAssessedGameSecond(1L, "npc:9")).thenReturn(null);
        when(evidenceCollector.collect(eq(1L), eq("npc:9"), any(), eq(1_000_000L), eq(6.0), eq(20)))
                .thenReturn(sufficientEvidence());

        Map<String, Object> result = service.assess(1L, "npc:9", GrowthShiftLog.TRIGGER_MANUAL, 1_000_000L);

        assertNotNull(result);
        List<?> shifts = (List<?>) result.get("shifts");
        assertEquals(3, shifts.size(), "强度 3 + 正向 → 外向/宜人 ↑、神经质 ↓ 三维偏移");
        verify(aiChatGateway, never()).chatCompletion(any(), any(), any(), any());
        // Three dimensions written back: extraversion and agreeableness rise from 0.50 to 0.55 while neuroticism falls
        // from 0.50 to 0.45, a magnitude of 0.05 that equals SHIFT_MAG_LEVEL3
        ArgumentCaptor<String> personaJson = ArgumentCaptor.forClass(String.class);
        verify(characterCommandPort).applyPersona(eq(9L), personaJson.capture(), eq(2));
        PersonaProfile after = PersonaJson.readQuietly(personaJson.getValue());
        assertEquals(0.55, after.getDims().getPersonality().getOcean().getExtraversion(), 0.0001);
        assertEquals(0.55, after.getDims().getPersonality().getOcean().getAgreeableness(), 0.0001);
        assertEquals(0.45, after.getDims().getPersonality().getOcean().getNeuroticism(), 0.0001);
        verify(growthMetrics).recordShiftAssessOk();
    }

    @Test
    @DisplayName("N5 persona_shift：决策模型 采纳但证据弱（强度 1）→ 明确判定无偏移，不记失败指标、零 Qwen")
    void decisionAdoptedWeakEvidenceNoShift() {
        DecisionGatePort gate = injectGate();
        when(gate.judgePersonaShift(eq(1L), eq(10L), any())).thenReturn(new PersonaShiftVerdictView(true,
                new ScoreVerdictView(true, true, 1, 0.8),
                new ChoiceVerdictView(true, true, "unclear", List.of())));

        NpcDiagnosticView adult = chWithPersona(10L, GrowthStage.PRIME.name());
        when(npcDiagnosticsPort.characterOf(10L)).thenReturn(adult);
        when(shiftLogRepository.lastAssessedGameSecond(1L, "npc:10")).thenReturn(null);
        when(evidenceCollector.collect(eq(1L), eq("npc:10"), any(), eq(1_000_000L), eq(6.0), eq(20)))
                .thenReturn(sufficientEvidence());

        Map<String, Object> result = service.assess(1L, "npc:10", GrowthShiftLog.TRIGGER_MANUAL, 1_000_000L);

        assertNotNull(result);
        assertEquals("decision_no_shift", result.get("fallback"));
        assertEquals(List.of(), result.get("shifts"));
        verify(aiChatGateway, never()).chatCompletion(any(), any(), any(), any());
        verify(growthMetrics, never()).recordShiftAssessFail();
        // A zero shift still leaves a trail, in the _noop row
        org.mockito.ArgumentCaptor<GrowthShiftLog> captor =
                org.mockito.ArgumentCaptor.forClass(GrowthShiftLog.class);
        verify(shiftLogRepository).save(captor.capture());
        assertEquals("_noop", captor.getValue().getField());
    }

    @Test
    @DisplayName("N5 persona_shift：分布不尖锐（升级）→ 升 Qwen 深度判定（沿既有 AI 路径）")
    void decisionEscalatedFallsThroughToQwen() {
        DecisionGatePort gate = injectGate();
        when(gate.judgePersonaShift(eq(1L), eq(11L), any())).thenReturn(new PersonaShiftVerdictView(true,
                ScoreVerdictView.rejected(), ChoiceVerdictView.rejected()));

        NpcDiagnosticView adult = chWithPersona(11L, GrowthStage.PRIME.name());
        when(npcDiagnosticsPort.characterOf(11L)).thenReturn(adult);
        when(shiftLogRepository.lastAssessedGameSecond(1L, "npc:11")).thenReturn(null);
        when(evidenceCollector.collect(eq(1L), eq("npc:11"), any(), eq(1_000_000L), eq(6.0), eq(20)))
                .thenReturn(sufficientEvidence());
        when(currentUserProvider.currentUserId()).thenReturn(1L);
        when(promptTemplateService.render(eq(1L), eq(1L), eq(PersonalityShiftService.SCENE_SHIFT_EVAL), any()))
                .thenReturn("评估提示");
        when(promptTemplateService.systemMessage(eq(1L), eq(1L), eq(PersonalityShiftService.SCENE_SHIFT_EVAL), any()))
                .thenReturn("");
        when(aiChatGateway.chatCompletion(eq(1L), eq(1L), any(), any(AiChatRequest.class)))
                .thenReturn(new AiChatResult(
                        "{\"shifts\":[{\"dim\":\"ocean\",\"field\":\"openness\",\"delta\":0.04,"
                                + "\"why\":\"升级重问后确认\"}],\"summary\":\"略\"}",
                        "test-model", 10, 5, 15, 67L));

        Map<String, Object> result = service.assess(1L, "npc:11", GrowthShiftLog.TRIGGER_MANUAL, 1_000_000L);

        assertNotNull(result);
        assertEquals(1, ((List<?>) result.get("shifts")).size());
        verify(aiChatGateway).chatCompletion(eq(1L), eq(1L), any(), any(AiChatRequest.class));
    }

    // ==================== Batch 6 wrap-up: sections 1A, 1C, 2D and 2E prepended to the AI shift evaluation request ====================

    /** The growth_persona_shift_eval AI evaluation is prefixed with the memoryChainContext, the character reference and the game moment, while the original prompt stays behind it. */
    @Test
    void aiAssessRequestPrependsMemoryChainContext() {
        AiContextInjector injector = org.mockito.Mockito.mock(AiContextInjector.class);
        when(injector.memoryChainContext(eq(1L), eq("npc:6"), any())).thenReturn("【World setting】青禾村【Who you are】族长");
        org.springframework.test.util.ReflectionTestUtils.setField(service, "agentContext",
                com.holzyn.actor.testsupport.ViewFixtures.contextPort(injector));
        NpcDiagnosticView adult = chWithPersona(6L, GrowthStage.PRIME.name());
        when(npcDiagnosticsPort.characterOf(6L)).thenReturn(adult);
        when(shiftLogRepository.lastAssessedGameSecond(1L, "npc:6")).thenReturn(null);
        when(evidenceCollector.collect(eq(1L), eq("npc:6"), any(), eq(1_000_000L), eq(6.0), eq(20)))
                .thenReturn(sufficientEvidence());
        when(currentUserProvider.currentUserId()).thenReturn(1L);
        when(promptTemplateService.render(eq(1L), eq(1L), eq(PersonalityShiftService.SCENE_SHIFT_EVAL), any()))
                .thenReturn("评估提示");
        when(promptTemplateService.systemMessage(eq(1L), eq(1L), eq(PersonalityShiftService.SCENE_SHIFT_EVAL), any()))
                .thenReturn("");
        when(aiChatGateway.chatCompletion(eq(1L), eq(1L), any(), any(AiChatRequest.class)))
                .thenReturn(new AiChatResult("{\"shifts\":[],\"summary\":\"无偏移\"}", "test-model", 10, 5, 15, 67L));

        service.assess(1L, "npc:6", GrowthShiftLog.TRIGGER_MANUAL, 1_000_000L);

        ArgumentCaptor<AiChatRequest> cap = ArgumentCaptor.forClass(AiChatRequest.class);
        verify(aiChatGateway).chatCompletion(eq(1L), eq(1L), any(), cap.capture());
        String user = cap.getValue().messages().get(1).content();
        assertTrue(user.startsWith("【World setting】青禾村"), "前置记忆链段位 1A：" + user);
        assertTrue(user.endsWith("\n\n评估提示"), "原始提示保留在后：" + user);
    }
}
