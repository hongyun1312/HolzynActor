package com.holzyn.actor.domain.agent.learning;

import com.holzyn.actor.shared.dto.growth.AbilityView;
import com.holzyn.actor.shared.dto.ai.AiChatRequest;
import com.holzyn.actor.shared.dto.ai.AiChatResult;
import com.holzyn.actor.shared.dto.growth.SelfEfficacyEntryView;
import com.holzyn.actor.shared.dto.growth.SkillEntryView;
import com.holzyn.actor.shared.port.AiGateway;
import com.holzyn.actor.domain.agent.context.AiContextInjector;
import com.holzyn.actor.domain.debug.service.AiCallContext;
import com.holzyn.actor.domain.debug.service.AiCallTrace;
import com.holzyn.actor.shared.port.PromptCatalog;
import com.holzyn.actor.shared.port.UsageMeter;
import com.holzyn.actor.shared.port.growth.PersonaPort;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for the capability self-assessment card of SelfEfficacyService (P1 item 1-2).
 *
 * It verifies the gate (switch, missing arguments, missing persona), the AI judgement (changed true or false, parse
 * failure and fail-open), the write-back (the merge semantics belong to the applySelfEfficacy contract, so this class
 * only verifies the deltas and the source marker handed to it), domain cleaning (out-of-range domains are dropped), and
 * the trace target (stepType=self_efficacy with a ref prefix).
 *
 * Since persona reads and writes go through PersonaPort: the read side is abilityOf, a flat AbilityView, and the
 * write side is applySelfEfficacy with the deltas, the overall self-assessment and the source. Keeping the other domains
 * during the merge is the responsibility of the provider, PersonaPortAdapter, so these tests only assert that an
 * out-of-range domain is never handed over.
 */
class SelfEfficacyServiceTest {

    private final Consumer<AiCallTrace>[] capturedSink = new Consumer[1];
    private final List<AiCallTrace> traces = new ArrayList<>();

    private SelfEfficacyService service;
    private PromptCatalog promptTemplateService;
    private AiGateway aiChatGateway;
    private UsageMeter usageLogService;
    private PersonaPort personaService;

    @BeforeEach
    void setUp() {
        service = new SelfEfficacyService();
        promptTemplateService = mock(PromptCatalog.class);
        aiChatGateway = mock(AiGateway.class);
        usageLogService = mock(UsageMeter.class);
        personaService = mock(PersonaPort.class);
        ReflectionTestUtils.setField(service, "promptTemplateService", promptTemplateService);
        ReflectionTestUtils.setField(service, "aiChatGateway", aiChatGateway);
        ReflectionTestUtils.setField(service, "usageLogService", usageLogService);
        ReflectionTestUtils.setField(service, "personaService", personaService);
        // the trace of the agent domain goes through AgentCallContext and TraceContextPort; once the real adapter
        // is bound, the existing capture path through AiCallContext.setSink keeps working, whereas recordStep is a
        // no-op while the context is unbound.
        com.holzyn.actor.domain.agent.context.AgentCallContext.bind(
                com.holzyn.actor.testsupport.ViewFixtures.traceContext());
        com.holzyn.actor.testsupport.PortStubs.fill(service);
    }

    @AfterEach
    void tearDown() {
        AiCallContext.setSink(null);
        com.holzyn.actor.domain.agent.context.AgentCallContext.bind(null);
    }

    private void captureTraces() {
        capturedSink[0] = traces::add;
        AiCallContext.setSink(capturedSink[0]);
    }

    /** Filters out the capability self-assessment step traces, which use stepType=self_efficacy. */
    private List<AiCallTrace> selfEfficacyTraces() {
        return traces.stream().filter(t -> SelfEfficacyService.STEP_TYPE_SELF_EFFICACY.equals(t.getStepType())).toList();
    }

    /** Builds an ability view holding the self-assessment, the overall self-assessment and the skill proficiency. */
    private AbilityView ability(Map<String, Integer> selfEfficacy, String comment, Map<String, Double> skills) {
        List<SelfEfficacyEntryView> se = new ArrayList<>();
        if (selfEfficacy != null) {
            selfEfficacy.forEach((k, v) -> se.add(new SelfEfficacyEntryView(k, v)));
        }
        List<SkillEntryView> sk = new ArrayList<>();
        if (skills != null) {
            skills.forEach((k, v) -> sk.add(new SkillEntryView(k, v)));
        }
        return new AbilityView(sk, se, comment);
    }

    /** The persona exists and the ability view is given; both read-side verbs must be stubbed, since the code first checks whether a persona exists and then fetches the abilities. */
    private void stubPersona(Map<String, Integer> selfEfficacy, String comment, Map<String, Double> skills) {
        when(personaService.latestPersonaJson(1L)).thenReturn(Optional.of("{\"schema_version\":2}"));
        when(personaService.abilityOf(1L)).thenReturn(ability(selfEfficacy, comment, skills));
    }

    /** Stubs the AI judgement gateway to return the given JSON, with render and system already stubbed. */
    private void stubVerdict(String json) throws Exception {
        when(promptTemplateService.render(anyLong(), eq(100L), eq(SelfEfficacyService.SCENE_SELF_EFFICACY_UPDATE), any()))
                .thenReturn("prompt");
        when(promptTemplateService.systemMessage(anyLong(), eq(100L), eq(SelfEfficacyService.SCENE_SELF_EFFICACY_UPDATE), any()))
                .thenReturn("你只输出严格的 JSON 对象，不输出任何其他文字。");
        when(aiChatGateway.chatCompletion(anyLong(), eq(100L), any(), any(AiChatRequest.class)))
                .thenReturn(new AiChatResult(json, "qwen", 100, 50, 150, 0, 100, 1L));
    }

    private Map<String, Integer> seOf(Object... kv) {
        Map<String, Integer> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            m.put(String.valueOf(kv[i]), Integer.parseInt(String.valueOf(kv[i + 1])));
        }
        return m;
    }

    private Map<String, Double> skillsOf(Object... kv) {
        Map<String, Double> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            m.put(String.valueOf(kv[i]), Double.parseDouble(String.valueOf(kv[i + 1])));
        }
        return m;
    }

    // ==================== Gate ====================

    @Test
    void disabledSkips() {
        ReflectionTestUtils.setField(service, "enabled", false);
        service.maybeAdjustFromReflection(100L, "npc:1", "反思上下文");
        verify(personaService, never()).latestPersonaJson(anyLong());
    }

    @Test
    void missingParamsSkip() {
        service.maybeAdjustFromReflection(null, "npc:1", "反思上下文");
        service.maybeAdjustFromReflection(100L, null, "反思上下文");
        service.maybeAdjustFromReflection(100L, "npc:1", null);
        service.maybeAdjustFromReflection(100L, "npc:1", "   ");
        verify(personaService, never()).latestPersonaJson(anyLong());
    }

    @Test
    void personaServiceNotWiredSkips() {
        ReflectionTestUtils.setField(service, "personaService", null);
        service.maybeAdjustFromReflection(100L, "npc:1", "反思上下文");
        // Passing means no exception was thrown, since an unwired dependency degrades.
    }

    @Test
    void noPersonaSkips() {
        when(personaService.latestPersonaJson(1L)).thenReturn(Optional.empty());
        service.maybeAdjustFromReflection(100L, "npc:1", "反思上下文");
        verify(personaService, never()).applySelfEfficacy(anyLong(), any(), any(), anyString());
    }

    // ==================== AI judgement and write-back ====================

    @Test
    void changedTrueWritesBackMerged() throws Exception {
        captureTraces();
        stubPersona(seOf("农事", 4, "算账", 3), "农活是把好手", skillsOf("农事", 8.0, "算账", 5.0));
        // AI judgement: farming drops from 4 to 3 after a recent mishap in the field, accounting stays at 3, and a new
        // domain already present in skills, bookkeeping, is set to 4.
        stubVerdict("{\"self_efficacy\":{\"农事\":3,\"算账\":3,\"记账\":4},\"self_comment\":\"种地马虎，记性还行\","
                + "\"changed\":true,\"reason\":\"田里出岔子，记账被夸\"}");
        when(personaService.applySelfEfficacy(eq(1L), any(), any(), eq(SelfEfficacyService.SOURCE_SELF_EFFICACY)))
                .thenReturn(5);

        service.maybeAdjustFromReflection(100L, "npc:1", "反思：近日田里走了神，被邻人指出农时误判");

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<SelfEfficacyEntryView>> updCaptor = ArgumentCaptor.forClass(List.class);
        verify(personaService).applySelfEfficacy(eq(1L), updCaptor.capture(),
                eq("种地马虎，记性还行"), eq(SelfEfficacyService.SOURCE_SELF_EFFICACY));
        Map<String, Integer> sent = new LinkedHashMap<>();
        updCaptor.getValue().forEach(e -> sent.put(e.domain(), e.value()));
        // Delta semantics: only the domains returned by the AI are updated, and an out-of-range domain, one that is
        // neither in the current self-assessment nor in skills, is dropped.
        assertEquals(3, sent.get("农事"), "农事 4→3");
        assertEquals(3, sent.get("算账"), "算账维持 3");
        assertFalse(sent.containsKey("记账"), "记账不在当前自评也不在 skills——越界领域按铁律丢弃");
        // Trace: marked as adjusted, with a ref prefix.
        List<AiCallTrace> seTraces = selfEfficacyTraces();
        assertTrue(seTraces.stream().anyMatch(t -> t.getContent() != null
                        && t.getContent().startsWith("ref=npc:1 ") && t.getContent().contains("已微调")),
                "应写已微调 trace（ref 前缀）");
    }

    @Test
    void changedFalseKeepsCurrent() throws Exception {
        captureTraces();
        stubPersona(seOf("农事", 4), "农活是把好手", skillsOf("农事", 8.0));
        stubVerdict("{\"self_efficacy\":{\"农事\":4},\"self_comment\":\"农活是把好手\","
                + "\"changed\":false,\"reason\":\"近期无相关经历\"}");

        service.maybeAdjustFromReflection(100L, "npc:1", "反思：无特别之事");

        verify(personaService, never()).applySelfEfficacy(anyLong(), any(), any(), anyString());
        List<AiCallTrace> seTraces = selfEfficacyTraces();
        assertTrue(seTraces.stream().anyMatch(t -> t.getContent() != null && t.getContent().contains("changed=false")),
                "应写 changed=false trace");
    }

    @Test
    void aiFailureFailsOpen() throws Exception {
        stubPersona(seOf("农事", 4), "农活是把好手", skillsOf("农事", 8.0));
        when(promptTemplateService.render(anyLong(), eq(100L), eq(SelfEfficacyService.SCENE_SELF_EFFICACY_UPDATE), any()))
                .thenReturn("prompt");
        when(promptTemplateService.systemMessage(anyLong(), eq(100L), eq(SelfEfficacyService.SCENE_SELF_EFFICACY_UPDATE), any()))
                .thenReturn("sys");
        when(aiChatGateway.chatCompletion(anyLong(), eq(100L), any(), any(AiChatRequest.class)))
                .thenThrow(new RuntimeException("网关超时"));

        service.maybeAdjustFromReflection(100L, "npc:1", "反思上下文");

        verify(personaService, never()).applySelfEfficacy(anyLong(), any(), any(), anyString());
    }

    @Test
    void invalidVerdictFailsOpen() throws Exception {
        stubPersona(seOf("农事", 4), null, skillsOf("农事", 8.0));
        stubVerdict("这不是 JSON");
        service.maybeAdjustFromReflection(100L, "npc:1", "反思上下文");
        verify(personaService, never()).applySelfEfficacy(anyLong(), any(), any(), anyString());
    }

    // ==================== Batch 6 wrap-up: the AI judgement request is prefixed with the memory chain segments (1A, 1C, 2D and 2E) ====================

    /** The self_efficacy_update AI judgement prefixes the request with memoryChainContext and keeps the original prompt after it. */
    @Test
    void aiJudgeRequestPrependsMemoryChainContext() throws Exception {
        AiContextInjector injector = mock(AiContextInjector.class);
        when(injector.memoryChainContext(eq(100L), eq("npc:1"), any())).thenReturn("【World setting】青禾村【Who you are】农妇");
        ReflectionTestUtils.setField(service, "aiContextInjector", injector);
        stubPersona(seOf("农事", 4), "农活是把好手", skillsOf("农事", 8.0));
        stubVerdict("{\"self_efficacy\":{\"农事\":4},\"self_comment\":\"农活是把好手\","
                + "\"changed\":false,\"reason\":\"近期无相关经历\"}");

        service.maybeAdjustFromReflection(100L, "npc:1", "反思：近日田里走了神");

        ArgumentCaptor<AiChatRequest> cap = ArgumentCaptor.forClass(AiChatRequest.class);
        verify(aiChatGateway).chatCompletion(anyLong(), eq(100L), any(), cap.capture());
        String user = cap.getValue().messages().get(1).content();
        assertTrue(user.startsWith("【World setting】青禾村"), "前置记忆链段位 1A：" + user);
        assertTrue(user.endsWith("\n\nprompt"), "原始提示保留在后：" + user);
    }

    /** Without the injector wired up, which is the fail-open path, the AI request goes out as is, with no segment prefix. */
    @Test
    void aiJudgeRequestNoPrefixWhenInjectorMissing() throws Exception {
        stubPersona(seOf("农事", 4), "农活是把好手", skillsOf("农事", 8.0));
        stubVerdict("{\"self_efficacy\":{\"农事\":4},\"changed\":false,\"reason\":\"无\"}");

        service.maybeAdjustFromReflection(100L, "npc:1", "反思：无特别之事");

        ArgumentCaptor<AiChatRequest> cap = ArgumentCaptor.forClass(AiChatRequest.class);
        verify(aiChatGateway).chatCompletion(anyLong(), eq(100L), any(), cap.capture());
        assertEquals("prompt", cap.getValue().messages().get(1).content(), "未装配注入器 → 原样");
    }

    @Test
    void writeBackFailureFailsOpen() throws Exception {
        stubPersona(seOf("农事", 4), null, skillsOf("农事", 8.0));
        stubVerdict("{\"self_efficacy\":{\"农事\":3},\"self_comment\":\"种地马虎\","
                + "\"changed\":true,\"reason\":\"田里出岔子\"}");
        when(personaService.applySelfEfficacy(anyLong(), any(), any(), anyString()))
                .thenThrow(new RuntimeException("写库失败"));

        service.maybeAdjustFromReflection(100L, "npc:1", "反思上下文");
        // Passing means no exception was thrown, which is the fail-open path.
    }

    @Test
    void changedTrueButEmptyUpdateSkipsWrite() throws Exception {
        captureTraces();
        stubPersona(seOf("农事", 4), null, skillsOf("农事", 8.0));
        // changed=true but both the self-assessment and the comment are empty, so the AI produced nothing and the
        // write-back is skipped.
        stubVerdict("{\"self_efficacy\":{},\"self_comment\":\"\",\"changed\":true,\"reason\":\"无\"}");

        service.maybeAdjustFromReflection(100L, "npc:1", "反思上下文");

        verify(personaService, never()).applySelfEfficacy(anyLong(), any(), any(), anyString());
    }

    // ==================== Pure logic ====================

    @Test
    void parseVerdictNormal() {
        SelfEfficacyService.Verdict v = SelfEfficacyService.parseVerdict(
                "{\"self_efficacy\":{\"农事\":4,\"算账\":2},\"self_comment\":\"还行\","
                        + "\"changed\":true,\"reason\":\"田里顺手\"}");
        assertNotNull(v);
        assertTrue(v.changed());
        assertEquals(4, v.selfEfficacy().get("农事"));
        assertEquals(2, v.selfEfficacy().get("算账"));
        assertEquals("还行", v.selfComment());
        assertEquals("田里顺手", v.reason());
    }

    @Test
    void parseVerdictClampsScore() {
        SelfEfficacyService.Verdict v = SelfEfficacyService.parseVerdict(
                "{\"self_efficacy\":{\"农事\":9,\"算账\":0},\"changed\":true,\"reason\":\"x\"}");
        assertNotNull(v);
        assertEquals(5, v.selfEfficacy().get("农事"), "9 钳制到 5");
        assertEquals(1, v.selfEfficacy().get("算账"), "0 钳制到 1");
    }

    @Test
    void parseVerdictInvalidReturnsNull() {
        assertNull(SelfEfficacyService.parseVerdict(null));
        assertNull(SelfEfficacyService.parseVerdict("  "));
        assertNull(SelfEfficacyService.parseVerdict("abc"));
        // A legal object with no substance returns a Verdict with changed=false instead of counting as a parse failure.
        SelfEfficacyService.Verdict empty = SelfEfficacyService.parseVerdict("{\"changed\":\"x\"}");
        assertNotNull(empty);
        assertFalse(empty.changed());
        assertTrue(empty.selfEfficacy().isEmpty());
    }

    @Test
    void sanitizeDropsUnknownDomains() {
        Map<String, Integer> updates = seOf("农事", 4, "新编领域", 5);
        Map<String, Integer> current = seOf("农事", 3);
        Map<String, Integer> out = SelfEfficacyService.sanitize(updates, current, java.util.Set.of("农事"));
        assertEquals(1, out.size());
        assertEquals(4, out.get("农事"));
        assertFalse(out.containsKey("新编领域"), "越界领域（非当前自评/非 skills）必须丢弃");
    }

    @Test
    void sanitizeAllowsSkillDomains() {
        Map<String, Integer> updates = seOf("记账", 4);
        Map<String, Integer> current = seOf("农事", 3);
        Map<String, Integer> out = SelfEfficacyService.sanitize(updates, current, java.util.Set.of("记账"));
        assertEquals(4, out.get("记账"), "skills 领域允许新增");
    }
}
