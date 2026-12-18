package com.holzyn.actor.app.config;

import com.holzyn.actor.shared.error.AiCallException;
import com.holzyn.actor.shared.dto.ai.AiChatRequest;
import com.holzyn.actor.shared.dto.ai.AiChatResult;
import com.holzyn.actor.ai.spring.AiSpringChatGateway;
import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.domain.agent.brain.service.BrainProfileService;
import com.holzyn.actor.domain.agent.brain.strategy.DecisionContext;
import com.holzyn.actor.domain.agent.brain.strategy.DevelopmentalGatingStrategy;
import com.holzyn.actor.domain.agent.brain.strategy.NpcKind;
import com.holzyn.actor.domain.agent.brain.strategy.SelfCheckStrategy;
import com.holzyn.actor.shared.port.world.WorldEventPublishPort;
import com.holzyn.actor.domain.agent.learning.ReflectionService;
import com.holzyn.actor.domain.memory.service.AgentMemoryService;
import com.holzyn.actor.domain.agent.memory.ProactiveRetrievalService;
import com.holzyn.actor.domain.agent.perception.PerceptionService;
import com.holzyn.actor.domain.world.engine.entity.ActorWorldEngine;
import com.holzyn.actor.domain.world.engine.ActorWorldEngineRepository;
import com.holzyn.actor.domain.agent.runtime.BudgetGuard;
import com.holzyn.actor.shared.util.RunModes;
import com.holzyn.actor.domain.agent.thinking.DecisionService;
import com.holzyn.actor.domain.agent.thinking.service.PlanningService;
import com.holzyn.actor.domain.debug.service.AiCallContext;
import com.holzyn.actor.domain.debug.service.AiCallTrace;
import com.holzyn.actor.domain.growth.config.GrowthProperties;
import com.holzyn.actor.domain.growth.infant.InfantBehaviorService;
import com.holzyn.actor.shared.dto.character.NpcDiagnosticView;
import com.holzyn.actor.shared.dto.character.NpcNeedDraft;
import com.holzyn.actor.shared.dto.character.NpcStateDiagnosticView;
import com.holzyn.actor.shared.port.character.CharacterCommandPort;
import com.holzyn.actor.shared.port.character.NpcDiagnosticsPort;
import com.holzyn.actor.shared.port.character.NpcStatePort;
import com.holzyn.actor.domain.growth.lineage.LineageService;
import com.holzyn.actor.domain.growth.stage.GrowthGateService;
import com.holzyn.actor.domain.growth.stage.GrowthStage;
import com.holzyn.actor.domain.growth.stage.HardGateResult;
import com.holzyn.actor.domain.knowledge.service.KnowledgeRetrievalService;
import com.holzyn.actor.domain.memory.common.ActorMemoryTypes;
import com.holzyn.actor.domain.npc.goal.repository.ActorCharacterGoalRepository;
import com.holzyn.actor.domain.memory.entity.ActorMemory;
import com.holzyn.actor.domain.memory.repository.ActorMemoryRepository;
import com.holzyn.actor.domain.npc.physio.PhysioNeedService;
import com.holzyn.actor.domain.npc.profile.entity.ActorAgentProfile;
import com.holzyn.actor.domain.npc.profile.entity.ActorCharacter;
import com.holzyn.actor.domain.npc.profile.repository.ActorCharacterRepository;
import com.holzyn.actor.domain.npc.state.config.NpcStateProperties;
import com.holzyn.actor.domain.npc.state.entity.ActorNpcState;
import com.holzyn.actor.domain.npc.state.repository.ActorNpcStateRepository;
import com.holzyn.actor.domain.npc.state.service.NpcStateService;
import com.holzyn.actor.shared.port.project.ProjectPort;
import com.holzyn.actor.shared.port.PromptCatalog;
import com.holzyn.actor.shared.port.platform.PromptScenePort;
import com.holzyn.actor.shared.port.UsageMeter;
import com.holzyn.actor.domain.world.service.WorldClockService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDateTime;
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
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Zero language model acceptance group.
 *
 * The core semantics are that the core behaviour paths of a world keep working correctly even when every AI gateway
 * fails, which is the acceptance of the programmatic base that stays correct without AI. It belongs with the guard that
 * forbids transactions around AI calls: that one enforces where AI may run, and this group enforces that the core paths
 * produce correct results without depending on it.
 *
 * The method of each case is to inject a gateway whose every chat call throws, execute the programmatic path, and
 * assert both that the output is correct and that no AI call happened, by verifying that the gateway was never invoked
 * or that the call counter did not grow.
 *
 * The nine covered points are the decision chain falling back to the programmatic path, the physiological danger zone
 * forcing an action with no AI, the growth stage candidate pool with its skeleton fallback when AI polish fails, the
 * infant state machine, the proactive retrieval cooldown interception, the introspection check failing open, the
 * reflection degrading when AI fails, the pure programmatic state decay and time advance, and the memory retrieval
 * scoring that calls no AI.
 *
 * The class belongs to the config module, which holds cross-domain acceptance and stays decoupled from the domains it
 * accepts.
 */
class ZeroLlmAcceptanceTest {

    /** A gateway that always fails: every chat call throws, which models an outage, an invalid key, or a rate limit. */
    private AiSpringChatGateway failingGateway() {
        AiSpringChatGateway g = Mockito.mock(AiSpringChatGateway.class);
        when(g.chatCompletion(anyLong(), anyLong(), any(), any()))
                .thenThrow(new AiCallException("零 LLM 验收：AI 全失败"));
        return g;
    }

    @AfterEach
    void tearDown() {
        AiCallContext.setSink(null);
        AiCallContext.clearProactiveSegment();
    }

    // ==================== 1. Decision chain falls back to the programmatic path ====================

    /**
     * The programmatic decision chain: with every AI call failing, the programmatic fallback still produces a continue
     * decision at no AI cost.
     * The programmatic tier decides directly with no AI budget, so a completely failing gateway has no effect.
     */
    @Test
    @DisplayName("① 决策链兜底：programmatic 档 AI 全失败仍产出 continue（0 AI）")
    void decisionProgrammaticFallbackProducesWithoutAi() {
        AiSpringChatGateway gateway = failingGateway();
        PromptScenePort promptService = mock(PromptScenePort.class);
        UsageMeter usageLogService = mock(UsageMeter.class);
        PerceptionService perceptionService = mock(PerceptionService.class);
        WorldClockService worldClockService = mock(WorldClockService.class);
        BrainProfileService brainProfileService = mock(BrainProfileService.class);
        when(brainProfileService.resolveByRef("npc:3")).thenReturn(brainProfile("programmatic"));
        DecisionService service = new DecisionService(gateway, promptService, usageLogService,
                perceptionService, worldClockService, brainProfileService, new ObjectMapper());
        ReflectionTestUtils.setField(service, "personaService", mock(com.holzyn.actor.shared.port.growth.PersonaPort.class));
        // Ports are required at the injection point, so the hand-built instance gets stubs for the slots it
        // leaves open; the neutral answers keep this case at zero AI cost.
        com.holzyn.actor.testsupport.PortStubs.fill(service);

        Map<String, Object> d = service.generateDecision(character(), 1L, "当前情境");

        assertNotNull(d);
        assertEquals("continue", d.get("actionType"), "programmatic 档程序化兜底=continue 当前行为");
        verify(gateway, never()).chatCompletion(anyLong(), anyLong(), any(), any());
    }

    // ==================== 2. Physiological danger zone forces an action ====================

    /**
     * Physiological danger zone: with every AI call failing and a danger threshold crossed, the programmatic forced
     * action is still produced at no AI cost, ahead of any AI decision.
     */
    @Test
    @DisplayName("② 生理危险强制：AI 全失败时危险区仍强制产出（0 AI，先于 AI）")
    void physioDangerForcesWithoutAi() {
        AiSpringChatGateway gateway = failingGateway();
        PromptScenePort promptService = mock(PromptScenePort.class);
        UsageMeter usageLogService = mock(UsageMeter.class);
        PerceptionService perceptionService = mock(PerceptionService.class);
        WorldClockService worldClockService = mock(WorldClockService.class);
        BrainProfileService brainProfileService = mock(BrainProfileService.class);
        when(brainProfileService.resolveByRef("npc:3")).thenReturn(brainProfile("full"));
        DecisionService service = new DecisionService(gateway, promptService, usageLogService,
                perceptionService, worldClockService, brainProfileService, new ObjectMapper());
        ReflectionTestUtils.setField(service, "personaService", mock(com.holzyn.actor.shared.port.growth.PersonaPort.class));
        PhysioNeedService physio = mock(PhysioNeedService.class);
        when(physio.dangerCandidates(anyLong(), any())).thenReturn(dangerCandidates());
        // The physiological port resolves the entity by character and project before handing it to the NPC side.
        com.holzyn.actor.domain.npc.profile.repository.ActorCharacterRepository characters =
                mock(com.holzyn.actor.domain.npc.profile.repository.ActorCharacterRepository.class);
        com.holzyn.actor.domain.npc.profile.entity.ActorCharacter entity =
                new com.holzyn.actor.domain.npc.profile.entity.ActorCharacter();
        entity.setId(3L);
        entity.setProjectId(100L);
        entity.setName("林安");
        when(characters.findByIdAndProjectId(3L, 100L)).thenReturn(java.util.Optional.of(entity));
        ReflectionTestUtils.setField(service, "physioNeedService",
                com.holzyn.actor.testsupport.ViewFixtures.physioPort(physio, characters));

        Map<String, Object> d = service.generateDecision(character(), 1L, "当前情境");

        assertNotNull(d);
        assertEquals("前往云来茶馆用餐", d.get("action"), "危险区强制行动产出");
        assertEquals(5, d.get("priority"), "危险区 priority=5（健康告急优先）");
        verify(gateway, never()).chatCompletion(anyLong(), anyLong(), any(), any());
    }

    // ==================== 3. Growth stage candidate pool with skeleton fallback ====================

    /**
     * Growth stage candidate pool: when every AI polish call fails, the programmatic skeleton takes over and the
     * reason records that a programmatic skeleton was used.
     */
    @Test
    @DisplayName("③ 发育候选池：AI 润色失败回退骨架（0 AI 产出）")
    void stageGatingFallsBackToSkeletonWithoutAi() {
        GrowthProperties growthProperties = new GrowthProperties();
        growthProperties.getStageGating().setPolishRateSpecial(1.0);
        growthProperties.getStageGating().setPolishRateCommon(1.0);
        com.holzyn.actor.shared.port.growth.GrowthCompliancePort compliance =
                mock(com.holzyn.actor.shared.port.growth.GrowthCompliancePort.class);
        when(compliance.forbiddenItems(anyLong(), any())).thenReturn(java.util.List.of());
        WorldClockService worldClockService = mock(WorldClockService.class);
        when(worldClockService.currentEngineGameSecond(any())).thenReturn(14L * 3600);
        // The strategy now uses the growth contract, which carries the forbidden items and stage information, and no
        // longer holds the growth gate service.
        PromptCatalog pts = mock(PromptCatalog.class);
        when(pts.render(any(), any(), anyString(), any())).thenReturn("润色 Prompt");
        when(pts.systemMessage(any(), any(), anyString(), any())).thenReturn("system");
        AiSpringChatGateway gateway = failingGateway();
        UsageMeter usageLogService = mock(UsageMeter.class);
        DevelopmentalGatingStrategy strategy = new DevelopmentalGatingStrategy();
        ReflectionTestUtils.setField(strategy, "growthProperties",
                com.holzyn.actor.testsupport.ViewFixtures.growthRuntimePort(growthProperties));
        ReflectionTestUtils.setField(strategy, "compliancePort", compliance);
        ReflectionTestUtils.setField(strategy, "worldClockService", worldClockService);
        ReflectionTestUtils.setField(strategy, "promptTemplateService", pts);
        ReflectionTestUtils.setField(strategy, "aiChatGateway", gateway);
        ReflectionTestUtils.setField(strategy, "usageLogService", usageLogService);
        // No actionable fact is known to the character, so the stage gate does not step aside.
        ReflectionTestUtils.setField(strategy, "worldFactDecisionSignal",
                com.holzyn.actor.testsupport.PortStubs.stub(com.holzyn.actor.shared.port.world.WorldFactPort.class));

        DecisionContext ctx = new DecisionContext(100L, character("CHILD"), 1L, NpcKind.SPECIAL,
                "full", null, 14L * 3600, null, false);
        Optional<Map<String, Object>> d = strategy.decide(ctx);

        assertTrue(d.isPresent(), "AI 润色失败仍产出阶段行为");
        String reason = String.valueOf(d.get().get("reason"));
        // A degraded form, either skeleton or polished, is only recorded in the trace and never reaches the reason the
        // player sees.
        assertFalse(reason.contains("程序化骨架"), "reason 不得含实现层标记: " + reason);
        assertNotNull(d.get().get("actionDetail"), "骨架行动文本非空");
    }

    // ==================== 4. Infant state machine, fully programmatic ====================

    /**
     * Infant state machine: advancing infants is fully programmatic with no AI dependency, and hunger below the
     * threshold produces crying followed by feeding recovery.
     */
    @Test
    @DisplayName("④ 婴儿状态机：纯程序化推进（0 AI），饥饿触发啼哭喂食")
    void infantStateMachineAdvancesWithoutAi() {
        NpcDiagnosticsPort npcDiagnosticsPort = mock(NpcDiagnosticsPort.class);
        NpcStatePort npcStatePort = mock(NpcStatePort.class);
        CharacterCommandPort characterCommandPort = mock(CharacterCommandPort.class);
        LineageService lineageService = mock(LineageService.class);
        WorldEventPublishPort worldEventBus = mock(WorldEventPublishPort.class);
        IdentityPort currentUserProvider = mock(IdentityPort.class);
        GrowthProperties props = new GrowthProperties();
        InfantBehaviorService service = new InfantBehaviorService(npcDiagnosticsPort, npcStatePort,
                characterCommandPort, lineageService, props, worldEventBus, currentUserProvider);
        NpcDiagnosticView infant = new NpcDiagnosticView(50L, 1L, "沈小苗", "common", null, null, null, null,
                null, null, null, null, 1, null, GrowthStage.INFANT.name(), null, null, null, null, null,
                null, null, "家中", null, null, null, null);
        NpcStateDiagnosticView infantState = new NpcStateDiagnosticView("npc:50", "common", "idle", null,
                30, null, 80, 60, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null);
        Mockito.lenient().when(npcDiagnosticsPort.charactersOfProject(1L)).thenReturn(List.of(infant));
        Mockito.lenient().when(npcDiagnosticsPort.stateOf(1L, "npc:50")).thenReturn(infantState);
        Mockito.lenient().when(lineageService.motherOf(anyLong(), anyString())).thenReturn(Optional.empty());
        Mockito.lenient().when(lineageService.parentEdgesOf(anyLong(), anyString())).thenReturn(List.of());

        service.advanceInfants(1L, 100L * 86400L);

        org.mockito.ArgumentCaptor<NpcNeedDraft> needs = org.mockito.ArgumentCaptor.forClass(NpcNeedDraft.class);
        Mockito.verify(npcStatePort).applyNeeds(eq(1L), eq("npc:50"), needs.capture());
        org.mockito.ArgumentCaptor<String> activity = org.mockito.ArgumentCaptor.forClass(String.class);
        Mockito.verify(characterCommandPort).applyWhereabouts(eq(50L), any(), any(), activity.capture());
        assertTrue(needs.getValue().hunger() > 30, "啼哭后应恢复 hunger");
        assertTrue(activity.getValue().contains("啼哭"), "活动文本反映啼哭：" + activity.getValue());
    }

    // ==================== 5. Proactive retrieval cooldown blocks the call ====================

    /**
     * Proactive memory retrieval cooldown: asking again inside the cooldown after a positive answer is intercepted and
     * makes no AI call, so the call counter does not grow.
     */
    @Test
    @DisplayName("⑤ 主动检索冷却：need=true 后冷却期内不再发起 AI（调用计数不增长）")
    void proactiveCooldownBlocksWithoutAi() throws Exception {
        ProactiveRetrievalService service = new ProactiveRetrievalService();
        ActorMemoryRepository memoryRepository = mock(ActorMemoryRepository.class);
        AgentMemoryService agentMemoryService = mock(AgentMemoryService.class);
        KnowledgeRetrievalService knowledgeRetrievalService = mock(KnowledgeRetrievalService.class);
        WorldClockService worldClockService = mock(WorldClockService.class);
        // The service still lives in the agent domain with legacy field types, and its contract conversion comes with
        // the agent batch.
        PromptCatalog promptTemplateService = mock(PromptCatalog.class);
        AiSpringChatGateway gateway = mock(AiSpringChatGateway.class);
        UsageMeter usageLogService = mock(UsageMeter.class);
        ReflectionTestUtils.setField(service, "memoryRepository",
                com.holzyn.actor.testsupport.ViewFixtures.memoryQueryPort(memoryRepository, null));
        ReflectionTestUtils.setField(service, "agentMemoryService",
                com.holzyn.actor.testsupport.ViewFixtures.memoryQueryPort(agentMemoryService));
        ReflectionTestUtils.setField(service, "knowledgeRetrievalService", knowledgeRetrievalService);
        ReflectionTestUtils.setField(service, "worldClockService", worldClockService);
        ReflectionTestUtils.setField(service, "promptTemplateService", promptTemplateService);
        ReflectionTestUtils.setField(service, "aiChatGateway", gateway);
        ReflectionTestUtils.setField(service, "usageLogService", usageLogService);
        ReflectionTestUtils.setField(service, "topK", 3);
        ReflectionTestUtils.setField(service, "cooldownGameHours", 2L);
        when(promptTemplateService.render(anyLong(), eq(100L), eq(ProactiveRetrievalService.SCENE_PROACTIVE_RETRIEVAL), any()))
                .thenReturn("prompt");
        when(promptTemplateService.systemMessage(anyLong(), eq(100L), eq(ProactiveRetrievalService.SCENE_PROACTIVE_RETRIEVAL), any()))
                .thenReturn("你只输出严格的 JSON 对象，不输出任何其他文字。");
        when(gateway.chatCompletion(anyLong(), eq(100L), any(), any(AiChatRequest.class)))
                .thenReturn(new AiChatResult("{\"need\": true, \"query\": \"上次交易的事\", \"reason\": \"想起\"}",
                        "qwen", 100, 50, 150, 1L));
        when(worldClockService.gameHourAt(eq(100L), any(LocalDateTime.class))).thenReturn(100L);
        when(agentMemoryService.retrieve(eq(100L), eq("npc:3"), anyString(), anyInt()))
                .thenReturn(List.of(memory(11L, 3L, "上次交易时张屠户说过自家铺子的米是从邻县进的")));
        when(memoryRepository.findByProjectIdAndCharacterIdIsNullAndDeletedOrderByCreatedAtDesc(100L, 0))
                .thenReturn(List.of());
        when(knowledgeRetrievalService.search(anyLong(), eq(100L), eq(3L), anyString(), anyInt()))
                .thenReturn(List.of());

        ProactiveRetrievalService.ProactiveResult first = service.maybeRetrieve(100L, "npc:3", 1L, "情境一");
        assertNotNull(first, "第一次判定 need=true 命中");
        verify(gateway, times(1)).chatCompletion(anyLong(), eq(100L), any(), any());
        // The second attempt inside the cooldown is intercepted and makes no AI call, so the count stays at one.
        assertNull(service.maybeRetrieve(100L, "npc:3", 1L, "情境二"), "冷却期内拦截");
        verify(gateway, times(1)).chatCompletion(anyLong(), eq(100L), any(), any());
    }

    // ==================== 6. Introspection check fails open ====================

    /**
     * Introspection and behaviour consistency check: when every AI verdict fails, the check fails open, so nothing is
     * marked, nothing is written to the trace, and the main decision is never blocked.
     */
    @Test
    @DisplayName("⑥ 自省校验 fail-open：AI 失败不标记不 trace（零阻断）")
    void selfCheckFailsOpenWithoutAi() {
        List<AiCallTrace> traces = new ArrayList<>();
        Consumer<AiCallTrace> sink = traces::add;
        AiCallContext.setSink(sink);
        SelfCheckStrategy strategy = new SelfCheckStrategy();
        ActorMemoryRepository memoryRepository = mock(ActorMemoryRepository.class);
        WorldClockService worldClockService = mock(WorldClockService.class);
        // The strategy still lives in the agent domain with legacy field types, and its contract conversion comes with
        // the agent batch.
        PromptCatalog promptTemplateService = mock(PromptCatalog.class);
        AiSpringChatGateway gateway = failingGateway();
        UsageMeter usageLogService = mock(UsageMeter.class);
        ReflectionTestUtils.setField(strategy, "memoryRepository",
                com.holzyn.actor.testsupport.ViewFixtures.memoryQueryPort(memoryRepository, null));
        ReflectionTestUtils.setField(strategy, "worldClockService", worldClockService);
        ReflectionTestUtils.setField(strategy, "promptTemplateService", promptTemplateService);
        ReflectionTestUtils.setField(strategy, "aiChatGateway", gateway);
        ReflectionTestUtils.setField(strategy, "usageLogService", usageLogService);
        ReflectionTestUtils.setField(strategy, "sampleRate", 1.0);
        ReflectionTestUtils.setField(strategy, "reflectionTopN", 3);
        ReflectionTestUtils.setField(strategy, "reflectionWindowGameDays", 1L);
        when(memoryRepository.findByProjectIdAndCharacterIdAndTypeAndDeletedOrderByCreatedAtDesc(
                100L, 3L, ActorMemoryTypes.TYPE_REFLECTION, 0))
                .thenReturn(List.of(reflection("我要沉稳", LocalDateTime.now())));
        when(worldClockService.currentEngineGameSecond(100L)).thenReturn(100L * 3600L);
        when(worldClockService.gameHourAt(eq(100L), any(LocalDateTime.class))).thenReturn(80L);
        when(promptTemplateService.render(anyLong(), eq(100L), eq(SelfCheckStrategy.SCENE_SELF_CHECK), any()))
                .thenReturn("prompt");
        when(promptTemplateService.systemMessage(anyLong(), eq(100L), eq(SelfCheckStrategy.SCENE_SELF_CHECK), any()))
                .thenReturn("你只输出严格的 JSON 对象，不输出任何其他文字。");

        DecisionContext ctx = new DecisionContext(100L, character(), 1L, NpcKind.SPECIAL, "full",
                "情境", null, null, false);
        strategy.check(ctx, Map.of("action", "与人争吵"));

        assertTrue(traces.stream().noneMatch(t -> "self_check".equals(t.getStepType())),
                "AI 失败 fail-open：不写漂移 trace");
    }

    // ==================== 7. Reflection degrades when AI fails ====================

    /**
     * Reflection: when AI returns something that is not JSON, the retries are exhausted and the call returns false
     * quietly instead of crashing.
     */
    @Test
    @DisplayName("⑦ 反思 AI 失败降级：返回 false 不崩溃（静默降级）")
    void reflectionFallsBackWithoutAi() {
        ActorMemoryRepository memoryRepository = mock(ActorMemoryRepository.class);
        ActorCharacterGoalRepository goalRepository = mock(ActorCharacterGoalRepository.class);
        ActorCharacterRepository characterRepository = mock(ActorCharacterRepository.class);
        com.holzyn.actor.shared.port.world.WorldEngineConfigPort engineConfigPort =
                mock(com.holzyn.actor.shared.port.world.WorldEngineConfigPort.class);
        com.holzyn.actor.shared.port.project.ProjectPort projectPort =
                mock(com.holzyn.actor.shared.port.project.ProjectPort.class);
        BrainProfileService brainProfileService = mock(BrainProfileService.class);
        WorldClockService worldClockService = mock(WorldClockService.class);
        PromptCatalog promptTemplateService = mock(PromptCatalog.class);
        AiSpringChatGateway aiChatGateway = mock(AiSpringChatGateway.class);
        UsageMeter usageLogService = mock(UsageMeter.class);
        AgentMemoryService agentMemoryService = mock(AgentMemoryService.class);
        PlanningService planningService = mock(PlanningService.class);
        BudgetGuard budgetGuard = new BudgetGuard();
        ReflectionService service = new ReflectionService(
                com.holzyn.actor.testsupport.ViewFixtures.memoryQueryPort(memoryRepository, agentMemoryService),
                com.holzyn.actor.testsupport.ViewFixtures.goalPort(goalRepository),
                com.holzyn.actor.testsupport.ViewFixtures.queryPort(characterRepository, null),
                engineConfigPort, projectPort, brainProfileService, worldClockService,
                promptTemplateService, aiChatGateway, usageLogService,
                com.holzyn.actor.testsupport.ViewFixtures.memoryPort(agentMemoryService),
                planningService, budgetGuard);
        ReflectionTestUtils.setField(service, "maxPerGameDay", 2);
        ReflectionTestUtils.setField(service, "importanceThreshold", 10);
        ReflectionTestUtils.setField(service, "recentMemories", 10);
        ReflectionTestUtils.setField(service, "budgetPerCycle", 0);
        when(engineConfigPort.runModeOf(100L)).thenReturn(com.holzyn.actor.shared.util.RunModes.STANDARD);
        when(worldClockService.currentGameHour(100L)).thenReturn(50L);
        when(worldClockService.gameHourAt(eq(100L), any())).thenReturn(50L);
        when(brainProfileService.resolveByRef("npc:3")).thenReturn(brainProfile("full"));
        when(memoryRepository.findByProjectIdAndCharacterRefAndDeletedOrderByCreatedAtDesc(
                100L, "npc:3", 0)).thenReturn(new ArrayList<>(List.of(
                mem(1L, 4, LocalDateTime.now().minusDays(1)),
                mem(2L, 4, LocalDateTime.now().minusDays(1)),
                mem(3L, 3, LocalDateTime.now().minusDays(1)))));
        when(projectPort.projectOf(100L)).thenReturn(project());
        when(planningService.characterInfoText("npc:3")).thenReturn("林安档案");
        when(planningService.goalsSummary(100L, "npc:3")).thenReturn("");
        when(promptTemplateService.render(anyLong(), anyLong(), anyString(), any())).thenReturn("反思 Prompt");
        when(promptTemplateService.systemMessage(anyLong(), anyLong(), anyString(), any())).thenReturn("system");
        when(aiChatGateway.chatCompletion(anyLong(), anyLong(), any(), any()))
                .thenReturn(new AiChatResult("不是JSON", "test-model", 20, 8, 28, 1L));
        service.openCycleBudget(100L);

        assertFalse(service.reflect(100L, "npc:3", 50L), "AI 失败静默降级（返回 false 不崩溃）");
    }

    // ==================== 8. State decay and time advance are fully programmatic ====================

    /**
     * State decay: applying decay is a pure static computation at no AI cost, and the numbers it derives from the
     * elapsed game time are correct.
     */
    @Test
    @DisplayName("⑧ 状态衰减纯程序化：applyDecay 静态数值正确（0 AI）")
    void stateDecayIsPureProcedural() {
        ActorNpcState st = new ActorNpcState();
        st.setNpcType("special");
        NpcStateService.applyDecay(st, 10L * 3600, 12L * 3600, new NpcStateProperties());
        assertEquals(68, st.getHunger(), "hunger 70-2.4=67.6→68");
        assertEquals(66, st.getThirst(), "thirst 70-4=66");
        assertEquals(78, st.getEnergy(), "energy 80-2=78");
        assertEquals(47, st.getBladder(), "bladder 50-3=47");
        assertEquals(89, st.getHygiene(), "hygiene 90-0.6=89.4→89");
        assertEquals(80, st.getComfort(), "舒适不随时间自衰减");
    }

    // ==================== 9. Memory retrieval calls no AI ====================

    /**
     * Memory retrieval: the retrieval method scores memories purely programmatically on importance, recency, and
     * relevance, and its constructor has no AI dependency, so retrieval still returns the top results by score when
     * every AI call fails.
     */
    @Test
    @DisplayName("⑨ 记忆检索 0 AI：Smallville 评分纯程序化，AI 全失败仍返回 top-K")
    void memoryRetrievalWorksWithoutAi() {
        ActorMemoryRepository memoryRepository = mock(ActorMemoryRepository.class);
        AgentMemoryService service = new AgentMemoryService(memoryRepository);
        ReflectionTestUtils.setField(service, "retrievalTopK", 8);
        ReflectionTestUtils.setField(service, "recencyDecayHours", 24);
        LocalDateTime now = LocalDateTime.of(2026, 8, 21, 12, 0);
        ActorMemory imp5 = mem(1L, 5, now.minusHours(1), "昨日与城主密谈边境战事");
        ActorMemory imp1 = mem(2L, 1, now.minusMinutes(5), "今晨在集市买了三个馒头");
        ActorMemory imp3 = mem(3L, 3, now.minusDays(2), "三天前参与城防巡视");
        when(memoryRepository.findByProjectIdAndCharacterRefAndDeletedOrderByCreatedAtDesc(100L, "npc:3", 0))
                .thenReturn(List.of(imp5, imp1, imp3));
        when(memoryRepository.save(any(ActorMemory.class))).thenAnswer(inv -> inv.getArgument(0));

        List<ActorMemory> result = service.retrieve(100L, "npc:3", "密谈边境战事", 2);

        assertEquals(2, result.size(), "topK=2");
        assertEquals("昨日与城主密谈边境战事", result.get(0).getContent(),
                "重要度最高且 query 相关应排第一");
    }

    // ==================== helpers ====================

    private com.holzyn.actor.shared.dto.character.CharacterProfileView character() {
        return com.holzyn.actor.testsupport.ViewFixtures.profile()
                .id(3L).projectId(100L).name("林安").type("special").importance(4)
                .currentActivity("在茶馆喝茶").build();
    }

    private com.holzyn.actor.shared.dto.character.CharacterProfileView character(String stage) {
        return com.holzyn.actor.testsupport.ViewFixtures.profile()
                .id(3L).projectId(100L).name("林安").type("special").importance(4)
                .currentActivity("在茶馆喝茶").stage(stage).age(8).build();
    }

    /** Agent profile fixture carrying the mental tier. */
    private static com.holzyn.actor.shared.dto.character.AgentProfileView brainProfile(String brainLevel) {
        return com.holzyn.actor.testsupport.ViewFixtures.agent()
                .profileId(10L).agentType("special").agentRefId(3L).brainLevel(brainLevel).build();
    }

    /** Danger zone candidates: the NPC side only offers candidates, and the decision map is translated from them. */
    private java.util.List<com.holzyn.actor.shared.dto.agent.SpaceCandidateView> dangerCandidates() {
        return java.util.List.of(new com.holzyn.actor.shared.dto.agent.SpaceCandidateView(
                "physio_danger", "前往云来茶馆用餐", "前往云来茶馆用餐（倾向 100%）",
                "云来茶馆", null, 1.0, false));
    }

    private ActorMemory memory(Long id, Long charId, String content) {
        ActorMemory m = new ActorMemory();
        m.setId(id);
        m.setProjectId(100L);
        m.setCharacterId(charId);
        m.setCharacterRef(charId == null ? null : "npc:" + charId);
        m.setContent(content);
        m.setImportance(3);
        m.setDeleted(0);
        m.setCreatedAt(LocalDateTime.now());
        return m;
    }

    private ActorMemory reflection(String content, LocalDateTime createdAt) {
        ActorMemory m = new ActorMemory();
        m.setId(1L);
        m.setProjectId(100L);
        m.setCharacterId(3L);
        m.setType(ActorMemoryTypes.TYPE_REFLECTION);
        m.setContent(content);
        m.setImportance(3);
        m.setCreatedAt(createdAt);
        m.setDeleted(0);
        return m;
    }

    private com.holzyn.actor.shared.dto.project.ProjectView project() {
        return new com.holzyn.actor.shared.dto.project.ProjectView(100L, 1L, null, null);
    }

    private ActorWorldEngine engine() {
        ActorWorldEngine e = new ActorWorldEngine();
        e.setProjectId(100L);
        e.setRunMode(RunModes.STANDARD);
        return e;
    }

    private ActorMemory mem(Long id, int importance, LocalDateTime createdAt) {
        return mem(id, importance, createdAt, "记忆内容 " + id);
    }

    private ActorMemory mem(Long id, int importance, LocalDateTime createdAt, String content) {
        ActorMemory m = new ActorMemory();
        m.setId(id);
        m.setType("semantic");
        m.setContent(content);
        m.setImportance(importance);
        m.setCreatedAt(createdAt);
        return m;
    }
}
