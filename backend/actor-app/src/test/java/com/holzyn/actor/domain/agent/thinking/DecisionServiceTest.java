package com.holzyn.actor.domain.agent.thinking;

import com.holzyn.actor.domain.npc.profile.entity.ActorAgentProfile;
import com.holzyn.actor.domain.agent.brain.service.BrainProfileService;
import com.holzyn.actor.domain.agent.perception.PerceptionService;
import com.holzyn.actor.domain.growth.persona.service.PersonaService;
import com.holzyn.actor.domain.npc.profile.entity.ActorCharacter;
import com.holzyn.actor.shared.port.platform.PromptScenePort;
import com.holzyn.actor.shared.port.UsageMeter;
import com.holzyn.actor.domain.world.service.WorldClockService;
import com.holzyn.actor.shared.dto.ai.AiChatResult;
import com.holzyn.actor.ai.spring.AiSpringChatGateway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import com.holzyn.actor.domain.agent.thinking.service.PlanningService;
import com.holzyn.actor.domain.agent.context.AgentCallContext;
import com.holzyn.actor.shared.port.TraceContextPort;

/**
 * Unit tests for the thinking component, which took over ActionEngine.generateDecision (domain/agent/thinking, same
 * package).
 *
 * The O4 prompt engineering rewrite moved the decision output contract to the new ReAct contract: inside the
 * decision tag the action_type enum is continue, start_action, move_to, speak_to or wait, accompanied by reasoning,
 * action_detail, priority and expected_duration_minutes, and the programmatic fallback means keeping the current
 * behaviour, following the user decision to use continue as the fallback.
 *
 * They verify decision schema validation (static, new contract), the programmatic fallback (static, continue
 * semantics), the brainProfile gate (the programmatic tier decides programmatically at zero AI cost), the full-tier
 * AI decision chain (a success goes through schema validation) and the programmatic fallback after an AI failure
 * (continue).
 */
class DecisionServiceTest {

    private AiSpringChatGateway aiChatGateway;
    private PromptScenePort promptService;
    private BrainProfileService brainProfileService;
    private DecisionService service;

    @BeforeEach
    void setUp() {
        aiChatGateway = Mockito.mock(AiSpringChatGateway.class);
        promptService = Mockito.mock(PromptScenePort.class);
        UsageMeter usageLogService = Mockito.mock(UsageMeter.class);
        PerceptionService perceptionService = Mockito.mock(PerceptionService.class);
        WorldClockService worldClockService = Mockito.mock(WorldClockService.class);
        brainProfileService = Mockito.mock(BrainProfileService.class);
        // G1a: the profile service is the single source of the character facet text; it is field-injected with
        // @Autowired(required=false) and the tests backfill it by hand
        com.holzyn.actor.shared.port.growth.PersonaPort personaService =
                Mockito.mock(com.holzyn.actor.shared.port.growth.PersonaPort.class);
        // O6 G1a: the character card repository is gone because one main table remains, so the constructor takes no
        // cardRepository
        service = new DecisionService(aiChatGateway, promptService, usageLogService,
                perceptionService, worldClockService, brainProfileService, new ObjectMapper());
        ReflectionTestUtils.setField(service, "personaService", personaService);
        com.holzyn.actor.testsupport.PortStubs.fill(service);
    }

    private com.holzyn.actor.shared.dto.character.AgentProfileView profile(String brainLevel) {
        return com.holzyn.actor.testsupport.ViewFixtures.agent()
                .profileId(10L).agentType("special").agentRefId(3L).brainLevel(brainLevel).build();
    }

    private com.holzyn.actor.shared.dto.character.CharacterProfileView character() {
        return character(null);
    }

    private com.holzyn.actor.shared.dto.character.CharacterProfileView character(String stage) {
        return com.holzyn.actor.testsupport.ViewFixtures.profile()
                .id(3L).projectId(100L).name("林安").importance(4)
                .currentActivity("在茶馆喝茶").stage(stage).build();
    }

    /** Builds a JSON node of the new contract, whose fields may be customized. */
    private ObjectNode decisionNode(String actionType, String actionDetail, String reasoning) {
        ObjectNode node = new ObjectMapper().createObjectNode();
        node.put("action_type", actionType);
        node.put("action_detail", actionDetail);
        node.put("reasoning", reasoning);
        node.put("priority", 4);
        node.put("expected_duration_minutes", 30);
        return node;
    }

    /**
     * Decision schema validation (static, new contract): a valid decision passes, carrying the action_type enum,
     * action_detail and reasoning.
     */
    @Test
    void validateDecisionAcceptsValid() {
        ObjectNode node = decisionNode("move_to", "前往城东市场采购药材", "药材告急，需补货");
        node.put("target", "城东市场");
        Map<String, Object> d = DecisionService.validateDecision(node, new ObjectMapper());
        assertNotNull(d);
        assertEquals("move_to", d.get("actionType"));
        assertEquals("move", d.get("type"), "move_to 映射旧枚举 move");
        assertEquals(4, d.get("priority"));
        assertEquals(4, d.get("urgency"), "priority 映射旧键 urgency");
        assertEquals("前往城东市场采购药材", d.get("action"));
    }

    /**
     * Decision schema validation (static): an illegal action_type enum is rejected.
     */
    @Test
    void validateDecisionRejectsInvalidType() {
        ObjectNode node = decisionNode("teleport", "瞬移", "测试");
        assertNull(DecisionService.validateDecision(node, new ObjectMapper()));
    }

    /**
     * Decision schema validation (static, the O4 continue semantics): even continue must describe in action_detail
     * what is being continued.
     */
    @Test
    void validateDecisionRejectsBlankActionDetail() {
        ObjectNode node = decisionNode("start_action", "", "测试");
        assertNull(DecisionService.validateDecision(node, new ObjectMapper()));
    }

    /**
 * Decision schema validation (static, the timing-aware action adaptation): a wait action_type with a positive
     * wait_minutes yields a decision carrying waitMinutes, while a non-positive or missing value carries none, which
     * means immediate execution.
     */
    @Test
    void validateDecisionParsesWaitMinutes() {
        ObjectNode node = decisionNode("wait", "等集市散场再回河畔", "在等人");
        node.put("target", "河畔");
        node.put("wait_minutes", 30);
        Map<String, Object> d = DecisionService.validateDecision(node, new ObjectMapper());
        assertNotNull(d);
        assertEquals(30, d.get("waitMinutes"), "wait_minutes 正整数 → waitMinutes 字段");
        assertEquals("rest", d.get("type"), "wait 映射旧枚举 rest（等待类计划）");
    }

    @Test
    void validateDecisionIgnoresInvalidWaitMinutes() {
        ObjectNode node = decisionNode("start_action", "去河边打水", "取水");
        node.put("target", "河畔");
        node.put("wait_minutes", 0); // not a positive integer, so it is ignored and the action runs at once
        Map<String, Object> d = DecisionService.validateDecision(node, new ObjectMapper());
        assertNotNull(d);
        assertFalse(d.containsKey("waitMinutes"), "wait_minutes=0 不携带 waitMinutes");

        ObjectNode node2 = decisionNode("start_action", "去河边打水", "取水");
        node2.put("target", "河畔");
        Map<String, Object> d2 = DecisionService.validateDecision(node2, new ObjectMapper());
        assertFalse(d2.containsKey("waitMinutes"), "缺失 wait_minutes 不携带");
    }

    /**
     * O2 P1-1 foresight candidate capture (static, new contract adaptation): a candidates array makes the decision
     * map carry foresightCandidates, while a missing or empty array carries none, which is what lets ForesightService
     * record success=false.
     */
    @Test
    void validateDecisionCapturesForesightCandidates() {
        ObjectNode node = decisionNode("start_action", "去集市摊位买药", "备药");
        node.put("target", "集市摊位");
        var candidates = node.putArray("candidates");
        candidates.addObject().put("action", "先到集市摊位买药").put("consequence", "药到手能治病");
        candidates.addObject().put("action", "改去药庐").put("consequence", "更贵但稳妥");
        Map<String, Object> d = DecisionService.validateDecision(node, new ObjectMapper());
        assertNotNull(d);
        assertTrue(d.containsKey("foresightCandidates"));
        assertEquals(2, ((java.util.List<?>) d.get("foresightCandidates")).size());

        // No candidates, so nothing is carried
        ObjectNode node2 = decisionNode("start_action", "去集市摊位买药", "备药");
        node2.put("target", "集市摊位");
        Map<String, Object> d2 = DecisionService.validateDecision(node2, new ObjectMapper());
        assertNotNull(d2);
        assertFalse(d2.containsKey("foresightCandidates"), "无 candidates 不携带");
    }

    /**
     * Programmatic fallback (static, the O4 continue semantics): returns a keep-the-current-behaviour decision with
     * actionType=continue.
     */
    @Test
    void programmaticFallbackProducesReasonableDecision() {
        Map<String, Object> d = DecisionService.programmaticFallback("张三", 5, "清晨巡视领地");
        assertEquals("continue", d.get("actionType"), "程序化兜底=continue（继续当前行为）");
        assertEquals("custom", d.get("type"));
        assertTrue(String.valueOf(d.get("action")).contains("继续"));
        assertNotNull(d.get("reason"));
    }

    /**
     * The brainProfile gate: the programmatic tier, at zero AI cost, decides programmatically with continue semantics
     * and never calls the AI router.
     */
    @Test
    void programmaticBrainLevelSkipsAi() {
        when(brainProfileService.resolveByRef("npc:3")).thenReturn(profile("programmatic"));

        Map<String, Object> d = service.generateDecision(character(), 1L, "当前情境");

        verify(aiChatGateway, never()).chatCompletion(anyLong(), anyLong(), any(), any());
        assertEquals("continue", d.get("actionType"), "programmatic 档程序化兜底=continue 当前行为");
    }

    /**
     * The full-tier AI decision chain: the AI returns legal JSON inside a decision tag, schema validation passes and
     * the decision comes back.
     */
    @Test
    void fullBrainLevelUsesAiAndValidates() {
        when(brainProfileService.resolveByRef("npc:3")).thenReturn(profile("full"));
        when(promptService.actionGen(anyLong(), anyLong(), anyString(), anyString(), anyString(), any(), any(), any()))
                .thenReturn("行动生成 Prompt");
        String okJson = "<decision>{\"reasoning\":\"药材告急，需补货\",\"action_type\":\"move_to\","
                + "\"action_detail\":\"前往城东市场采购药材\",\"target\":\"城东市场\",\"priority\":5,"
                + "\"expected_duration_minutes\":30}</decision>";
        when(aiChatGateway.chatCompletion(anyLong(), anyLong(), any(), any()))
                .thenReturn(new AiChatResult(okJson, "test-model", 10, 5, 15, 1L));

        Map<String, Object> d = service.generateDecision(character(), 1L, "当前情境");

        assertNotNull(d);
        assertEquals("move_to", d.get("actionType"));
        assertEquals("move", d.get("type"));
        assertEquals(5, d.get("urgency"));
    }

    /**
     * The full-tier AI returns non-JSON and fails, so the programmatic fallback applies after the retries and keeps
     * the current behaviour, which never interrupts the feature.
     */
    @Test
    void fullBrainLevelFallsBackToProgrammaticOnAiFailure() {
        when(brainProfileService.resolveByRef("npc:3")).thenReturn(profile("full"));
        when(promptService.actionGen(anyLong(), anyLong(), anyString(), anyString(), anyString(), any(), any(), any()))
                .thenReturn("行动生成 Prompt");
        when(aiChatGateway.chatCompletion(anyLong(), anyLong(), any(), any()))
                .thenReturn(new AiChatResult("不是JSON", "test-model", 5, 2, 7, 1L));

        Map<String, Object> d = service.generateDecision(character(), 1L, "当前情境");

        assertEquals("continue", d.get("actionType"), "AI 失败走程序化兜底=continue 当前行为");
        assertTrue(String.valueOf(d.get("action")).contains("继续"), "兜底动作=继续当前行为（在茶馆喝茶）");
    }

    // ==================== Pre-check of the physiological danger zone ====================

    /**
 * Builds a danger-zone candidate; leaves npc with the candidate alone and PhysioDangerDecisions translates
     * it into the decision map.
     */
    private java.util.List<com.holzyn.actor.shared.dto.agent.SpaceCandidateView> dangerCandidates() {
        return java.util.List.of(new com.holzyn.actor.shared.dto.agent.SpaceCandidateView(
                "physio_danger", "前往云来茶馆用餐", "前往云来茶馆用餐（倾向 100%）",
                "云来茶馆", null, 1.0, false));
    }

    /**
     * The physiological danger-zone pre-check: a hit forces a programmatic decision at zero AI cost and runs ahead of
     * the logic gate and the AI decision chain, because a character about to starve must not keep idling while the
     * decision system is failing.
     */
    @Test
    void physioDangerForcesDecisionBeforeBrainLevel() {
        com.holzyn.actor.shared.port.character.PhysioPort physio =
                Mockito.mock(com.holzyn.actor.shared.port.character.PhysioPort.class);
        when(physio.dangerCandidates(anyLong(), anyLong())).thenReturn(dangerCandidates());
        ReflectionTestUtils.setField(service, "physioNeedService", physio);
        // Even on the full tier, where AI would run, a danger-zone hit must return the forced programmatic decision first
        when(brainProfileService.resolveByRef("npc:3")).thenReturn(profile("full"));

        Map<String, Object> d = service.generateDecision(character(), 1L, "当前情境");

        verify(aiChatGateway, never()).chatCompletion(anyLong(), anyLong(), any(), any());
        assertEquals("move_to", d.get("actionType"));
        assertEquals("前往云来茶馆用餐", d.get("action"));
        assertEquals(5, d.get("priority"), "危险区 priority=5（健康告急优先）");
    }

    /**
     * No danger in the physiological danger zone, so the original decision chain proceeds and the AI is called
     * normally.
     */
    @Test
    void physioDangerAbsentFallsThroughToAi() {
        com.holzyn.actor.shared.port.character.PhysioPort physio =
                Mockito.mock(com.holzyn.actor.shared.port.character.PhysioPort.class);
        when(physio.dangerCandidates(anyLong(), anyLong())).thenReturn(java.util.List.of());
        ReflectionTestUtils.setField(service, "physioNeedService", physio);
        when(brainProfileService.resolveByRef("npc:3")).thenReturn(profile("full"));
        when(promptService.actionGen(anyLong(), anyLong(), anyString(), anyString(), anyString(), any(), any(), any()))
                .thenReturn("行动生成 Prompt");
        String okJson = "<decision>{\"reasoning\":\"药材告急，需补货\",\"action_type\":\"move_to\","
                + "\"action_detail\":\"前往城东市场采购药材\",\"target\":\"城东市场\",\"priority\":5,"
                + "\"expected_duration_minutes\":30}</decision>";
        when(aiChatGateway.chatCompletion(anyLong(), anyLong(), any(), any()))
                .thenReturn(new AiChatResult(okJson, "test-model", 10, 5, 15, 1L));

        Map<String, Object> d = service.generateDecision(character(), 1L, "当前情境");

        assertNotNull(d);
        assertEquals("move_to", d.get("actionType"), "无危险 → AI 决策链照常");
    }

    // ==================== Pluggable BrainStrategy decision strategy chain (P2-3) ====================

    /** Builds a chain result, whose matched strategy, priority and post-processing flag are configurable. */
    private com.holzyn.actor.domain.agent.brain.strategy.DecisionOutcome outcome(
            String action, String hitStrategy, int priority, boolean postProcess) {
        Map<String, Object> d = new java.util.LinkedHashMap<>();
        d.put("actionType", "start_action");
        d.put("action", action);
        d.put("reasoning", "链产物");
        return new com.holzyn.actor.domain.agent.brain.strategy.DecisionOutcome(
                d, hitStrategy, priority, postProcess, java.util.List.of(hitStrategy + "✓命中"));
    }

    /**
     * With a router wired the strategy chain runs instead of the legacy inline pipeline, the AI is never called, and
     * the hit is returned after post-processing.
     */
    @Test
    void routerWiredRunsChainAndSkipsLegacy() {
        com.holzyn.actor.domain.agent.brain.strategy.BrainStrategyRouter router =
                Mockito.mock(com.holzyn.actor.domain.agent.brain.strategy.BrainStrategyRouter.class);
        when(router.decide(any())).thenReturn(outcome("去茶馆坐坐", "space_choice", 80, true));
        ReflectionTestUtils.setField(service, "brainStrategyRouter", router);
        when(brainProfileService.resolveByRef("npc:3")).thenReturn(profile("full"));

        Map<String, Object> d = service.generateDecision(character(), 1L, "当前情境");

        assertEquals("去茶馆坐坐", d.get("action"), "链产物作为决策返回");
        verify(router).decide(any());
        verify(aiChatGateway, never()).chatCompletion(anyLong(), anyLong(), any(), any());
    }

    /**
     * When the chain hits the programmatic fallback with postProcess=false, the result is returned directly and skips
     * post-processing.
     */
    @Test
    void routerWiredProgrammaticOutcomeSkipsPostProcess() {
        com.holzyn.actor.domain.agent.brain.strategy.BrainStrategyRouter router =
                Mockito.mock(com.holzyn.actor.domain.agent.brain.strategy.BrainStrategyRouter.class);
        when(router.decide(any())).thenReturn(
                outcome("继续在茶馆喝茶", "programmatic_fallback", 0, false));
        ReflectionTestUtils.setField(service, "brainStrategyRouter", router);
        when(brainProfileService.resolveByRef("npc:3")).thenReturn(profile("full"));

        Map<String, Object> d = service.generateDecision(character(), 1L, "当前情境");

        assertEquals("继续在茶馆喝茶", d.get("action"));
        assertEquals("start_action", d.get("actionType"), "兜底产物原样返回（无后处理改写）");
    }

    /** An empty chain falls back to the legacy inline pipeline, so the AI is called normally. */
    @Test
    void routerChainEmptyFallsBackToLegacy() {
        com.holzyn.actor.domain.agent.brain.strategy.BrainStrategyRouter router =
                Mockito.mock(com.holzyn.actor.domain.agent.brain.strategy.BrainStrategyRouter.class);
        when(router.decide(any())).thenReturn(null);
        ReflectionTestUtils.setField(service, "brainStrategyRouter", router);
        when(brainProfileService.resolveByRef("npc:3")).thenReturn(profile("full"));
        when(promptService.actionGen(anyLong(), anyLong(), anyString(), anyString(), anyString(), any(), any(), any()))
                .thenReturn("行动生成 Prompt");
        String okJson = "<decision>{\"reasoning\":\"药材告急，需补货\",\"action_type\":\"move_to\","
                + "\"action_detail\":\"前往城东市场采购药材\",\"target\":\"城东市场\",\"priority\":5,"
                + "\"expected_duration_minutes\":30}</decision>";
        when(aiChatGateway.chatCompletion(anyLong(), anyLong(), any(), any()))
                .thenReturn(new AiChatResult(okJson, "test-model", 10, 5, 15, 1L));

        Map<String, Object> d = service.generateDecision(character(), 1L, "当前情境");

        assertEquals("move_to", d.get("actionType"), "链空回退 legacy AI 决策链");
        verify(aiChatGateway).chatCompletion(anyLong(), anyLong(), any(), any());
    }

    /**
     * Real chain integration on the programmatic tier: the real router with the real PhysioDangerStrategy and
     * ProgrammaticFallbackStrategy. Without danger the tail fallback keeps the current behaviour at zero AI cost; with
     * danger the head forces the danger decision and returns it after post-processing.
     */
    @Test
    void realRouterProgrammaticChainDangerAndFallback() {
        com.holzyn.actor.shared.port.character.PhysioPort physio =
                Mockito.mock(com.holzyn.actor.shared.port.character.PhysioPort.class);
        when(physio.dangerCandidates(anyLong(), anyLong())).thenReturn(java.util.List.of());
        com.holzyn.actor.domain.agent.brain.strategy.PhysioDangerStrategy danger =
                new com.holzyn.actor.domain.agent.brain.strategy.PhysioDangerStrategy();
        ReflectionTestUtils.setField(danger, "physioPort", physio);
        com.holzyn.actor.domain.agent.brain.strategy.ProgrammaticFallbackStrategy fallback =
                new com.holzyn.actor.domain.agent.brain.strategy.ProgrammaticFallbackStrategy();
        com.holzyn.actor.domain.agent.brain.strategy.BrainStrategyRouter router =
                new com.holzyn.actor.domain.agent.brain.strategy.BrainStrategyRouter(
                        java.util.List.of(danger, fallback));
        ReflectionTestUtils.setField(service, "brainStrategyRouter", router);
        when(brainProfileService.resolveByRef("npc:3")).thenReturn(profile("programmatic"));

        // No danger, so the chain-tail programmatic fallback applies: continue at zero AI cost
        Map<String, Object> d = service.generateDecision(character(), 1L, "当前情境");
        assertEquals("continue", d.get("actionType"), "programmatic 档链尾兜底=continue 当前行为");
        verify(aiChatGateway, never()).chatCompletion(anyLong(), anyLong(), any(), any());

        // With danger the chain-head forces the danger decision, which comes back after post-processing at priority 5
        when(physio.dangerCandidates(anyLong(), anyLong())).thenReturn(dangerCandidates());
        d = service.generateDecision(character(), 1L, "当前情境");
        assertEquals("move_to", d.get("actionType"), "危险区命中链首强制");
        assertEquals(5, d.get("priority"));
        verify(aiChatGateway, never()).chatCompletion(anyLong(), anyLong(), any(), any());
    }

    /**
     * Real chain integration on the full tier: the real router with every strategy. The danger strategy misses, the
     * spatial strategy misses because nothing is wired, and the AI deep-thinking strategy hits, so responsibility
     * walks the chain by priority until the AI produces the decision.
     */
    @Test
    void realRouterFullChainDeliberateWins() {
        com.holzyn.actor.shared.port.character.PhysioPort physio =
                Mockito.mock(com.holzyn.actor.shared.port.character.PhysioPort.class);
        when(physio.dangerCandidates(anyLong(), anyLong())).thenReturn(java.util.List.of());
        com.holzyn.actor.domain.agent.brain.strategy.PhysioDangerStrategy danger =
                new com.holzyn.actor.domain.agent.brain.strategy.PhysioDangerStrategy();
        ReflectionTestUtils.setField(danger, "physioPort", physio);
        com.holzyn.actor.domain.agent.brain.strategy.SpaceChoiceStrategy space =
                new com.holzyn.actor.domain.agent.brain.strategy.SpaceChoiceStrategy();
        ReflectionTestUtils.setField(space, "decisionService", service);
        com.holzyn.actor.domain.agent.brain.strategy.DeliberateStrategy deliberate =
                new com.holzyn.actor.domain.agent.brain.strategy.DeliberateStrategy();
        ReflectionTestUtils.setField(deliberate, "decisionService", service);
        com.holzyn.actor.domain.agent.brain.strategy.ProgrammaticFallbackStrategy fallback =
                new com.holzyn.actor.domain.agent.brain.strategy.ProgrammaticFallbackStrategy();
        com.holzyn.actor.domain.agent.brain.strategy.BrainStrategyRouter router =
                new com.holzyn.actor.domain.agent.brain.strategy.BrainStrategyRouter(
                        java.util.List.of(danger, space, deliberate, fallback));
        ReflectionTestUtils.setField(service, "brainStrategyRouter", router);
        when(brainProfileService.resolveByRef("npc:3")).thenReturn(profile("full"));
        when(promptService.actionGen(anyLong(), anyLong(), anyString(), anyString(), anyString(), any(), any(), any()))
                .thenReturn("行动生成 Prompt");
        String okJson = "<decision>{\"reasoning\":\"药材告急，需补货\",\"action_type\":\"move_to\","
                + "\"action_detail\":\"前往城东市场采购药材\",\"target\":\"城东市场\",\"priority\":5,"
                + "\"expected_duration_minutes\":30}</decision>";
        when(aiChatGateway.chatCompletion(anyLong(), anyLong(), any(), any()))
                .thenReturn(new AiChatResult(okJson, "test-model", 10, 5, 15, 1L));

        Map<String, Object> d = service.generateDecision(character(), 1L, "当前情境");

        assertEquals("move_to", d.get("actionType"), "危险/空间未命中 → AI 深思产出");
        assertEquals("前往城东市场采购药材", d.get("action"));
        verify(aiChatGateway).chatCompletion(anyLong(), anyLong(), any(), any());
    }

    /**
     * Real chain integration of the developmental evolution: a restricted stage (CHILD) with the real stage_gating
     * strategy lets idle decisions be taken over by the stage behaviour, a programmatic skeleton at zero AI cost, since
     * the polish dependencies and growthProperties are not wired and the polish probability is 0; the output still goes
     * through the caller's post-processing.
     */
    @Test
    void realRouterChainStageGatingWinsForRestrictedStage() {
        com.holzyn.actor.shared.port.character.PhysioPort physio =
                Mockito.mock(com.holzyn.actor.shared.port.character.PhysioPort.class);
        when(physio.dangerCandidates(anyLong(), anyLong())).thenReturn(java.util.List.of());
        com.holzyn.actor.domain.agent.brain.strategy.PhysioDangerStrategy danger =
                new com.holzyn.actor.domain.agent.brain.strategy.PhysioDangerStrategy();
        ReflectionTestUtils.setField(danger, "physioPort", physio);
        com.holzyn.actor.domain.agent.brain.strategy.DevelopmentalGatingStrategy gating =
                com.holzyn.actor.testsupport.PortStubs.fill(new com.holzyn.actor.domain.agent.brain.strategy.DevelopmentalGatingStrategy());
        com.holzyn.actor.shared.port.growth.GrowthRuntimePort growthGate =
                org.mockito.Mockito.mock(com.holzyn.actor.shared.port.growth.GrowthRuntimePort.class);
        org.mockito.Mockito.when(growthGate.growthEnabled()).thenReturn(true);
        org.springframework.test.util.ReflectionTestUtils.setField(gating, "growthProperties", growthGate);
        com.holzyn.actor.domain.agent.brain.strategy.ProgrammaticFallbackStrategy fallback =
                new com.holzyn.actor.domain.agent.brain.strategy.ProgrammaticFallbackStrategy();
        com.holzyn.actor.domain.agent.brain.strategy.BrainStrategyRouter router =
                new com.holzyn.actor.domain.agent.brain.strategy.BrainStrategyRouter(
                        java.util.List.of(danger, gating, fallback));
        ReflectionTestUtils.setField(service, "brainStrategyRouter", router);
        when(brainProfileService.resolveByRef("npc:3")).thenReturn(profile("full"));
        var ch = character("CHILD");

        Map<String, Object> d = service.generateDecision(ch, 1L, null);

        assertEquals("start_action", d.get("actionType"), "受限阶段空闲 → 阶段行为接管（非 AI 深思）");
        assertNotNull(d.get("actionDetail"), "阶段行为文本产出");
        assertTrue(String.valueOf(d.get("reason")).contains("发育阶段行为"), "reason 标注阶段行为来源");
        verify(aiChatGateway, never()).chatCompletion(anyLong(), anyLong(), any(), any());
    }

    /**
     * Real chain integration of the developmental evolution: the adult stage (YOUTH) is unaffected by the stage gate,
     * since stage_gating does not apply, and the chain continues to AI deep thinking as it did before P2-3.
     */
    @Test
    void realRouterChainStageGatingSkipsAdult() {
        com.holzyn.actor.shared.port.character.PhysioPort physio =
                Mockito.mock(com.holzyn.actor.shared.port.character.PhysioPort.class);
        when(physio.dangerCandidates(anyLong(), anyLong())).thenReturn(java.util.List.of());
        com.holzyn.actor.domain.agent.brain.strategy.PhysioDangerStrategy danger =
                new com.holzyn.actor.domain.agent.brain.strategy.PhysioDangerStrategy();
        ReflectionTestUtils.setField(danger, "physioPort", physio);
        com.holzyn.actor.domain.agent.brain.strategy.DevelopmentalGatingStrategy gating =
                com.holzyn.actor.testsupport.PortStubs.fill(new com.holzyn.actor.domain.agent.brain.strategy.DevelopmentalGatingStrategy());
        com.holzyn.actor.shared.port.growth.GrowthRuntimePort growthGate =
                org.mockito.Mockito.mock(com.holzyn.actor.shared.port.growth.GrowthRuntimePort.class);
        org.mockito.Mockito.when(growthGate.growthEnabled()).thenReturn(true);
        org.springframework.test.util.ReflectionTestUtils.setField(gating, "growthProperties", growthGate);
        com.holzyn.actor.domain.agent.brain.strategy.DeliberateStrategy deliberate =
                new com.holzyn.actor.domain.agent.brain.strategy.DeliberateStrategy();
        ReflectionTestUtils.setField(deliberate, "decisionService", service);
        com.holzyn.actor.domain.agent.brain.strategy.ProgrammaticFallbackStrategy fallback =
                new com.holzyn.actor.domain.agent.brain.strategy.ProgrammaticFallbackStrategy();
        com.holzyn.actor.domain.agent.brain.strategy.BrainStrategyRouter router =
                new com.holzyn.actor.domain.agent.brain.strategy.BrainStrategyRouter(
                        java.util.List.of(danger, gating, deliberate, fallback));
        ReflectionTestUtils.setField(service, "brainStrategyRouter", router);
        when(brainProfileService.resolveByRef("npc:3")).thenReturn(profile("full"));
        var ch = character("YOUTH");
        when(promptService.actionGen(anyLong(), anyLong(), anyString(), anyString(), anyString(), any(), any(), any()))
                .thenReturn("行动生成 Prompt");
        String okJson = "<decision>{\"reasoning\":\"日常巡看\",\"action_type\":\"start_action\","
                + "\"action_detail\":\"在村里巡看一圈\",\"target\":\"\",\"priority\":3,"
                + "\"expected_duration_minutes\":30}</decision>";
        when(aiChatGateway.chatCompletion(anyLong(), anyLong(), any(), any()))
                .thenReturn(new AiChatResult(okJson, "test-model", 10, 5, 15, 1L));

        Map<String, Object> d = service.generateDecision(ch, 1L, null);

        assertEquals("start_action", d.get("actionType"));
        assertEquals("在村里巡看一圈", d.get("action"), "成年阶段走 AI 深思（不受阶段门控影响）");
        verify(aiChatGateway).chatCompletion(anyLong(), anyLong(), any(), any());
    }

    // ==================== Proactive memory retrieval (P1 item 2.1) ====================

    /**
     * The decision asks itself globally: a hit from proactiveRetrievalService holds a proactively-recalled section in
     * the AiCallContext, the AI deep thinking injects it into {{proactive_memory}} through the six-argument overload of
     * buildActionGenPrompt, and the decision clears the section when it ends.
     */
    @Test
    void deliberateInjectsProactiveSegmentIntoPrompt() throws Exception {
        com.holzyn.actor.domain.agent.memory.ProactiveRetrievalService pro =
                Mockito.mock(com.holzyn.actor.domain.agent.memory.ProactiveRetrievalService.class);
        when(pro.maybeRetrieve(eq(100L), eq("npc:3"), eq(1L), anyString()))
                .thenReturn(new com.holzyn.actor.domain.agent.memory.ProactiveRetrievalService.ProactiveResult(
                        "【主动想起】此刻你主动想起…", List.of(
                                new com.holzyn.actor.domain.agent.memory.ProactiveRetrievalService.Hit("mem", 11L, "上回交易的事"))));
        ReflectionTestUtils.setField(service, "proactiveRetrievalService", pro);
        when(brainProfileService.resolveByRef("npc:3")).thenReturn(profile("full"));
        when(promptService.actionGen(anyLong(), anyLong(), anyString(), anyString(), anyString(), anyString(),
                any(), any())).thenReturn("行动生成 Prompt（含主动想起段）");
        String okJson = "<decision>{\"reasoning\":\"想起上次交易\",\"action_type\":\"start_action\","
                + "\"action_detail\":\"再去张屠户铺子看看\",\"target\":\"张屠户铺子\",\"priority\":3,"
                + "\"expected_duration_minutes\":30}</decision>";
        when(aiChatGateway.chatCompletion(anyLong(), anyLong(), any(), any()))
                .thenReturn(new AiChatResult(okJson, "test-model", 10, 5, 15, 1L));

        Map<String, Object> d = service.generateDecision(character(), 1L, "准备去谈米价");

        assertNotNull(d);
        org.mockito.ArgumentCaptor<String> captor = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(promptService).actionGen(anyLong(), anyLong(), anyString(), anyString(), anyString(),
                captor.capture(), any(), any());
        assertEquals("【主动想起】此刻你主动想起…", captor.getValue(), "主动段注入 {{proactive_memory}}");
        // Decision finished: the proactive section has been cleared from the AiCallContext, which prevents a leak
        // through reused virtual threads
        assertNull(com.holzyn.actor.domain.agent.context.AgentCallContext.readProactiveSegment(),
                "generateDecision finally 清理主动段");
    }

    /**
     * Fallback cleanup at the end of a decision: even when the self-query misses and no section is held,
     * generateDecision still clears any leftover proactive section in its finally block, preventing a leak through
     * reused threads.
     */
    @Test
    void generateDecisionClearsProactiveSegmentInFinally() {
        // Preset a leftover proactive section, standing for an abnormal remnant of the previous decision
        com.holzyn.actor.domain.agent.context.AgentCallContext.holdProactiveSegment("【主动想起】残留");
        when(brainProfileService.resolveByRef("npc:3")).thenReturn(profile("programmatic"));

        Map<String, Object> d = service.generateDecision(character(), 1L, "当前情境");

        assertEquals("continue", d.get("actionType"));
        assertNull(com.holzyn.actor.domain.agent.context.AgentCallContext.readProactiveSegment(),
                "finally 清理残留主动段");
    }

    // ==================== MUSE strategy switching (P1 item 1.3) ====================

    /**
     * A hit from FamiliarityStrategy inside the strategy chain holds a strategy-preference section in the
     * AiCallContext, the AI deep thinking injects it into {{strategy_preference}} through the seven-argument overload of
     * buildActionGenPrompt, and the decision clears the section when it ends.
     */
    @Test
    void deliberateInjectsStrategyPreferenceIntoPrompt() throws Exception {
        com.holzyn.actor.domain.agent.context.AgentCallContext.holdStrategyPreference(
                "【策略偏好】面对「农事耕作」这类事你自认把握不大，更倾向谨慎行事");
        when(brainProfileService.resolveByRef("npc:3")).thenReturn(profile("full"));
        when(promptService.actionGen(anyLong(), anyLong(), anyString(), anyString(), anyString(),
                anyString(), anyString(), any())).thenReturn("行动生成 Prompt（含策略偏好段）");
        String okJson = "<decision>{\"reasoning\":\"没把握先稳一稳\",\"action_type\":\"start_action\","
                + "\"action_detail\":\"先到田头仔细看看再说\",\"target\":\"\",\"priority\":2,"
                + "\"expected_duration_minutes\":30}</decision>";
        when(aiChatGateway.chatCompletion(anyLong(), anyLong(), any(), any()))
                .thenReturn(new AiChatResult(okJson, "test-model", 10, 5, 15, 1L));

        Map<String, Object> d = service.generateDecision(character(), 1L, "田里的庄稼遭了虫害");

        assertNotNull(d);
        org.mockito.ArgumentCaptor<String> captor = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(promptService).actionGen(anyLong(), anyLong(), anyString(), anyString(), anyString(),
                anyString(), captor.capture(), any());
        assertEquals("【策略偏好】面对「农事耕作」这类事你自认把握不大，更倾向谨慎行事",
                captor.getValue(), "策略偏好段注入 {{strategy_preference}}");
        // Decision finished: the strategy preference section has been cleared from the AiCallContext, which prevents a
        // leak through reused virtual threads
        assertNull(com.holzyn.actor.domain.agent.context.AgentCallContext.readStrategyPreference(),
                "generateDecision finally 清理策略偏好段");
    }

    /**
     * Fallback cleanup at the end of a decision: even when no MUSE section is held, generateDecision still clears any
     * leftover strategy preference section in its finally block, preventing a leak through reused threads.
     */
    @Test
    void generateDecisionClearsStrategyPreferenceInFinally() {
        // Preset a leftover strategy preference section, standing for an abnormal remnant of the previous decision
        com.holzyn.actor.domain.agent.context.AgentCallContext.holdStrategyPreference("【策略偏好】残留");
        when(brainProfileService.resolveByRef("npc:3")).thenReturn(profile("programmatic"));

        Map<String, Object> d = service.generateDecision(character(), 1L, "当前情境");

        assertEquals("continue", d.get("actionType"));
        assertNull(com.holzyn.actor.domain.agent.context.AgentCallContext.readStrategyPreference(),
                "finally 清理残留策略偏好段");
    }

    /**
     * Zero-AI semantics of the programmatic tier: the self-query step does not run, so maybeRetrieve is never called.
     */
    @Test
    void programmaticSkipsProactiveRetrieval() {
        com.holzyn.actor.domain.agent.memory.ProactiveRetrievalService pro =
                Mockito.mock(com.holzyn.actor.domain.agent.memory.ProactiveRetrievalService.class);
        ReflectionTestUtils.setField(service, "proactiveRetrievalService", pro);
        when(brainProfileService.resolveByRef("npc:3")).thenReturn(profile("programmatic"));

        service.generateDecision(character(), 1L, "当前情境");

        Mockito.verify(pro, never()).maybeRetrieve(anyLong(), anyString(), anyLong(), anyString());
        Mockito.verify(aiChatGateway, never()).chatCompletion(anyLong(), anyLong(), any(), any());
    }

    // ==================== Potential world outlook injection (P1 item 3.2) ====================

    /**
     * A hit from WorldOutlookService injects a section on the outlook for the coming day into the AI deep thinking
     * through the eight-argument overload of action_gen and the {{world_outlook}} placeholder.
     */
    @Test
    void deliberateInjectsWorldOutlookIntoPrompt() throws Exception {
        com.holzyn.actor.shared.port.world.WorldPerceptionPort outlook =
                Mockito.mock(com.holzyn.actor.shared.port.world.WorldPerceptionPort.class);
        when(outlook.outlookSegment(100L)).thenReturn("【World outlook】明日粮价恐再涨，集市或有人抢购");
        ReflectionTestUtils.setField(service, "worldOutlookService", outlook);
        when(brainProfileService.resolveByRef("npc:3")).thenReturn(profile("full"));
        when(promptService.actionGen(anyLong(), anyLong(), anyString(), anyString(), anyString(),
                anyString(), anyString(), anyString())).thenReturn("行动生成 Prompt（含世界走向段）");
        String okJson = "<decision>{\"reasoning\":\"粮价要涨，先备粮\",\"action_type\":\"start_action\","
                + "\"action_detail\":\"去粮铺多买些米\",\"target\":\"粮铺\",\"priority\":3,"
                + "\"expected_duration_minutes\":30}</decision>";
        when(aiChatGateway.chatCompletion(anyLong(), anyLong(), any(), any()))
                .thenReturn(new AiChatResult(okJson, "test-model", 10, 5, 15, 1L));

        Map<String, Object> d = service.generateDecision(character(), 1L, "集市上米价又涨了");

        assertNotNull(d);
        org.mockito.ArgumentCaptor<String> captor = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(promptService).actionGen(anyLong(), anyLong(), anyString(), anyString(), anyString(),
                anyString(), anyString(), captor.capture());
        assertEquals("【World outlook】明日粮价恐再涨，集市或有人抢购", captor.getValue(),
                "世界走向段注入 {{world_outlook}}");
    }

    /**
     * The world outlook service is not wired and the field is null, so the existing old signature is used, nothing
     * changes and nothing throws.
     */
    @Test
    void deliberateWithoutWorldOutlookFallsBackToOldSignature() throws Exception {
        when(brainProfileService.resolveByRef("npc:3")).thenReturn(profile("full"));
        when(promptService.actionGen(anyLong(), anyLong(), anyString(), anyString(), anyString(), any(), any(), any()))
                .thenReturn("行动生成 Prompt");
        String okJson = "<decision>{\"reasoning\":\"正常决策\",\"action_type\":\"continue\","
                + "\"action_detail\":\"继续手头的事\",\"target\":\"\",\"priority\":1,"
                + "\"expected_duration_minutes\":30}</decision>";
        when(aiChatGateway.chatCompletion(anyLong(), anyLong(), any(), any()))
                .thenReturn(new AiChatResult(okJson, "test-model", 10, 5, 15, 1L));

        Map<String, Object> d = service.generateDecision(character(), 1L, "普通情境");

        assertNotNull(d);
        verify(promptService).actionGen(anyLong(), anyLong(), anyString(), anyString(), anyString(), any(), any(), any());
    }

    /**
     * WorldOutlookService throws, so the failure stays open and blocks nothing: the decision proceeds through the old
     * signature as usual.
     */
    @Test
    void deliberateWorldOutlookFailureIsFailOpen() throws Exception {
        com.holzyn.actor.shared.port.world.WorldPerceptionPort outlook =
                Mockito.mock(com.holzyn.actor.shared.port.world.WorldPerceptionPort.class);
        when(outlook.outlookSegment(100L)).thenThrow(new RuntimeException("世界走向服务故障"));
        ReflectionTestUtils.setField(service, "worldOutlookService", outlook);
        when(brainProfileService.resolveByRef("npc:3")).thenReturn(profile("full"));
        when(promptService.actionGen(anyLong(), anyLong(), anyString(), anyString(), anyString(), any(), any(), any()))
                .thenReturn("行动生成 Prompt");
        String okJson = "<decision>{\"reasoning\":\"正常决策\",\"action_type\":\"continue\","
                + "\"action_detail\":\"继续手头的事\",\"target\":\"\",\"priority\":1,"
                + "\"expected_duration_minutes\":30}</decision>";
        when(aiChatGateway.chatCompletion(anyLong(), anyLong(), any(), any()))
                .thenReturn(new AiChatResult(okJson, "test-model", 10, 5, 15, 1L));

        Map<String, Object> d = service.generateDecision(character(), 1L, "普通情境");

        assertNotNull(d, "世界走向故障不阻断决策");
        verify(promptService).actionGen(anyLong(), anyLong(), anyString(), anyString(), anyString(), any(), any(), any());
    }

    // ==================== Batch 3 of decision and perception: sections 2D and 2E prepended ====================

    /**
     * When the AI deep-thinking situation lacks the current-state section, as happens with a STIMULUS personality
     * stimulus, the decision prepends section 2D, the current world dynamics, and section 2E, the current state, through
     * the injector's decisionStatePrefix, so the action_gen situation carries both.
     */
    @Test
    void deliberateEnrichesStimulusSituationWithSegment2DAnd2E() throws Exception {
        com.holzyn.actor.domain.agent.context.AiContextInjector inj =
                Mockito.mock(com.holzyn.actor.domain.agent.context.AiContextInjector.class);
        when(inj.decisionStatePrefix(eq(100L), eq("npc:3"), any()))
                .thenReturn("【World now】青禾村历 0420年05月15日 06时00分 · 夏季\n"
                        + "【Current state】\n- 需求：饥饿 68/100（略饿）");
        ReflectionTestUtils.setField(service, "aiContextInjector", inj);
        when(brainProfileService.resolveByRef("npc:3")).thenReturn(profile("full"));
        when(promptService.actionGen(anyLong(), anyLong(), anyString(), anyString(), anyString(), any(), any(), any()))
                .thenReturn("行动生成 Prompt");
        String okJson = "<decision>{\"reasoning\":\"刺激判断\",\"action_type\":\"start_action\","
                + "\"action_detail\":\"去看看发生了什么\",\"target\":\"村口\",\"priority\":3,"
                + "\"expected_duration_minutes\":15}</decision>";
        when(aiChatGateway.chatCompletion(anyLong(), anyLong(), any(), any()))
                .thenReturn(new AiChatResult(okJson, "test-model", 10, 5, 15, 1L));

        Map<String, Object> d = service.generateDecision(character(), 1L, "【Character profile】沉稳守礼\n【Stimulus】村口传来骚动", true);

        assertNotNull(d);
        org.mockito.ArgumentCaptor<String> captor = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(promptService).actionGen(anyLong(), anyLong(), anyString(),
                captor.capture(), anyString(), any(), any(), any());
        String situation = captor.getValue();
        assertTrue(situation.contains("【World now】"), "应前置段2D: " + situation);
        assertTrue(situation.contains("【Current state】"), "应前置段2E: " + situation);
        assertTrue(situation.contains("【Stimulus】"), "原刺激情境保留: " + situation);
        assertTrue(situation.indexOf("【World now】") < situation.indexOf("【Stimulus】"),
                "段2D 应在刺激之前");
    }

    /**
     * A periodic perception situation already carries the current-state section, so nothing is prepended twice, which
     * protects the token budget.
     */
    @Test
    void deliberateSkipsEnrichmentWhenSituationAlreadyHasState() throws Exception {
        com.holzyn.actor.domain.agent.context.AiContextInjector inj =
                Mockito.mock(com.holzyn.actor.domain.agent.context.AiContextInjector.class);
        when(inj.decisionStatePrefix(anyLong(), anyString(), any()))
                .thenReturn("【World now】青禾村历 0420年05月15日 06时00分 · 夏季\n【Current state】\n- 需求");
        ReflectionTestUtils.setField(service, "aiContextInjector", inj);
        when(brainProfileService.resolveByRef("npc:3")).thenReturn(profile("full"));
        when(promptService.actionGen(anyLong(), anyLong(), anyString(), anyString(), anyString(), any(), any(), any()))
                .thenReturn("行动生成 Prompt");
        String okJson = "<decision>{\"reasoning\":\"正常决策\",\"action_type\":\"continue\","
                + "\"action_detail\":\"继续手头的事\",\"target\":\"\",\"priority\":1,"
                + "\"expected_duration_minutes\":30}</decision>";
        when(aiChatGateway.chatCompletion(anyLong(), anyLong(), any(), any()))
                .thenReturn(new AiChatResult(okJson, "test-model", 10, 5, 15, 1L));

        Map<String, Object> d = service.generateDecision(character(), 1L,
                "【当前所见】现在是青禾村历 0420年05月15日 06时00分，你在茶馆，正在喝茶。\n【Current state】\n- 需求：饥饿 68/100");

        assertNotNull(d);
        org.mockito.ArgumentCaptor<String> captor = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(promptService).actionGen(anyLong(), anyLong(), anyString(),
                captor.capture(), anyString(), any(), any(), any());
        String situation = captor.getValue();
        // The situation already carries the current-state section, so nothing is prepended and the single original
        // section passes through unchanged
        int stateCount = situation.split("【Current state】", -1).length - 1;
        assertEquals(1, stateCount, "已含状态段的情境不应重复注入: " + situation);
    }

    /**
     * P0-1: when the situation already carries the current-state section, sections 2D and 2E are not injected again,
     * but section 2F, the current whereabouts, must still be appended, because the engine's periodic perception
     * situation takes exactly this path and the world state must not be dropped merely because a state section already
     * exists.
     */
    @Test
    void deliberateAppendsLocalitySegmentEvenWhenStatePresent() throws Exception {
        com.holzyn.actor.domain.agent.context.AiContextInjector inj =
                Mockito.mock(com.holzyn.actor.domain.agent.context.AiContextInjector.class);
        when(inj.localitySegment(eq(100L), eq("npc:3"), any()))
                .thenReturn("【Where you are】河埠头\n- 刚刚的变化：有人把一只竹篮落在碾盘边");
        ReflectionTestUtils.setField(service, "aiContextInjector", inj);
        when(brainProfileService.resolveByRef("npc:3")).thenReturn(profile("full"));
        when(promptService.actionGen(anyLong(), anyLong(), anyString(), anyString(), anyString(), any(), any(), any()))
                .thenReturn("行动生成 Prompt");
        String okJson = "<decision>{\"reasoning\":\"去看看\",\"action_type\":\"start_action\","
                + "\"action_detail\":\"去碾盘边看看那只竹篮\",\"target\":\"河埠头\",\"priority\":3,"
                + "\"expected_duration_minutes\":15}</decision>";
        when(aiChatGateway.chatCompletion(anyLong(), anyLong(), any(), any()))
                .thenReturn(new AiChatResult(okJson, "test-model", 10, 5, 15, 1L));

        Map<String, Object> d = service.generateDecision(character(), 1L,
                "【当前所见】现在是青禾村历 0420年05月15日 06时00分，你在河埠头。\n【Current state】\n- 需求：饥饿 68/100");

        assertNotNull(d);
        org.mockito.ArgumentCaptor<String> captor = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(promptService).actionGen(anyLong(), anyLong(), anyString(),
                captor.capture(), anyString(), any(), any(), any());
        String situation = captor.getValue();
        assertTrue(situation.contains("【Where you are】"), "应追加段2F: " + situation);
        assertEquals(1, situation.split("【Current state】", -1).length - 1,
                "段2E 不应重复注入: " + situation);
    }

    /**
     * P0-1 deduplication: the situation already carries the whereabouts section, so a second copy is not appended.
     */
    @Test
    void deliberateDoesNotDuplicateLocalitySegment() throws Exception {
        com.holzyn.actor.domain.agent.context.AiContextInjector inj =
                Mockito.mock(com.holzyn.actor.domain.agent.context.AiContextInjector.class);
        ReflectionTestUtils.setField(service, "aiContextInjector", inj);
        when(brainProfileService.resolveByRef("npc:3")).thenReturn(profile("full"));
        when(promptService.actionGen(anyLong(), anyLong(), anyString(), anyString(), anyString(), any(), any(), any()))
                .thenReturn("行动生成 Prompt");
        String okJson = "<decision>{\"reasoning\":\"继续\",\"action_type\":\"continue\","
                + "\"action_detail\":\"继续手头的事\",\"target\":\"\",\"priority\":1,"
                + "\"expected_duration_minutes\":30}</decision>";
        when(aiChatGateway.chatCompletion(anyLong(), anyLong(), any(), any()))
                .thenReturn(new AiChatResult(okJson, "test-model", 10, 5, 15, 1L));

        Map<String, Object> d = service.generateDecision(character(), 1L,
                "【Current state】\n- 需求：饥饿 68/100\n【Where you are】河埠头\n- 这里眼下：石阶露水");

        assertNotNull(d);
        org.mockito.ArgumentCaptor<String> captor = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(promptService).actionGen(anyLong(), anyLong(), anyString(),
                captor.capture(), anyString(), any(), any(), any());
        assertEquals(1, captor.getValue().split("【Where you are】", -1).length - 1,
                "段2F 不应重复: " + captor.getValue());
        verify(inj, org.mockito.Mockito.never()).localitySegment(anyLong(), anyString(), any());
    }

    /**
     * P0-3: a stuck goal must reach the decision situation as a stuck-goals section, otherwise the goal merely
     * disappears from the active list and the character carries on as if nothing had happened.
     */
    @Test
    void deliberateAppendsStalledGoalSegment() throws Exception {
        PlanningService planning = Mockito.mock(PlanningService.class);
        when(planning.stalledGoalsSegment(eq(100L), eq("npc:3"), any()))
                .thenReturn("【Stalled goals】\n- 「攒钱修屋顶」已经 3 天没动过了。要么换个法子，要么就此认了。");
        ReflectionTestUtils.setField(service, "planningService", planning);
        when(brainProfileService.resolveByRef("npc:3")).thenReturn(profile("full"));
        when(promptService.actionGen(anyLong(), anyLong(), anyString(), anyString(), anyString(), any(), any(), any()))
                .thenReturn("行动生成 Prompt");
        String okJson = "<decision>{\"reasoning\":\"改道\",\"action_type\":\"start_action\","
                + "\"action_detail\":\"先去问问瓦匠的价钱\",\"target\":\"街上\",\"priority\":3,"
                + "\"expected_duration_minutes\":20}</decision>";
        when(aiChatGateway.chatCompletion(anyLong(), anyLong(), any(), any()))
                .thenReturn(new AiChatResult(okJson, "test-model", 10, 5, 15, 1L));

        Map<String, Object> d = service.generateDecision(character(), 1L, "【Current state】\n- 需求：饥饿 68/100");

        assertNotNull(d);
        org.mockito.ArgumentCaptor<String> captor = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(promptService).actionGen(anyLong(), anyLong(), anyString(),
                captor.capture(), anyString(), any(), any(), any());
        assertTrue(captor.getValue().contains("【Stalled goals】"), "应注入卡住目标段: " + captor.getValue());
    }

    /**
     * The injector is not wired and the field is null, so the situation passes through unchanged as it did before batch
     * 3, blocking nothing.
     */
    @Test
    void deliberateWithoutInjectorPassesSituationThrough() throws Exception {
        when(brainProfileService.resolveByRef("npc:3")).thenReturn(profile("full"));
        when(promptService.actionGen(anyLong(), anyLong(), anyString(), anyString(), anyString(), any(), any(), any()))
                .thenReturn("行动生成 Prompt");
        String okJson = "<decision>{\"reasoning\":\"正常决策\",\"action_type\":\"continue\","
                + "\"action_detail\":\"继续手头的事\",\"target\":\"\",\"priority\":1,"
                + "\"expected_duration_minutes\":30}</decision>";
        when(aiChatGateway.chatCompletion(anyLong(), anyLong(), any(), any()))
                .thenReturn(new AiChatResult(okJson, "test-model", 10, 5, 15, 1L));

        Map<String, Object> d = service.generateDecision(character(), 1L, "【Stimulus】普通刺激", true);

        assertNotNull(d);
        org.mockito.ArgumentCaptor<String> captor = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(promptService).actionGen(anyLong(), anyLong(), anyString(),
                captor.capture(), anyString(), any(), any(), any());
        assertEquals("【Stimulus】普通刺激", captor.getValue(), "无注入器 → 情境原样");
    }

    // ==================== D1 item 3: recent-action section (repetition guard) ====================

    /**
     * D1 item 3: the character's last few actions must really reach the action_gen situation as a section on what it
     * has just done.
     *
     * Asserting at this layer matters because the action-decision prompt reaches neither ops.ai_call_log, where
     * scene='action' only holds an empty step row and user_prompt is always NULL, nor the input.raw of the files under
     * data/ai-call-logs. A whole-database search, as the previous verification did, therefore cannot tell a missing
     * injection from a missing record. The situation argument of promptService.actionGen is the only seam of this chain
     * that can be rechecked offline: once a section is inside that argument it is necessarily inside the {{situation}}
     * placeholder of the template.
     */
    @Test
    void deliberateAppendsRecentActionsSegment() throws Exception {
        PlanningService planning = Mockito.mock(PlanningService.class);
        when(planning.recentActionsSegment(eq(100L), eq("npc:3"), anyInt()))
                .thenReturn("【What you just did】这一小时别再来一遍：\n- 在河埠头补网\n- 去米行问价");
        ReflectionTestUtils.setField(service, "planningService", planning);
        when(brainProfileService.resolveByRef("npc:3")).thenReturn(profile("full"));
        when(promptService.actionGen(anyLong(), anyLong(), anyString(), anyString(), anyString(), any(), any(), any()))
                .thenReturn("行动生成 Prompt");
        String okJson = "<decision>{\"reasoning\":\"换个活计\",\"action_type\":\"start_action\","
                + "\"action_detail\":\"去渡口帮人搬货\",\"target\":\"渡口\",\"priority\":3,"
                + "\"expected_duration_minutes\":30}</decision>";
        when(aiChatGateway.chatCompletion(anyLong(), anyLong(), any(), any()))
                .thenReturn(new AiChatResult(okJson, "test-model", 10, 5, 15, 1L));

        Map<String, Object> d = service.generateDecision(character(), 1L, "【Current state】\n- 需求：饥饿 68/100");

        assertNotNull(d);
        org.mockito.ArgumentCaptor<String> captor = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(promptService).actionGen(anyLong(), anyLong(), anyString(),
                captor.capture(), anyString(), any(), any(), any());
        String situation = captor.getValue();
        assertTrue(situation.contains("【What you just did】"),
                "近期行动段必须进入 action_gen 情境: " + situation);
        assertTrue(situation.contains("在河埠头补网"), "段内要带具体行动: " + situation);
        assertEquals(1, situation.split("【What you just did】", -1).length - 1,
                "同一段不得重复注入: " + situation);
        assertTrue(situation.indexOf("【Current state】") < situation.indexOf("【What you just did】"),
                "近期行动段追加在情境之后，不抢占原有段位: " + situation);
    }

    /**
     * The situation already carries the recent-action section, for instance because upstream perception assembled it,
     * so nothing is appended a second time.
     */
    @Test
    void deliberateDoesNotAppendRecentActionsTwice() throws Exception {
        PlanningService planning = Mockito.mock(PlanningService.class);
        when(planning.recentActionsSegment(anyLong(), anyString(), anyInt()))
                .thenReturn("【What you just did】这一小时别再来一遍：\n- 在河埠头补网");
        ReflectionTestUtils.setField(service, "planningService", planning);
        when(brainProfileService.resolveByRef("npc:3")).thenReturn(profile("full"));
        when(promptService.actionGen(anyLong(), anyLong(), anyString(), anyString(), anyString(), any(), any(), any()))
                .thenReturn("行动生成 Prompt");
        String okJson = "<decision>{\"reasoning\":\"继续\",\"action_type\":\"continue\","
                + "\"action_detail\":\"继续手头的事\",\"target\":\"\",\"priority\":1,"
                + "\"expected_duration_minutes\":30}</decision>";
        when(aiChatGateway.chatCompletion(anyLong(), anyLong(), any(), any()))
                .thenReturn(new AiChatResult(okJson, "test-model", 10, 5, 15, 1L));

        Map<String, Object> d = service.generateDecision(character(), 1L,
                "【Current state】\n- 需求：饥饿 68/100\n\n【What you just did】这一小时别再来一遍：\n- 补网");

        assertNotNull(d);
        org.mockito.ArgumentCaptor<String> captor = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(promptService).actionGen(anyLong(), anyLong(), anyString(),
                captor.capture(), anyString(), any(), any(), any());
        assertEquals(1, captor.getValue().split("【What you just did】", -1).length - 1,
                "已有则不再追加: " + captor.getValue());
    }

    // ==================== D12 decision situation snapshot (evidence surface) ====================

    /**
     * A section label only counts when its header really appears in the situation, not merely because it had a chance
     * to be injected.
     */
    @Test
    void segmentTagsReflectActualSegments() {
        assertEquals("2E,recent", DecisionService.segmentTags(
                        "【Current state】\n- 需求：饥饿 68/100\n\n【What you just did】这一小时别再来一遍：\n- 补网"),
                "两段都要标出来，且按声明顺序");
        assertEquals("2F,stalled", DecisionService.segmentTags("【Where you are】河埠头\n【Stalled goals】…"));
        assertEquals("无", DecisionService.segmentTags("普通情境，没有任何段头"), "无段头时不能瞎标");
        assertEquals("无", DecisionService.segmentTags(null));
        assertEquals("无", DecisionService.segmentTags("   "));
    }

    /**
     * The snapshot must land in agent_decision/prompt_snapshot and carry both the section labels and the raw situation
     * text, since this is the only place where production can recheck whether a section was injected; the original
     * prompt is stored neither in the database nor in a file.
     */
    @Test
    void snapshotWritesPromptSnapshotTrace() {
        TraceContextPort port = Mockito.mock(TraceContextPort.class);
        AgentCallContext.bind(port);
        try {
            ReflectionTestUtils.setField(service, "decisionPromptSnapshotEnabled", true);
            ReflectionTestUtils.setField(service, "decisionPromptSnapshotMaxChars", 4000);
            service.snapshotDecisionPrompt(character(),
                    "【Current state】\n- 需求：饥饿 68/100\n\n【What you just did】这一小时别再来一遍：\n- 在河埠头补网", 12345);

            org.mockito.ArgumentCaptor<String> content = org.mockito.ArgumentCaptor.forClass(String.class);
            org.mockito.ArgumentCaptor<String> snap = org.mockito.ArgumentCaptor.forClass(String.class);
            verify(port).recordStep(eq(100L), eq(3L), eq("agent_decision"), eq("prompt_snapshot"),
                    content.capture(), eq(0L), snap.capture());
            assertTrue(content.getValue().contains("段=2E,recent"), content.getValue());
            assertTrue(content.getValue().contains("prompt=12345"), content.getValue());
            assertTrue(snap.getValue().contains("【What you just did】"), "快照必须带情境原文: " + snap.getValue());
        } finally {
            AgentCallContext.bind(null);
        }
    }

    /**
     * With the switch off, or with no character, not a single row is written: the evidence can be switched off without
     * affecting decisions.
     */
    @Test
    void snapshotCanBeDisabled() {
        TraceContextPort port = Mockito.mock(TraceContextPort.class);
        AgentCallContext.bind(port);
        try {
            ReflectionTestUtils.setField(service, "decisionPromptSnapshotEnabled", false);
            service.snapshotDecisionPrompt(character(), "【Current state】…", 100);
            service.snapshotDecisionPrompt(null, "【Current state】…", 100);
            verify(port, never()).recordStep(anyLong(), any(), anyString(), anyString(), anyString(), anyLong(), any());
        } finally {
            AgentCallContext.bind(null);
        }
    }

    /**
     * An over-long situation is truncated at the limit and its original length is noted at the tail, so that a single
     * row cannot blow up the log table.
     */
    @Test
    void snapshotTruncatesLongSituation() {
        TraceContextPort port = Mockito.mock(TraceContextPort.class);
        AgentCallContext.bind(port);
        try {
            ReflectionTestUtils.setField(service, "decisionPromptSnapshotEnabled", true);
            ReflectionTestUtils.setField(service, "decisionPromptSnapshotMaxChars", 1000);
            String longSituation = "【Current state】" + "甲".repeat(3000);
            service.snapshotDecisionPrompt(character(), longSituation, 5000);

            org.mockito.ArgumentCaptor<String> snap = org.mockito.ArgumentCaptor.forClass(String.class);
            verify(port).recordStep(anyLong(), any(), anyString(), anyString(), anyString(), anyLong(), snap.capture());
            assertTrue(snap.getValue().startsWith("【Current state】"), "截断要保留段头: " + snap.getValue().length());
            assertTrue(snap.getValue().contains("截断"), "截断要有标记: " + snap.getValue().substring(990));
            assertTrue(snap.getValue().length() < longSituation.length(), "必须真的短于原文");
        } finally {
            AgentCallContext.bind(null);
        }
    }
}
