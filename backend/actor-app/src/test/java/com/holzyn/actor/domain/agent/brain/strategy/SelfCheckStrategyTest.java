package com.holzyn.actor.domain.agent.brain.strategy;

import com.holzyn.actor.shared.dto.ai.AiChatRequest;
import com.holzyn.actor.shared.dto.ai.AiChatResult;
import com.holzyn.actor.ai.spring.AiSpringChatGateway;
import com.holzyn.actor.domain.agent.context.AgentCallContext;
import com.holzyn.actor.domain.debug.service.AiCallContext;
import com.holzyn.actor.domain.debug.service.AiCallTrace;
import com.holzyn.actor.domain.memory.common.ActorMemoryTypes;
import com.holzyn.actor.domain.memory.entity.ActorMemory;
import com.holzyn.actor.domain.memory.repository.ActorMemoryRepository;
import com.holzyn.actor.domain.npc.profile.entity.ActorCharacter;
import com.holzyn.actor.shared.port.PromptCatalog;
import com.holzyn.actor.shared.port.UsageMeter;
import com.holzyn.actor.domain.world.service.WorldClockService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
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
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for SelfCheckStrategy, the introspection versus behaviour consistency check, which is introspection
 * drift detection, candidate A.
 *
 * It verifies the gate (special NPC, non-programmatic tier, probability sampling and the reflection window), the
 * direct lookup of the latest reflection insight, the AI judgement (consistent, drift and fail-open degradation), the
 * trace target (stepType=self_check with a ref prefix), and the sideline semantics (applies is always false and decide
 * is always empty, so no decision is produced).
 */
class SelfCheckStrategyTest {

    private final Consumer<AiCallTrace>[] capturedSink = new Consumer[1];
    private final List<AiCallTrace> traces = new ArrayList<>();

    private SelfCheckStrategy strategy;
    private ActorMemoryRepository memoryRepository;
    private WorldClockService worldClockService;
    private PromptCatalog promptTemplateService;
    private AiSpringChatGateway aiChatGateway;
    private UsageMeter usageLogService;

    @BeforeEach
    void setUp() {
        strategy = new SelfCheckStrategy();
        // the sampling random stream is derived from the container random source through setter injection; the
        // test supplies a fixed stub so a sampling rate of 1.0 can still hit. Without injection the capability counts
        // as off and the check is always skipped.
        strategy.setDeterministicRandom(com.holzyn.actor.testsupport.ViewFixtures.fixedRandomSource());
        // the trace now goes out through AgentCallContext and TraceContextPort, and an unbound port is a
        // no-op. The transitional adapter is bound and delegates internally to AiCallContext, so the setSink below
        // receives the step rows.
        AgentCallContext.bind(new com.holzyn.actor.domain.ops.plugin.TraceContextPortAdapter());
        memoryRepository = mock(ActorMemoryRepository.class);
        worldClockService = mock(WorldClockService.class);
        promptTemplateService = mock(PromptCatalog.class);
        aiChatGateway = mock(AiSpringChatGateway.class);
        usageLogService = mock(UsageMeter.class);
        ReflectionTestUtils.setField(strategy, "memoryRepository",
                com.holzyn.actor.testsupport.ViewFixtures.memoryQueryPort(memoryRepository, null));
        ReflectionTestUtils.setField(strategy, "worldClockService", worldClockService);
        ReflectionTestUtils.setField(strategy, "promptTemplateService", promptTemplateService);
        ReflectionTestUtils.setField(strategy, "aiChatGateway", aiChatGateway);
        ReflectionTestUtils.setField(strategy, "usageLogService", usageLogService);
        // Determinism for the test: sampling rate 1.0, so the check always runs, and a reflection window of one game
        // day.
        ReflectionTestUtils.setField(strategy, "sampleRate", 1.0);
        ReflectionTestUtils.setField(strategy, "reflectionTopN", 3);
        ReflectionTestUtils.setField(strategy, "reflectionWindowGameDays", 1L);
        com.holzyn.actor.testsupport.PortStubs.fill(strategy);
    }

    @AfterEach
    void tearDown() {
        AiCallContext.setSink(null);
        AgentCallContext.bind(null);
    }

    private void captureTraces() {
        capturedSink[0] = traces::add;
        AiCallContext.setSink(capturedSink[0]);
    }

    /** Filters out the step traces written by this checker, which use stepType=self_check; AI call rows share the scene name but use stepType=ai_call. */
    private List<AiCallTrace> selfCheckTraces() {
        return traces.stream().filter(t -> "self_check".equals(t.getStepType())).toList();
    }

    private com.holzyn.actor.shared.dto.character.CharacterProfileView character() {
        return com.holzyn.actor.testsupport.ViewFixtures.profile()
                .id(3L).projectId(100L).name("林安").type("special").build();
    }

    private DecisionContext ctx(NpcKind kind, String brainLevel) {
        return new DecisionContext(100L, character(), 1L, kind, brainLevel, "情境", null, null, false);
    }

    private ActorMemory reflection(String content, LocalDateTime createdAt) {
        ActorMemory m = new ActorMemory();
        m.setId(1L);
        m.setProjectId(100L);
        m.setCharacterId(3L);
        m.setType(ActorMemoryTypes.TYPE_REFLECTION);
        m.setContent(content);
        m.setCreatedAt(createdAt);
        m.setDeleted(0);
        return m;
    }

    private void stubGateway(String json) throws Exception {
        when(promptTemplateService.render(anyLong(), eq(100L), eq(SelfCheckStrategy.SCENE_SELF_CHECK), any()))
                .thenReturn("prompt");
        when(promptTemplateService.systemMessage(anyLong(), eq(100L), eq(SelfCheckStrategy.SCENE_SELF_CHECK), any()))
                .thenReturn("你只输出严格的 JSON 对象，不输出任何其他文字。");
        when(aiChatGateway.chatCompletion(anyLong(), eq(100L), any(), any(AiChatRequest.class)))
                .thenReturn(new AiChatResult(json, "qwen", 100, 50, 150, 0, 100, 1L));
    }

    // ==================== Sideline semantics (BrainStrategy placeholder) ====================

    /** A sideline checker never joins the chain as a producing strategy. */
    @Test
    void neverProducesDecision() {
        assertFalse(strategy.applies(ctx(NpcKind.SPECIAL, "full")), "applies 恒 false（不进产出链）");
        assertTrue(strategy.decide(ctx(NpcKind.SPECIAL, "full")).isEmpty(), "decide 恒 empty（不产出决策）");
        assertEquals("self_check", strategy.name());
    }

    // ==================== Gate ====================

    /** Ordinary NPCs are not checked, because they have no reflection mechanism. */
    @Test
    void skipsCommonNpc() {
        captureTraces();
        strategy.check(ctx(NpcKind.COMMON, "full"), Map.of("action", "吃饭"));
        assertTrue(selfCheckTraces().isEmpty(), "普通 NPC 不校验");
    }

    /** The programmatic tier is not checked, because a procedural decision carries no AI will. */
    @Test
    void skipsProgrammaticBrainLevel() {
        captureTraces();
        strategy.check(ctx(NpcKind.SPECIAL, "programmatic"), Map.of("action", "吃饭"));
        assertTrue(selfCheckTraces().isEmpty(), "programmatic 档不校验");
    }

    /** A sampling miss skips the check: nothing is verified and no trace is written. */
    @Test
    void skipsWhenSampleNotHit() {
        captureTraces();
        ReflectionTestUtils.setField(strategy, "sampleRate", 0.0);
        strategy.check(ctx(NpcKind.SPECIAL, "full"), Map.of("action", "吃饭"));
        assertTrue(selfCheckTraces().isEmpty(), "抽样未命中跳过");
    }

    /** Without a recent reflection insight the check is skipped, because there is nothing to compare against. */
    @Test
    void skipsWhenNoRecentReflection() {
        captureTraces();
        when(memoryRepository.findByProjectIdAndCharacterIdAndTypeAndDeletedOrderByCreatedAtDesc(
                100L, 3L, ActorMemoryTypes.TYPE_REFLECTION, 0)).thenReturn(List.of());
        strategy.check(ctx(NpcKind.SPECIAL, "full"), Map.of("action", "吃饭"));
        assertTrue(selfCheckTraces().isEmpty(), "无反思跳过");
    }

    /** A reflection outside the window, older than one game day, is skipped, because stale reflections do not take part. */
    @Test
    void skipsWhenReflectionOutsideWindow() {
        captureTraces();
        LocalDateTime old = LocalDateTime.now().minusDays(3);
        when(memoryRepository.findByProjectIdAndCharacterIdAndTypeAndDeletedOrderByCreatedAtDesc(
                100L, 3L, ActorMemoryTypes.TYPE_REFLECTION, 0))
                .thenReturn(List.of(reflection("我要沉稳", old)));
        when(worldClockService.gameHourAt(eq(100L), any(LocalDateTime.class))).thenReturn(10L);
        when(worldClockService.currentEngineGameSecond(100L)).thenReturn(100L * 3600L);
        strategy.check(ctx(NpcKind.SPECIAL, "full"), Map.of("action", "与人争吵"));
        assertTrue(selfCheckTraces().isEmpty(), "窗口外反思跳过");
    }

    // ==================== Judgement and trace ====================

    /** Consistent: the AI judges consistent=true and the trace records agreement with the latest reflection. */
    @Test
    void consistentWritesTrace() throws Exception {
        captureTraces();
        when(memoryRepository.findByProjectIdAndCharacterIdAndTypeAndDeletedOrderByCreatedAtDesc(
                100L, 3L, ActorMemoryTypes.TYPE_REFLECTION, 0))
                .thenReturn(List.of(reflection("遇事要冷静", LocalDateTime.now())));
        when(worldClockService.currentEngineGameSecond(100L)).thenReturn(100L * 3600L);
        when(worldClockService.gameHourAt(eq(100L), any(LocalDateTime.class))).thenReturn(80L);
        stubGateway("{\"consistent\": true, \"reason\": \"决策与反思一致\"}");

        strategy.check(ctx(NpcKind.SPECIAL, "full"), Map.of("action", "先退一步", "reason", "冷静处理"));

        assertEquals(1, selfCheckTraces().size(), "一致也留痕");
        assertEquals("self_check", selfCheckTraces().get(0).getStepType());
        assertTrue(selfCheckTraces().get(0).getContent().contains("自省校验：与最近反思一致"), selfCheckTraces().get(0).getContent());
        assertTrue(selfCheckTraces().get(0).getContent().startsWith("ref=npc:3"), "content 带角色 ref 前缀（反思闭环检索）");
    }

    /** Drift: the AI judges consistent=false and the trace records introspection drift, meaning acting against what the character knows. */
    @Test
    void driftWritesTrace() throws Exception {
        captureTraces();
        when(memoryRepository.findByProjectIdAndCharacterIdAndTypeAndDeletedOrderByCreatedAtDesc(
                100L, 3L, ActorMemoryTypes.TYPE_REFLECTION, 0))
                .thenReturn(List.of(reflection("不能再冲动与人争执", LocalDateTime.now())));
        when(worldClockService.currentEngineGameSecond(100L)).thenReturn(100L * 3600L);
        when(worldClockService.gameHourAt(eq(100L), any(LocalDateTime.class))).thenReturn(80L);
        stubGateway("{\"consistent\": false, \"reason\": \"反思要克制却与人争吵\"}");

        strategy.check(ctx(NpcKind.SPECIAL, "full"),
                Map.of("action", "与邻居大声争吵", "reason", "气不过"));

        assertEquals(1, selfCheckTraces().size());
        assertEquals("self_check", selfCheckTraces().get(0).getStepType());
        assertTrue(selfCheckTraces().get(0).getContent().contains("自省漂移"), selfCheckTraces().get(0).getContent());
        assertTrue(selfCheckTraces().get(0).getContent().contains("反思要克制却与人争吵"), "理由入 trace");
    }

    /** Fail-open: a failed AI judgement or a parse failure marks nothing, degrading without trace noise. */
    @Test
    void aiFailureFailsOpenNoTrace() throws Exception {
        captureTraces();
        when(memoryRepository.findByProjectIdAndCharacterIdAndTypeAndDeletedOrderByCreatedAtDesc(
                100L, 3L, ActorMemoryTypes.TYPE_REFLECTION, 0))
                .thenReturn(List.of(reflection("我要沉稳", LocalDateTime.now())));
        when(worldClockService.currentEngineGameSecond(100L)).thenReturn(100L * 3600L);
        when(worldClockService.gameHourAt(eq(100L), any(LocalDateTime.class))).thenReturn(80L);
        when(promptTemplateService.render(anyLong(), eq(100L), eq(SelfCheckStrategy.SCENE_SELF_CHECK), any()))
                .thenReturn("prompt");
        when(promptTemplateService.systemMessage(anyLong(), eq(100L), eq(SelfCheckStrategy.SCENE_SELF_CHECK), any()))
                .thenReturn("你只输出严格的 JSON 对象，不输出任何其他文字。");
        when(aiChatGateway.chatCompletion(anyLong(), eq(100L), any(), any(AiChatRequest.class)))
                .thenThrow(new RuntimeException("AI 超时"));

        strategy.check(ctx(NpcKind.SPECIAL, "full"), Map.of("action", "与人争吵"));

        assertTrue(selfCheckTraces().isEmpty(), "AI 失败 fail-open：不写漂移 trace");
    }

    /** Batch 6 wrap-up: self_check belongs to the batch 4 memory chain from the character viewpoint, so the AI judgement request is prefixed with segments 1A, 1C, 2D and 2E. */
    @Test
    void aiRequestPrependsMemoryChainContext() throws Exception {
        captureTraces();
        when(memoryRepository.findByProjectIdAndCharacterIdAndTypeAndDeletedOrderByCreatedAtDesc(
                100L, 3L, ActorMemoryTypes.TYPE_REFLECTION, 0))
                .thenReturn(List.of(reflection("遇事要冷静", LocalDateTime.now())));
        when(worldClockService.currentEngineGameSecond(100L)).thenReturn(100L * 3600L);
        when(worldClockService.gameHourAt(eq(100L), any(LocalDateTime.class))).thenReturn(80L);
        stubGateway("{\"consistent\": true, \"reason\": \"一致\"}");
        com.holzyn.actor.domain.agent.context.AiContextInjector injector =
                mock(com.holzyn.actor.domain.agent.context.AiContextInjector.class);
        when(injector.memoryChainContext(eq(100L), eq("npc:3"), any()))
                .thenReturn("【World setting】青禾村…\n\n【Who you are】沈砚秋…\n\n【World now】…\n\n【Current state】…");
        ReflectionTestUtils.setField(strategy, "aiContextInjector", injector);

        strategy.check(ctx(NpcKind.SPECIAL, "full"), Map.of("action", "先退一步", "reason", "冷静处理"));

        ArgumentCaptor<AiChatRequest> cap = ArgumentCaptor.forClass(AiChatRequest.class);
        verify(aiChatGateway).chatCompletion(anyLong(), eq(100L), any(), cap.capture());
        assertTrue(cap.getValue().messages().get(1).content().startsWith("【World setting】"),
                "self_check 请求必须前置 记忆链段位");
    }

    /** Illegal judgement output, without a consistent key, degrades without marking anything. */
    @Test
    void invalidVerdictFailsOpen() throws Exception {
        captureTraces();
        when(memoryRepository.findByProjectIdAndCharacterIdAndTypeAndDeletedOrderByCreatedAtDesc(
                100L, 3L, ActorMemoryTypes.TYPE_REFLECTION, 0))
                .thenReturn(List.of(reflection("我要沉稳", LocalDateTime.now())));
        when(worldClockService.currentEngineGameSecond(100L)).thenReturn(100L * 3600L);
        when(worldClockService.gameHourAt(eq(100L), any(LocalDateTime.class))).thenReturn(80L);
        stubGateway("{\"foo\": \"bar\"}");

        strategy.check(ctx(NpcKind.SPECIAL, "full"), Map.of("action", "与人争吵"));

        assertTrue(selfCheckTraces().isEmpty(), "非法判定输出 fail-open");
    }

    /** Check failure isolation: a repository exception is not propagated, so the main decision flow is never disturbed. */
    @Test
    void exceptionIsolated() {
        captureTraces();
        when(memoryRepository.findByProjectIdAndCharacterIdAndTypeAndDeletedOrderByCreatedAtDesc(
                100L, 3L, ActorMemoryTypes.TYPE_REFLECTION, 0))
                .thenThrow(new RuntimeException("仓库炸了"));

        strategy.check(ctx(NpcKind.SPECIAL, "full"), Map.of("action", "吃饭"));

        assertTrue(selfCheckTraces().isEmpty(), "异常隔离，不抛出不 trace");
    }

    // ==================== Pure logic ====================

    /** Judgement parsing: legal JSON yields consistent. */
    @Test
    void parseVerdictConsistent() {
        SelfCheckStrategy.SelfCheckVerdict v = SelfCheckStrategy.parseVerdict(
                "{\"consistent\": true, \"reason\": \"符合\"}");
        assertNotNull(v);
        assertTrue(v.consistent());
        assertEquals("符合", v.reason());
    }

    /** Judgement parsing: legal JSON yields drift. */
    @Test
    void parseVerdictDrift() {
        SelfCheckStrategy.SelfCheckVerdict v = SelfCheckStrategy.parseVerdict(
                "{\"consistent\": false, \"reason\": \"矛盾\"}");
        assertNotNull(v);
        assertFalse(v.consistent());
    }

    /** Judgement parsing: null, blank or illegal input yields null. */
    @Test
    void parseVerdictInvalid() {
        assertNull(SelfCheckStrategy.parseVerdict(null));
        assertNull(SelfCheckStrategy.parseVerdict("  "));
        assertNull(SelfCheckStrategy.parseVerdict("不是 JSON"));
        assertNull(SelfCheckStrategy.parseVerdict("{\"foo\": 1}"));
    }

    /** Decision text extraction: in the special chain ReAct key set, action comes first. */
    @Test
    void extractDecisionTextPrecedence() {
        assertEquals("去茶馆", SelfCheckStrategy.extractDecisionText(Map.of(
                "action", "去茶馆", "actionDetail", "detail", "type", "move")));
        assertEquals("detail", SelfCheckStrategy.extractDecisionText(Map.of(
                "actionDetail", "detail")));
        assertNull(SelfCheckStrategy.extractDecisionText(Map.of("type", "move")));
        assertNull(SelfCheckStrategy.extractDecisionText(null));
    }

    /** Reflection window test: true inside the window and false outside it. */
    @Test
    void withinReflectionWindow() {
        when(worldClockService.gameHourAt(eq(100L), any(LocalDateTime.class))).thenReturn(10L);
        // The current time is 100 game hours and the creation instant converts to 10 game hours, so the difference of
        // 90 hours exceeds 24 and the reflection is outside the window.
        assertFalse(strategy.withinReflectionWindow(100L, LocalDateTime.now(), 100L));
        // A difference of 20 hours is below 24, so the reflection is inside the window.
        when(worldClockService.gameHourAt(eq(100L), any(LocalDateTime.class))).thenReturn(80L);
        assertTrue(strategy.withinReflectionWindow(100L, LocalDateTime.now(), 100L));
        // When the conversion fails the reflection counts as outside the window.
        when(worldClockService.gameHourAt(eq(100L), any(LocalDateTime.class))).thenReturn(null);
        assertFalse(strategy.withinReflectionWindow(100L, LocalDateTime.now(), 100L));
        assertFalse(strategy.withinReflectionWindow(100L, null, 100L));
    }

    /** String truncation. */
    @Test
    void abbreviateTrims() {
        assertEquals("abc", SelfCheckStrategy.abbreviate("abc", 10));
        assertEquals("abcd…", SelfCheckStrategy.abbreviate("abcdefg", 4));
        assertNull(SelfCheckStrategy.abbreviate(null, 4));
        assertNull(SelfCheckStrategy.abbreviate("  ", 4));
    }
}
