package com.holzyn.actor.domain.agent.brain.strategy;

import com.holzyn.actor.shared.dto.ai.AiChatRequest;
import com.holzyn.actor.shared.dto.ai.AiChatResult;
import com.holzyn.actor.ai.spring.AiSpringChatGateway;
import com.holzyn.actor.domain.agent.context.AgentCallContext;
import com.holzyn.actor.domain.agent.context.AiContextInjector;
import com.holzyn.actor.domain.debug.service.AiCallContext;
import com.holzyn.actor.domain.debug.service.AiCallTrace;
import com.holzyn.actor.domain.growth.persona.PersonaDims;
import com.holzyn.actor.domain.growth.persona.PersonaJson;
import com.holzyn.actor.domain.growth.persona.PersonaProfile;
import com.holzyn.actor.domain.growth.persona.service.PersonaService;
import com.holzyn.actor.domain.memory.common.ActorMemoryTypes;
import com.holzyn.actor.domain.memory.repository.ActorMemoryRepository;
import com.holzyn.actor.domain.npc.profile.entity.ActorCharacter;
import com.holzyn.actor.shared.port.PromptCatalog;
import com.holzyn.actor.shared.port.UsageMeter;
import com.holzyn.actor.shared.port.world.WorldEventQueryPort;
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
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for the MUSE-style strategy switching of FamiliarityStrategy (P1 item 1-3).
 *
 * It verifies the modulator semantics of never producing a decision, the gate (a special NPC outside the programmatic
 * tier), the three familiarity sources (domain recognition, experience volume and self-rated confidence, which
 * prefers the self-assessment card, then sibling domains, then skills), the deterministic posture rules (unfamiliar to
 * conservative, low confidence to conservative, high confidence plus high experience to aggressive, everything else to
 * balanced), the AI posture review (keep, adjust, and fail-open rollback on failure), the injection of the strategy
 * preference section through both holder channels, the trace (stepType=muse_strategy with a ref prefix), and the
 * absence of injection for the balanced posture.
 */
class FamiliarityStrategyTest {

    private final Consumer<AiCallTrace>[] capturedSink = new Consumer[1];
    private final List<AiCallTrace> traces = new ArrayList<>();

    private FamiliarityStrategy strategy;
    private com.holzyn.actor.shared.port.growth.PersonaPort personaService;
    private ActorMemoryRepository memoryRepository;
    private WorldEventQueryPort worldEventQueryPort;
    private PromptCatalog promptTemplateService;
    private AiSpringChatGateway aiChatGateway;
    private UsageMeter usageLogService;

    @BeforeEach
    void setUp() {
        strategy = new FamiliarityStrategy();
        // the sampling random stream is derived from the container random source through setter injection; the
        // test supplies a fixed stub so the cases with a review rate of 1.0 can still hit. Without injection the
        // capability counts as off and the review is always skipped.
        strategy.setDeterministicRandom(com.holzyn.actor.testsupport.ViewFixtures.fixedRandomSource());
        // the trace now goes out through AgentCallContext and TraceContextPort, and an unbound port is a
        // no-op. The transitional adapter is bound and delegates internally to AiCallContext, so the setSink below
        // receives the step rows.
        AgentCallContext.bind(new com.holzyn.actor.domain.ops.plugin.TraceContextPortAdapter());
        personaService = mock(com.holzyn.actor.shared.port.growth.PersonaPort.class);
        memoryRepository = mock(ActorMemoryRepository.class);
        worldEventQueryPort = mock(WorldEventQueryPort.class);
        promptTemplateService = mock(PromptCatalog.class);
        aiChatGateway = mock(AiSpringChatGateway.class);
        usageLogService = mock(UsageMeter.class);
        ReflectionTestUtils.setField(strategy, "personaService", personaService);
        ReflectionTestUtils.setField(strategy, "memoryRepository",
                com.holzyn.actor.testsupport.ViewFixtures.memoryQueryPort(memoryRepository, null));
        ReflectionTestUtils.setField(strategy, "worldEventQueryPort", worldEventQueryPort);
        ReflectionTestUtils.setField(strategy, "promptTemplateService", promptTemplateService);
        ReflectionTestUtils.setField(strategy, "aiChatGateway", aiChatGateway);
        ReflectionTestUtils.setField(strategy, "usageLogService", usageLogService);
        // Determinism for the test: sampling rate 0, so by default no AI is called and the path is purely procedural;
        // the AI review cases enable 1.0 separately.
        ReflectionTestUtils.setField(strategy, "reviewSampleRate", 0.0);
        // The experience volume defaults to 0, which is LOW.
        when(memoryRepository.countByProjectIdAndCharacterIdAndTypeAndDeleted(
                100L, 3L, ActorMemoryTypes.TYPE_EPISODIC, 0)).thenReturn(0L);
        when(worldEventQueryPort.countByCharacterRef(100L, 3L, "npc:3")).thenReturn(0L);
        com.holzyn.actor.testsupport.PortStubs.fill(strategy);
    }

    @AfterEach
    void tearDown() {
        AiCallContext.setSink(null);
        AgentCallContext.clearStrategyPreference();
        AgentCallContext.bind(null);
    }

    private void captureTraces() {
        capturedSink[0] = traces::add;
        AiCallContext.setSink(capturedSink[0]);
    }

    /** Filters out the strategy-switching step traces, which use stepType=muse_strategy. */
    private List<AiCallTrace> museTraces() {
        return traces.stream().filter(t -> FamiliarityStrategy.STEP_TYPE_MUSE_STRATEGY.equals(t.getStepType())).toList();
    }

    private com.holzyn.actor.shared.dto.character.CharacterProfileView character() {
        return com.holzyn.actor.testsupport.ViewFixtures.profile()
                .id(3L).projectId(100L).name("林安").type("special").build();
    }

    private DecisionContext ctx(NpcKind kind, String brainLevel, String situation) {
        return new DecisionContext(100L, character(), 1L, kind, brainLevel, situation, null, null, false);
    }

    /** Builds persona JSON holding self-assessment and skills, with snake_case keys matching PersonaJson.mapper. */
    private String personaJson(Map<String, Integer> selfEfficacy, Map<String, Double> skills) {
        PersonaProfile p = PersonaProfile.empty(1L, 100L);
        PersonaDims.Ability ab = new PersonaDims.Ability();
        ab.setSelfEfficacy(selfEfficacy == null ? new LinkedHashMap<>() : new LinkedHashMap<>(selfEfficacy));
        ab.setSkills(skills == null ? new LinkedHashMap<>() : new LinkedHashMap<>(skills));
        p.getDims().setAbility(ab);
        return PersonaJson.write(p);
    }

    /** Default persona: the skill set of Shen Yanqiu plus optional self-assessment (farming and bookkeeping).: it now goes through PersonaPort.abilityOf. */
    private void stubPersona(Map<String, Integer> se, Map<String, Double> skills) {
        java.util.List<com.holzyn.actor.shared.dto.growth.SkillEntryView> sk = new java.util.ArrayList<>();
        if (skills != null) {
            skills.forEach((k, v) -> sk.add(new com.holzyn.actor.shared.dto.growth.SkillEntryView(k, v)));
        }
        java.util.List<com.holzyn.actor.shared.dto.growth.SelfEfficacyEntryView> ef = new java.util.ArrayList<>();
        if (se != null) {
            se.forEach((k, v) -> ef.add(new com.holzyn.actor.shared.dto.growth.SelfEfficacyEntryView(k, v)));
        }
        when(personaService.abilityOf(3L))
                .thenReturn(new com.holzyn.actor.shared.dto.growth.AbilityView(sk, ef, null));
    }

    /** Stubs the AI posture review gateway to return the given JSON, with render and system already stubbed. */
    private void stubReview(String json) throws Exception {
        when(promptTemplateService.render(anyLong(), eq(100L),
                eq(FamiliarityStrategy.SCENE_MUSE_STRATEGY_CHECK), any())).thenReturn("prompt");
        when(promptTemplateService.systemMessage(anyLong(), eq(100L),
                eq(FamiliarityStrategy.SCENE_MUSE_STRATEGY_CHECK), any()))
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

    /** The skill set of Shen Yanqiu, following the current state of the world. */
    private Map<String, Double> defaultSkills() {
        return skillsOf("村务管理", 9.0, "宗族礼法", 9.0, "农事估产", 7.0, "古铜器鉴赏", 8.0,
                "基础医术", 5.0, "书法", 6.0);
    }

    // ==================== Modulator semantics and gate ====================

    /** The modulator never produces a decision: it always returns empty and the chain continues. */
    @Test
    void neverProducesDecision() {
        stubPersona(seOf("农事耕作", 2), defaultSkills());
        assertTrue(strategy.decide(ctx(NpcKind.SPECIAL, "full", "田里的庄稼遭了虫害，农事耕作是你的本行"))
                .isEmpty(), "调制器恒不产出决策");
        assertEquals("muse_familiarity", strategy.name());
        assertEquals(85, strategy.priority(), "priority 介于 Deliberate(60) 与 PhysioDanger(100) 之间");
    }

    /** Special NPCs only, and only outside the programmatic tier. */
    @Test
    void appliesOnlySpecialNonProgrammatic() {
        assertTrue(strategy.applies(ctx(NpcKind.SPECIAL, "full", "情境")));
        assertTrue(strategy.applies(ctx(NpcKind.SPECIAL, "light", "情境")));
        assertFalse(strategy.applies(ctx(NpcKind.COMMON, "full", "情境")), "普通 NPC 不评估");
        assertFalse(strategy.applies(ctx(NpcKind.SPECIAL, "programmatic", "情境")), "programmatic 档不评估");
        assertFalse(strategy.applies(null));
    }

    /** With the master switch off the strategy is skipped, with no trace and no injection. */
    @Test
    void disabledSkips() {
        captureTraces();
        ReflectionTestUtils.setField(strategy, "enabled", false);
        stubPersona(seOf("农事耕作", 2), defaultSkills());
        strategy.decide(ctx(NpcKind.SPECIAL, "full", "田里的庄稼遭了虫害"));
        assertTrue(museTraces().isEmpty(), "关闭时不 trace");
        assertNull(AgentCallContext.readStrategyPreference(), "关闭时不注入");
    }

    /** Without a persona the strategy is skipped. */
    @Test
    void noPersonaSkips() {
        captureTraces();
        when(personaService.abilityOf(3L)).thenReturn(com.holzyn.actor.shared.dto.growth.AbilityView.EMPTY);
        strategy.decide(ctx(NpcKind.SPECIAL, "full", "田里的庄稼遭了虫害"));
        assertTrue(museTraces().isEmpty(), "无档案不 trace");
    }

    /** With neither self-assessment nor skills no competence domain can be recognised, so the strategy is skipped. */
    @Test
    void noAbilitySkips() {
        captureTraces();
        stubPersona(null, null);
        strategy.decide(ctx(NpcKind.SPECIAL, "full", "田里的庄稼遭了虫害"));
        assertTrue(museTraces().isEmpty(), "无能力领域不 trace");
    }

    /** A blank situation is skipped, because there is nothing to assess. */
    @Test
    void blankSituationSkips() {
        captureTraces();
        stubPersona(seOf("农事耕作", 2), defaultSkills());
        strategy.decide(ctx(NpcKind.SPECIAL, "full", "   "));
        assertTrue(museTraces().isEmpty(), "空白情境不 trace");
    }

    // ==================== Posture rules and injection ====================

    /** An unfamiliar situation, with no recognised domain, yields the conservative posture, injects the strategy preference section and writes a trace. */
    @Test
    void unfamiliarSituationConservative() {
        captureTraces();
        stubPersona(seOf("农事耕作", 4), defaultSkills());
        strategy.decide(ctx(NpcKind.SPECIAL, "full", "窗外雨声渐密，屋檐滴水不停"));
        String seg = AgentCallContext.readStrategyPreference();
        assertNotNull(seg, "陌生情境注入保守偏好");
        assertTrue(seg.contains("[Strategy preference]") && seg.contains("lean cautious"), seg);
        assertEquals(1, museTraces().size());
        String content = museTraces().get(0).getContent();
        assertTrue(content.startsWith("ref=npc:3"), "content 带角色 ref 前缀");
        assertTrue(content.contains("posture=conservative") && content.contains("domain=unrecognised"), content);
    }

    /** Low confidence with a recognised domain yields the conservative posture, driven directly by a self-assessment card of 2 out of 5. */
    @Test
    void lowConfidenceKnownDomainConservative() {
        captureTraces();
        stubPersona(seOf("农事耕作", 2), defaultSkills());
        strategy.decide(ctx(NpcKind.SPECIAL, "full",
                "田里的庄稼遭了虫害，佃户们围在田头等你拿主意——农事耕作是你的本行"));
        String seg = AgentCallContext.readStrategyPreference();
        assertNotNull(seg, "低信心注入保守偏好");
        assertTrue(seg.contains("农事耕作") && seg.contains("self-rated 2/5"), seg);
        assertTrue(museTraces().get(0).getContent().contains("posture=conservative"), museTraces().get(0).getContent());
    }

    /** High confidence with high experience volume yields the aggressive posture: 5 out of 5 on the self-assessment card and widely experienced. */
    @Test
    void highConfidenceHighExperienceAggressive() {
        captureTraces();
        when(memoryRepository.countByProjectIdAndCharacterIdAndTypeAndDeleted(
                100L, 3L, ActorMemoryTypes.TYPE_EPISODIC, 0)).thenReturn(10L);
        when(worldEventQueryPort.countByCharacterRef(100L, 3L, "npc:3")).thenReturn(15L);
        stubPersona(seOf("农事耕作", 5), defaultSkills());
        strategy.decide(ctx(NpcKind.SPECIAL, "full",
                "田里的庄稼遭了虫害，佃户们围在田头等你拿主意——农事耕作是你的本行"));
        String seg = AgentCallContext.readStrategyPreference();
        assertNotNull(seg, "高信心+高经历注入激进偏好");
        assertTrue(seg.contains("your own trade") && seg.contains("self-rated 5/5"), seg);
        assertTrue(museTraces().get(0).getContent().contains("posture=aggressive"), museTraces().get(0).getContent());
        assertTrue(museTraces().get(0).getContent().contains("experience=rich(25)"), museTraces().get(0).getContent());
    }

    /** High confidence with low experience volume yields the balanced posture, since the character is confident but has seen little of the world, so nothing is injected but a trace is written. */
    @Test
    void highConfidenceLowExperienceBalanced() {
        captureTraces();
        stubPersona(seOf("农事耕作", 5), defaultSkills());
        strategy.decide(ctx(NpcKind.SPECIAL, "full",
                "田里的庄稼遭了虫害，佃户们围在田头等你拿主意——农事耕作是你的本行"));
        assertNull(AgentCallContext.readStrategyPreference(), "均衡不注入");
        assertEquals(1, museTraces().size());
        assertTrue(museTraces().get(0).getContent().contains("posture=balanced"), museTraces().get(0).getContent());
    }

    /** Medium confidence, 3 out of 5, yields the balanced posture without injection. */
    @Test
    void moderateConfidenceBalanced() {
        captureTraces();
        stubPersona(seOf("农事耕作", 3), defaultSkills());
        strategy.decide(ctx(NpcKind.SPECIAL, "full",
                "田里的庄稼遭了虫害，佃户们围在田头等你拿主意——农事耕作是你的本行"));
        assertNull(AgentCallContext.readStrategyPreference());
        assertTrue(museTraces().get(0).getContent().contains("posture=balanced"), museTraces().get(0).getContent());
    }

    /** Without self-assessment the objective skills are converted instead, so a skill of 7 out of 10 gives a confidence of 4; high experience volume then yields the aggressive posture, so the logic works even without a self-assessment card. */
    @Test
    void skillsFallbackConfidence() {
        captureTraces();
        when(memoryRepository.countByProjectIdAndCharacterIdAndTypeAndDeleted(
                100L, 3L, ActorMemoryTypes.TYPE_EPISODIC, 0)).thenReturn(10L);
        when(worldEventQueryPort.countByCharacterRef(100L, 3L, "npc:3")).thenReturn(15L);
        stubPersona(null, defaultSkills());
        strategy.decide(ctx(NpcKind.SPECIAL, "full",
                "田里的庄稼遭了虫害，佃户们围在田头等你拿主意——农事估产是你的本行"));
        String seg = AgentCallContext.readStrategyPreference();
        assertNotNull(seg, "技能兜底信心（7/2→4）+ 高经历 → 激进");
        assertTrue(seg.contains("your own trade"), seg);
        assertTrue(museTraces().get(0).getContent().contains("confidence=4/5"), museTraces().get(0).getContent());
    }

    // ==================== AI posture review (rules plus AI review, confirmed by the user in Q4) ====================

    /** On a sampling hit with sample-rate=1.0 the AI review keeps the initial posture, so the final posture equals the initial one. */
    @Test
    void aiReviewKeepsPosture() throws Exception {
        captureTraces();
        ReflectionTestUtils.setField(strategy, "reviewSampleRate", 1.0);
        stubPersona(seOf("农事耕作", 2), defaultSkills());
        stubReview("{\"posture\": \"conservative\", \"reason\": \"初来乍到，稳妥为上\"}");
        strategy.decide(ctx(NpcKind.SPECIAL, "full",
                "田里的庄稼遭了虫害，佃户们围在田头等你拿主意——农事耕作是你的本行"));
        String seg = AgentCallContext.readStrategyPreference();
        assertNotNull(seg, "复核维持保守 → 仍注入");
        String content = museTraces().get(0).getContent();
        assertTrue(content.contains("posture=conservative (initial=conservative)"), content);
        verify(aiChatGateway).chatCompletion(anyLong(), eq(100L), any(), any(AiChatRequest.class));
    }

    /** The AI review adjusts the posture from aggressive to balanced, so the final posture is balanced, nothing is injected, and the trace records the AI review adjustment. */
    @Test
    void aiReviewAdjustsPosture() throws Exception {
        captureTraces();
        ReflectionTestUtils.setField(strategy, "reviewSampleRate", 1.0);
        when(memoryRepository.countByProjectIdAndCharacterIdAndTypeAndDeleted(
                100L, 3L, ActorMemoryTypes.TYPE_EPISODIC, 0)).thenReturn(10L);
        when(worldEventQueryPort.countByCharacterRef(100L, 3L, "npc:3")).thenReturn(15L);
        stubPersona(seOf("农事耕作", 5), defaultSkills());
        stubReview("{\"posture\": \"balanced\", \"reason\": \"虽是本行但今日不宜张扬\"}");
        strategy.decide(ctx(NpcKind.SPECIAL, "full",
                "田里的庄稼遭了虫害，佃户们围在田头等你拿主意——农事耕作是你的本行"));
        assertNull(AgentCallContext.readStrategyPreference(), "复核调为均衡 → 不注入");
        assertTrue(museTraces().get(0).getContent().contains("posture=balanced (initial=aggressive, adjusted by review)"),
                museTraces().get(0).getContent());
    }

    // ==================== Batch 6 wrap-up: the AI posture review request is prefixed with the memory chain segments (1A, 1C, 2D and 2E) ====================

    /** The muse_strategy_check AI review prefixes the request with memoryChainContext and keeps the original prompt after it. */
    @Test
    void aiReviewRequestPrependsMemoryChainContext() throws Exception {
        captureTraces();
        ReflectionTestUtils.setField(strategy, "reviewSampleRate", 1.0);
        AiContextInjector injector = mock(AiContextInjector.class);
        when(injector.memoryChainContext(eq(100L), eq("npc:3"), any()))
                .thenReturn("【World setting】青禾村【Who you are】族长【World now】春日【Current state】议事堂");
        ReflectionTestUtils.setField(strategy, "aiContextInjector", injector);
        stubPersona(seOf("农事耕作", 2), defaultSkills());
        stubReview("{\"posture\": \"conservative\", \"reason\": \"初来乍到，稳妥为上\"}");

        strategy.decide(ctx(NpcKind.SPECIAL, "full",
                "田里的庄稼遭了虫害，佃户们围在田头等你拿主意——农事耕作是你的本行"));

        ArgumentCaptor<AiChatRequest> cap = ArgumentCaptor.forClass(AiChatRequest.class);
        verify(aiChatGateway).chatCompletion(anyLong(), eq(100L), any(), cap.capture());
        String user = cap.getValue().messages().get(1).content();
        assertTrue(user.startsWith("【World setting】青禾村"), "前置记忆链段位 1A：" + user);
        assertTrue(user.endsWith("\n\nprompt"), "原始提示保留在后：" + user);
    }

    /** An AI review failure caused by a gateway exception falls back fail-open to the initial posture as a safety net, and injection is unaffected. */
    @Test
    void aiReviewFailureFallsBack() throws Exception {
        captureTraces();
        ReflectionTestUtils.setField(strategy, "reviewSampleRate", 1.0);
        stubPersona(seOf("农事耕作", 2), defaultSkills());
        when(promptTemplateService.render(anyLong(), eq(100L),
                eq(FamiliarityStrategy.SCENE_MUSE_STRATEGY_CHECK), any())).thenReturn("prompt");
        when(promptTemplateService.systemMessage(anyLong(), eq(100L),
                eq(FamiliarityStrategy.SCENE_MUSE_STRATEGY_CHECK), any()))
                .thenReturn("你只输出严格的 JSON 对象，不输出任何其他文字。");
        when(aiChatGateway.chatCompletion(anyLong(), eq(100L), any(), any(AiChatRequest.class)))
                .thenThrow(new RuntimeException("AI 超时"));
        strategy.decide(ctx(NpcKind.SPECIAL, "full",
                "田里的庄稼遭了虫害，佃户们围在田头等你拿主意——农事耕作是你的本行"));
        assertNotNull(AgentCallContext.readStrategyPreference(), "复核失败回退初始保守 → 仍注入");
        assertTrue(museTraces().get(0).getContent().contains("posture=conservative (initial=conservative)"),
                museTraces().get(0).getContent());
    }

    /** An AI review that cannot be parsed, because the output is illegal, falls back fail-open to the initial posture. */
    @Test
    void aiReviewInvalidFallsBack() throws Exception {
        captureTraces();
        ReflectionTestUtils.setField(strategy, "reviewSampleRate", 1.0);
        stubPersona(seOf("农事耕作", 2), defaultSkills());
        stubReview("{\"foo\": \"bar\"}");
        strategy.decide(ctx(NpcKind.SPECIAL, "full",
                "田里的庄稼遭了虫害，佃户们围在田头等你拿主意——农事耕作是你的本行"));
        assertNotNull(AgentCallContext.readStrategyPreference(), "解析失败回退初始保守 → 仍注入");
        assertTrue(museTraces().get(0).getContent().contains("posture=conservative (initial=conservative)"),
                museTraces().get(0).getContent());
    }

    /** On a sampling miss with sample-rate=0.0 there is no AI call at all, and the procedural posture takes effect directly. */
    @Test
    void noReviewWhenSampleNotHit() {
        captureTraces();
        stubPersona(seOf("农事耕作", 2), defaultSkills());
        strategy.decide(ctx(NpcKind.SPECIAL, "full",
                "田里的庄稼遭了虫害，佃户们围在田头等你拿主意——农事耕作是你的本行"));
        verify(aiChatGateway, never()).chatCompletion(anyLong(), eq(100L), any(), any(AiChatRequest.class));
        assertNotNull(AgentCallContext.readStrategyPreference(), "程序化保守档位直接注入");
    }

    /** Experience volume sources: episodic memories plus event participation, both queried. */
    @Test
    void experienceVolumeFromBothSources() {
        captureTraces();
        when(memoryRepository.countByProjectIdAndCharacterIdAndTypeAndDeleted(
                100L, 3L, ActorMemoryTypes.TYPE_EPISODIC, 0)).thenReturn(2L);
        when(worldEventQueryPort.countByCharacterRef(100L, 3L, "npc:3")).thenReturn(3L);
        stubPersona(seOf("农事耕作", 5), defaultSkills());
        strategy.decide(ctx(NpcKind.SPECIAL, "full",
                "田里的庄稼遭了虫害，佃户们围在田头等你拿主意——农事耕作是你的本行"));
        // Volume 5 counts as MEDIUM, so high confidence plus medium experience yields the balanced posture without
        // injection.
        assertNull(AgentCallContext.readStrategyPreference());
        assertTrue(museTraces().get(0).getContent().contains("experience=some(5)"), museTraces().get(0).getContent());
    }

    /** Without the repository wired up, meaning null, the experience volume is 0, which is low, and no exception is thrown. */
    @Test
    void reposNotWiredFallsBackToZeroVolume() {
        captureTraces();
        ReflectionTestUtils.setField(strategy, "memoryRepository", null);
        ReflectionTestUtils.setField(strategy, "worldEventQueryPort", com.holzyn.actor.testsupport.PortStubs.stub(com.holzyn.actor.shared.port.world.WorldEventQueryPort.class));
        stubPersona(seOf("农事耕作", 2), defaultSkills());
        strategy.decide(ctx(NpcKind.SPECIAL, "full",
                "田里的庄稼遭了虫害，佃户们围在田头等你拿主意——农事耕作是你的本行"));
        assertNotNull(AgentCallContext.readStrategyPreference(), "仓库未装配仍按程序化保守注入");
        assertTrue(museTraces().get(0).getContent().contains("experience=thin(0)"), museTraces().get(0).getContent());
    }

    // ==================== Pure logic (static functions) ====================

    /** Domain recognition: the situation contains the domain name directly, scoring 4. */
    @Test
    void recognizeDomainDirect() {
        FamiliarityStrategy.DomainMatch m = FamiliarityStrategy.recognizeDomain(
                "农事耕作是你的本行", java.util.Set.of("农事耕作", "书法"));
        assertNotNull(m);
        assertEquals("农事耕作", m.domain());
    }

    /** Domain recognition: a bigram hit, where the domain name does not appear whole but two adjacent characters do. */
    @Test
    void recognizeDomainBigram() {
        FamiliarityStrategy.DomainMatch m = FamiliarityStrategy.recognizeDomain(
                "有人来问村务上的事", java.util.Set.of("村务管理", "书法"));
        assertNotNull(m);
        assertEquals("村务管理", m.domain(), "「村务」二元组命中");
    }

    /** Domain recognition: a topic keyword hit, which is the lexical bridge between the domain name and the situation prose. */
    @Test
    void recognizeDomainThemeKeyword() {
        FamiliarityStrategy.DomainMatch m = FamiliarityStrategy.recognizeDomain(
                "田里的庄稼遭了虫害", java.util.Set.of("农事估产", "书法"));
        assertNotNull(m);
        assertEquals("农事估产", m.domain(), "「田/庄稼/虫害」主题关键词命中");
    }

    /** Domain recognition: no hit yields null, which marks an unfamiliar situation. */
    @Test
    void recognizeDomainNone() {
        assertNull(FamiliarityStrategy.recognizeDomain("窗外雨声渐密", java.util.Set.of("村务管理", "书法")));
        assertNull(FamiliarityStrategy.recognizeDomain(null, java.util.Set.of("书法")));
        assertNull(FamiliarityStrategy.recognizeDomain("情境", java.util.Set.of()));
    }

    /** Topic grouping: farming domains share a topic, which is why sibling domains can borrow each other's confidence. */
    @Test
    void shareThemeWorks() {
        assertTrue(FamiliarityStrategy.shareTheme("农事耕作", "农事估产"), "同属农事主题");
        assertTrue(FamiliarityStrategy.shareTheme("记账算筹", "商路经营"), "同属商事主题");
        assertFalse(FamiliarityStrategy.shareTheme("记账算筹", "古铜器鉴赏"), "商事与鉴赏不同主题");
        assertFalse(FamiliarityStrategy.shareTheme("书法", "农事估产"), "书文与农事不同主题");
        assertFalse(FamiliarityStrategy.shareTheme(null, "农事估产"));
    }

    /** Bigram splitting. */
    @Test
    void bigramsSplit() {
        assertEquals(List.of("农事", "事耕", "耕作"), FamiliarityStrategy.bigrams("农事耕作"));
        assertEquals(List.of(), FamiliarityStrategy.bigrams("农"));
        assertEquals(List.of(), FamiliarityStrategy.bigrams(null));
    }

    /** Self-rated confidence, where the self-assessment card comes first. */
    @Test
    void confidencePrefersSelfEfficacy() {
        FamiliarityStrategy.DomainMatch m = new FamiliarityStrategy.DomainMatch("农事耕作", 4);
        assertEquals(Integer.valueOf(4), FamiliarityStrategy.confidenceOf(m,
                seOf("农事耕作", 4), skillsOf("农事耕作", 9.0)));
    }

    /** Self-rated confidence falls back to the self-assessment of sibling domains that share the topic. */
    @Test
    void confidenceSiblingFallback() {
        FamiliarityStrategy.DomainMatch m = new FamiliarityStrategy.DomainMatch("农事估产", 4);
        assertEquals(Integer.valueOf(5), FamiliarityStrategy.confidenceOf(m,
                seOf("农事耕作", 5), skillsOf("农事估产", 7.0)), "兄弟领域自评（同主题）优先于技能");
    }

    /** Self-rated confidence converted from objective skills, divided by two, rounded and clamped to the range 1 to 5. */
    @Test
    void confidenceSkillsFallback() {
        FamiliarityStrategy.DomainMatch m = new FamiliarityStrategy.DomainMatch("书法", 2);
        assertEquals(Integer.valueOf(3), FamiliarityStrategy.confidenceOf(m,
                seOf("农事耕作", 4), skillsOf("书法", 6.0)), "6/2→3");
        assertEquals(Integer.valueOf(1), FamiliarityStrategy.confidenceOf(m,
                seOf("农事耕作", 4), skillsOf("书法", 1.0)), "1/2→1 钳制下限");
        assertEquals(Integer.valueOf(5), FamiliarityStrategy.confidenceOf(m,
                seOf("农事耕作", 4), skillsOf("书法", 9.0)), "9/2→5 钳制上限");
    }

    /** Self-rated confidence returns null when nothing is available. */
    @Test
    void confidenceNone() {
        FamiliarityStrategy.DomainMatch m = new FamiliarityStrategy.DomainMatch("书法", 2);
        assertNull(FamiliarityStrategy.confidenceOf(m, Map.of(), Map.of()));
        assertNull(FamiliarityStrategy.confidenceOf(null, Map.of(), Map.of()));
    }

    /** Initial posture rule: unfamiliar to conservative, low confidence to conservative, high confidence with high experience to aggressive, and everything else to balanced. */
    @Test
    void initialPostureRules() {
        FamiliarityStrategy.DomainMatch unknown = null;
        FamiliarityStrategy.DomainMatch farm = new FamiliarityStrategy.DomainMatch("农事耕作", 6);
        // Unfamiliar yields the conservative posture.
        assertEquals(FamiliarityStrategy.Posture.CONSERVATIVE,
                FamiliarityStrategy.initialPosture(unknown, Map.of(), Map.of(),
                        FamiliarityStrategy.ExperienceLevel.HIGH));
        // Low confidence of 2 out of 5 yields the conservative posture.
        assertEquals(FamiliarityStrategy.Posture.CONSERVATIVE,
                FamiliarityStrategy.initialPosture(farm, seOf("农事耕作", 2), Map.of(),
                        FamiliarityStrategy.ExperienceLevel.HIGH));
        // High confidence plus high experience yields the aggressive posture.
        assertEquals(FamiliarityStrategy.Posture.AGGRESSIVE,
                FamiliarityStrategy.initialPosture(farm, seOf("农事耕作", 4), Map.of(),
                        FamiliarityStrategy.ExperienceLevel.HIGH));
        // High confidence plus medium experience yields the balanced posture.
        assertEquals(FamiliarityStrategy.Posture.BALANCED,
                FamiliarityStrategy.initialPosture(farm, seOf("农事耕作", 4), Map.of(),
                        FamiliarityStrategy.ExperienceLevel.MEDIUM));
        // Medium confidence of 3 out of 5 plus high experience yields the balanced posture.
        assertEquals(FamiliarityStrategy.Posture.BALANCED,
                FamiliarityStrategy.initialPosture(farm, seOf("农事耕作", 3), Map.of(),
                        FamiliarityStrategy.ExperienceLevel.HIGH));
        // A recognised domain with no competence evidence at all yields the conservative posture.
        assertEquals(FamiliarityStrategy.Posture.CONSERVATIVE,
                FamiliarityStrategy.initialPosture(farm, Map.of(), Map.of(),
                        FamiliarityStrategy.ExperienceLevel.HIGH));
    }

    /** Experience volume tiers: below 5 is low, 5 to 19 is medium, and 20 and above is high. */
    @Test
    void experienceLevelThresholds() {
        assertEquals(FamiliarityStrategy.ExperienceLevel.LOW,
                FamiliarityStrategy.ExperienceLevel.of(0));
        assertEquals(FamiliarityStrategy.ExperienceLevel.LOW,
                FamiliarityStrategy.ExperienceLevel.of(4));
        assertEquals(FamiliarityStrategy.ExperienceLevel.MEDIUM,
                FamiliarityStrategy.ExperienceLevel.of(5));
        assertEquals(FamiliarityStrategy.ExperienceLevel.MEDIUM,
                FamiliarityStrategy.ExperienceLevel.of(19));
        assertEquals(FamiliarityStrategy.ExperienceLevel.HIGH,
                FamiliarityStrategy.ExperienceLevel.of(20));
    }

    /** Review parsing: the three legal posture values. */
    @Test
    void parseReviewValid() {
        assertEquals(FamiliarityStrategy.Posture.CONSERVATIVE,
                FamiliarityStrategy.parseReview("{\"posture\": \"conservative\", \"reason\": \"稳\"}"));
        assertEquals(FamiliarityStrategy.Posture.BALANCED,
                FamiliarityStrategy.parseReview("{\"posture\": \"balanced\"}"));
        assertEquals(FamiliarityStrategy.Posture.AGGRESSIVE,
                FamiliarityStrategy.parseReview("{\"posture\": \"aggressive\"}"));
    }

    /** Review parsing: an illegal value yields null and opens the fail-open path. */
    @Test
    void parseReviewInvalid() {
        assertNull(FamiliarityStrategy.parseReview(null));
        assertNull(FamiliarityStrategy.parseReview("  "));
        assertNull(FamiliarityStrategy.parseReview("不是 JSON"));
        assertNull(FamiliarityStrategy.parseReview("{\"foo\": 1}"));
        assertNull(FamiliarityStrategy.parseReview("{\"posture\": \"wild\"}"));
    }

    /** Posture value parsing through Posture.fromValue. */
    @Test
    void postureFromValue() {
        assertEquals(FamiliarityStrategy.Posture.CONSERVATIVE,
                FamiliarityStrategy.Posture.fromValue("conservative"));
        assertEquals(FamiliarityStrategy.Posture.AGGRESSIVE,
                FamiliarityStrategy.Posture.fromValue("AGGRESSIVE"));
        assertNull(FamiliarityStrategy.Posture.fromValue("x"));
        assertNull(FamiliarityStrategy.Posture.fromValue(null));
    }

    /** Section assembly for the conservative posture in an unfamiliar situation without a recognised domain. */
    @Test
    void buildSegmentUnfamiliarConservative() {
        String seg = FamiliarityStrategy.buildSegment(character(),
                FamiliarityStrategy.Posture.CONSERVATIVE, null,
                Map.of(), Map.of(), FamiliarityStrategy.ExperienceLevel.LOW);
        assertTrue(seg.contains("[Strategy preference]") && seg.contains("never dealt with anything like this")
                && seg.contains("lean cautious"), seg);
    }

    /** Section assembly for the conservative posture with a domain, including the self-assessment and experience evidence. */
    @Test
    void buildSegmentDomainConservative() {
        String seg = FamiliarityStrategy.buildSegment(character(),
                FamiliarityStrategy.Posture.CONSERVATIVE,
                new FamiliarityStrategy.DomainMatch("农事耕作", 6),
                seOf("农事耕作", 2), Map.of(), FamiliarityStrategy.ExperienceLevel.MEDIUM);
        assertTrue(seg.contains("农事耕作") && seg.contains("self-rated 2/5") && seg.contains("experience some"), seg);
    }

    /** Section assembly for the aggressive posture, where the character is fully confident. */
    @Test
    void buildSegmentAggressive() {
        String seg = FamiliarityStrategy.buildSegment(character(),
                FamiliarityStrategy.Posture.AGGRESSIVE,
                new FamiliarityStrategy.DomainMatch("农事耕作", 6),
                seOf("农事耕作", 5), Map.of(), FamiliarityStrategy.ExperienceLevel.HIGH);
        assertTrue(seg.contains("your own trade") && seg.contains("self-rated 5/5") && seg.contains("experience rich"), seg);
    }

    /** Section assembly for the balanced posture yields an empty string, so nothing is injected. */
    @Test
    void buildSegmentBalancedEmpty() {
        assertEquals("", FamiliarityStrategy.buildSegment(character(),
                FamiliarityStrategy.Posture.BALANCED,
                new FamiliarityStrategy.DomainMatch("农事耕作", 6),
                Map.of(), Map.of(), FamiliarityStrategy.ExperienceLevel.HIGH));
    }

    /** String truncation. */
    @Test
    void abbreviateTrims() {
        assertEquals("abc", FamiliarityStrategy.abbreviate("abc", 10));
        assertEquals("abcd…", FamiliarityStrategy.abbreviate("abcdefg", 4));
        assertNull(FamiliarityStrategy.abbreviate(null, 4));
        assertNull(FamiliarityStrategy.abbreviate("  ", 4));
    }
}
