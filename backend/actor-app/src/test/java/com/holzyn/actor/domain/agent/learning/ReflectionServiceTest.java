package com.holzyn.actor.domain.agent.learning;

import com.holzyn.actor.domain.npc.profile.entity.ActorAgentProfile;
import com.holzyn.actor.domain.npc.profile.entity.ActorCharacter;
import com.holzyn.actor.domain.agent.brain.service.BrainProfileService;
import com.holzyn.actor.domain.memory.service.AgentMemoryService;
import com.holzyn.actor.domain.world.engine.entity.ActorWorldEngine;
import com.holzyn.actor.shared.port.world.WorldEngineConfigPort;
import com.holzyn.actor.domain.agent.runtime.BudgetGuard;
import com.holzyn.actor.shared.util.RunModes;
import com.holzyn.actor.domain.agent.thinking.service.PlanningService;
import com.holzyn.actor.domain.npc.goal.entity.ActorCharacterGoal;
import com.holzyn.actor.domain.npc.goal.repository.ActorCharacterGoalRepository;
import com.holzyn.actor.domain.npc.profile.repository.ActorCharacterRepository;
import com.holzyn.actor.domain.memory.entity.ActorMemory;
import com.holzyn.actor.domain.memory.repository.ActorMemoryRepository;
import com.holzyn.actor.shared.port.project.ProjectPort;
import com.holzyn.actor.shared.port.PromptCatalog;
import com.holzyn.actor.shared.port.UsageMeter;
import com.holzyn.actor.domain.world.service.WorldClockService;
import com.holzyn.actor.shared.dto.ai.AiChatRequest;
import com.holzyn.actor.shared.dto.ai.AiChatResult;
import com.holzyn.actor.ai.spring.AiSpringChatGateway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for the reflection part of the learning component (D2 F7 and), in the same package
 * domain/agent/learning.
 *
 * It covers the static pure logic, where canReflect enforces the rhythm cap and parseReflection extracts the insight
 * and the goal state, plus the mocked flows of reflect: skipping in minimal mode, the profile gate, the rhythm cap,
 * skipping when there are no memories or the importance is too low, the budget gate, the full flow of AI insight with
 * evidence pointers, goal transition, staleness review and rhythm counting, and degradation with retries when the AI
 * fails.
 */
class ReflectionServiceTest {

    private ActorMemoryRepository memoryRepository;
    private ActorCharacterGoalRepository goalRepository;
    private ActorCharacterRepository characterRepository;
    private WorldEngineConfigPort engineConfigPort;
    private com.holzyn.actor.shared.port.project.ProjectPort projectPort;
    private BrainProfileService brainProfileService;
    private WorldClockService worldClockService;
    private PromptCatalog promptTemplateService;
    private AiSpringChatGateway aiChatGateway;
    private UsageMeter usageLogService;
    private AgentMemoryService agentMemoryService;
    private PlanningService planningService;
    private BudgetGuard budgetGuard;
    private com.holzyn.actor.shared.port.character.AgentProfilePort agentProfilePort;
    private ReflectionService service;

    @BeforeEach
    void setUp() {
        memoryRepository = Mockito.mock(ActorMemoryRepository.class);
        goalRepository = Mockito.mock(ActorCharacterGoalRepository.class);
        characterRepository = Mockito.mock(ActorCharacterRepository.class);
        engineConfigPort = Mockito.mock(WorldEngineConfigPort.class);
        projectPort = Mockito.mock(com.holzyn.actor.shared.port.project.ProjectPort.class);
        brainProfileService = Mockito.mock(BrainProfileService.class);
        worldClockService = Mockito.mock(WorldClockService.class);
        promptTemplateService = Mockito.mock(PromptCatalog.class);
        aiChatGateway = Mockito.mock(AiSpringChatGateway.class);
        usageLogService = Mockito.mock(UsageMeter.class);
        agentMemoryService = Mockito.mock(AgentMemoryService.class);
        planningService = Mockito.mock(PlanningService.class);
        budgetGuard = new BudgetGuard();
        service = new ReflectionService(
                com.holzyn.actor.testsupport.ViewFixtures.memoryQueryPort(memoryRepository, agentMemoryService),
                com.holzyn.actor.testsupport.ViewFixtures.goalPort(goalRepository),
                com.holzyn.actor.testsupport.ViewFixtures.queryPort(characterRepository, null),
                engineConfigPort, projectPort, brainProfileService, worldClockService,
                promptTemplateService, aiChatGateway, usageLogService,
                com.holzyn.actor.testsupport.ViewFixtures.memoryPort(agentMemoryService),
                planningService, budgetGuard);
        agentProfilePort = Mockito.mock(com.holzyn.actor.shared.port.character.AgentProfilePort.class);
        ReflectionTestUtils.setField(service, "agentProfilePort", agentProfilePort);
        // @Value fields are not injected in unit tests, so the production defaults are filled in explicitly.
        ReflectionTestUtils.setField(service, "maxPerGameDay", 2);
        ReflectionTestUtils.setField(service, "importanceThreshold", 10);
        ReflectionTestUtils.setField(service, "recentMemories", 10);
        ReflectionTestUtils.setField(service, "budgetPerCycle", 0); // The default 0 means an automatic floating budget.
    }

    // ==================== Static pure logic ====================

    /**
 * canReflect, the rhythm cap: crossing into a new game day resets and returns true, a same-day count below the
     * cap returns true, a count that reached the cap returns false, and an illegal profile or cap returns false.
     */
    @Test
    void canReflectEnforcesPerDayCap() {
        // Crossing a game day resets the counter, so reflection is allowed.
        var crossDay = profile(2L, 2);
        assertTrue(ReflectionService.canReflect(crossDay, 3L, 2), "跨游戏日重置允许");
        // One reflection today is below the cap of 2, so it is allowed.
        var one = profile(2L, 1);
        assertTrue(ReflectionService.canReflect(one, 2L, 2));
        // Two reflections today equal the cap, so it is refused.
        var capped = profile(2L, 2);
        assertFalse(ReflectionService.canReflect(capped, 2L, 2));
        // A cap of 0 or less, or a null profile, is refused.
        assertFalse(ReflectionService.canReflect(capped, 2L, 0));
        assertFalse(ReflectionService.canReflect(null, 2L, 2));
        // Never reflected before, with lastReflectGameDay null, so it is allowed.
        var fresh = profile(null, 0);
        assertTrue(ReflectionService.canReflect(fresh, 2L, 2));
    }

    /**
     * parseReflection parses the insight and the goal state update from legal JSON, and returns an empty result for
     * illegal or empty input.
     */
    @Test
    void parseReflectionReadsInsightsAndGoalUpdates() {
        String ok = "{\"insights\":[{\"content\":\"我更信任合作过的伙伴\",\"importance\":4},"
                + "{\"content\":\"\",\"importance\":5}],"
                + "\"goal_updates\":[{\"goal_id\":1,\"status\":\"done\",\"reason\":\"目标达成\"},"
                + "{\"goal_id\":2,\"status\":\"paused\",\"reason\":\"非法状态应被过滤\"},"
                + "{\"goal_id\":0,\"status\":\"done\",\"reason\":\"非法 id 应被过滤\"}]}";
        ReflectionService.ReflectionResult r = ReflectionService.parseReflection(ok);
        assertEquals(1, r.insights().size(), "空 content 洞察被过滤");
        assertEquals(4, r.insights().get(0).importance());
        assertEquals("我更信任合作过的伙伴", r.insights().get(0).content());
        assertEquals(1, r.goalUpdates().size(), "仅合法 id+状态保留");
        assertEquals(1L, r.goalUpdates().get(0).goalId());
        assertEquals("done", r.goalUpdates().get(0).status());

        ReflectionService.ReflectionResult empty = ReflectionService.parseReflection("不是 JSON");
        assertTrue(empty.insights().isEmpty());
        assertTrue(empty.goalUpdates().isEmpty());
        assertTrue(ReflectionService.parseReflection(null).insights().isEmpty());
    }

    // ==================== Mocked flows: skip paths ====================

    /**
     * reflect skips in minimal mode, which is the automatic capability degradation of the system, without reading the
     * configuration or calling the AI.
     */
    @Test
    void reflectSkipsInMinimalMode() {
        when(engineConfigPort.runModeOf(100L)).thenReturn(RunModes.MINIMAL);
        assertFalse(service.reflect(100L, "npc:3", 50L));
        verify(brainProfileService, never()).resolveByRef(anyString());
    }

    /**
     * reflect skips when the profile is missing, when reflection_enabled is 0, or when the tier is programmatic.
     */
    @Test
    void reflectSkipsWhenProfileDisabled() {
        when(engineConfigPort.runModeOf(100L)).thenReturn(RunModes.STANDARD);
        when(worldClockService.currentGameHour(100L)).thenReturn(50L);
        when(brainProfileService.resolveByRef("npc:3")).thenReturn(null);
        assertFalse(service.reflect(100L, "npc:3", 50L));

        var disabled = profile(2L, 0, "full", 0);
        when(brainProfileService.resolveByRef("npc:3")).thenReturn(disabled);
        assertFalse(service.reflect(100L, "npc:3", 50L), "reflection_enabled=0 跳过");

        var programmatic = profile(2L, 1, "programmatic");
        when(brainProfileService.resolveByRef("npc:3")).thenReturn(programmatic);
        assertFalse(service.reflect(100L, "npc:3", 50L), "programmatic 档跳过");
        verify(aiChatGateway, never()).chatCompletion(anyLong(), anyLong(), any(), any());
    }

    /**
     * reflect skips when the rhythm cap has already been reached in this game day.
     */
    @Test
    void reflectSkipsWhenRhythmCapped() {
        when(engineConfigPort.runModeOf(100L)).thenReturn(RunModes.STANDARD);
        when(worldClockService.currentGameHour(100L)).thenReturn(50L); // Game day 2.
        var capped = profile(2L, 2, "full"); // Two reflections already happened, which equals the cap.
        when(brainProfileService.resolveByRef("npc:3")).thenReturn(capped);
        assertFalse(service.reflect(100L, "npc:3", 50L));
        verify(aiChatGateway, never()).chatCompletion(anyLong(), anyLong(), any(), any());
    }

    /**
     * reflect skips when there are no recent memories or the importance is too low.
     */
    @Test
    void reflectSkipsWhenNoEvidenceOrLowImportance() {
        when(engineConfigPort.runModeOf(100L)).thenReturn(RunModes.STANDARD);
        when(worldClockService.currentGameHour(100L)).thenReturn(50L);
        var ok = profile(null, 0, "full");
        when(brainProfileService.resolveByRef("npc:3")).thenReturn(ok);

        // No memories.
        when(memoryRepository.findByProjectIdAndCharacterRefAndDeletedOrderByCreatedAtDesc(
                100L, "npc:3", 0)).thenReturn(List.of());
        assertFalse(service.reflect(100L, "npc:3", 50L), "无记忆跳过");

        // Memories exist but the importance is too low: 4 plus 3 is 7, below 10.
        when(memoryRepository.findByProjectIdAndCharacterRefAndDeletedOrderByCreatedAtDesc(
                100L, "npc:3", 0)).thenReturn(new java.util.ArrayList<>(List.of(
                mem(1L, 4, LocalDateTime.now().minusDays(1)), mem(2L, 3, LocalDateTime.now().minusDays(1)))));
        assertFalse(service.reflect(100L, "npc:3", 50L), "重要度不足跳过");
        verify(aiChatGateway, never()).chatCompletion(anyLong(), anyLong(), any(), any());
    }

    // ==================== Mocked flows: full path ====================

    /**
     * The full reflect flow: the budget is available and the AI returns an insight and a goal state, so a
     * kind=reflection insight is written with evidence pointers, the goal transitions, the staleness review is
     * refreshed and the rhythm counter is stored on the profile.
     */
    @Test
    void reflectFullFlowWritesInsightAndUpdatesGoalAndCounts() {
        when(engineConfigPort.runModeOf(100L)).thenReturn(RunModes.STANDARD);
        when(worldClockService.currentGameHour(100L)).thenReturn(50L); // Game day 2.
        when(worldClockService.gameHourAt(eq(100L), any())).thenReturn(50L);
        var prof = profile(null, 0, "full");
        when(brainProfileService.resolveByRef("npc:3")).thenReturn(prof);
        List<ActorMemory> memories = new java.util.ArrayList<>(List.of(
                mem(1L, 4, LocalDateTime.now().minusDays(1)),
                mem(2L, 4, LocalDateTime.now().minusDays(1)),
                mem(3L, 3, LocalDateTime.now().minusDays(1))));
        when(memoryRepository.findByProjectIdAndCharacterRefAndDeletedOrderByCreatedAtDesc(
                100L, "npc:3", 0)).thenReturn(memories);
        when(projectPort.projectOf(100L)).thenReturn(project());
        when(planningService.characterInfoText("npc:3")).thenReturn("林安档案");
        when(planningService.goalsSummary(100L, "npc:3")).thenReturn("【当前目标】- 修复与旧友的关系");
        when(promptTemplateService.render(anyLong(), anyLong(), anyString(), any())).thenReturn("反思 Prompt");
        when(promptTemplateService.systemMessage(anyLong(), anyLong(), anyString(), any())).thenReturn("system");
        String ai = "{\"insights\":[{\"content\":\"我更信任合作过的伙伴\",\"importance\":4}],"
                + "\"goal_updates\":[{\"goal_id\":1,\"status\":\"done\",\"reason\":\"目标达成\"}]}";
        when(aiChatGateway.chatCompletion(anyLong(), anyLong(), any(), any()))
                .thenReturn(new AiChatResult(ai, "test-model", 20, 8, 28, 1L));
        // Goal transition: goal 1 exists, belongs to this project and character, and is active.
        ActorCharacterGoal g = new ActorCharacterGoal();
        g.setId(1L);
        g.setProjectId(100L);
        g.setAgentRef("npc:3");
        g.setStatus("active");
        g.setTitle("修复与旧友的关系");
        when(goalRepository.findById(1L)).thenReturn(Optional.of(g));
        // No beginTick call, so there is no outer budget window on the manual or event path, and the code relies on
        // opening its own window in ownsTick mode.

        boolean ok = service.reflect(100L, "npc:3", 50L);
        assertTrue(ok, "全流程反思成功");

        // The insight write uses evidence_ids, whose pointers are the memory IDs that fed this reflection.
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Long>> evCaptor = ArgumentCaptor.forClass(List.class);
        verify(agentMemoryService).recordReflection(eq(100L), eq("npc:3"), eq("我更信任合作过的伙伴"),
                eq(4), evCaptor.capture());
        assertEquals(3, evCaptor.getValue().size(), "证据指针含全部输入记忆 id");
        assertTrue(evCaptor.getValue().contains(1L) && evCaptor.getValue().contains(3L));

        // The goal state transitions from active to done.
        assertEquals("done", g.getStatus());
        verify(goalRepository, Mockito.atLeastOnce()).save(g);

        // The staleness review is refreshed with the list of evidence memory IDs.
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Long>> reCaptor = ArgumentCaptor.forClass(List.class);
        verify(agentMemoryService).recheckMemories(eq(100L), reCaptor.capture());
        assertEquals(3, reCaptor.getValue().size(), "复核对象=证据记忆");

        // Rhythm counting: lastReflectGameDay=2 and reflectCountToday=1, written through AgentProfilePort, since the
        // view itself is no longer mutated in place.
        verify(agentProfilePort).applyReflectCounter(10L, 2L, 1);

        // The usage scene is reflection; since usage is recorded through the P16 UsageMeter with an
        // AiUsageRecord argument.
        verify(usageLogService).record(Mockito.argThat((com.holzyn.actor.shared.dto.ai.AiUsageRecord r) ->
                r != null && "reflection".equals(r.scene())));
    }

    /**
     * reflect returns false when AI generation keeps returning non-JSON output after the retries, writing no insight
     * and counting no rhythm.
     *
 * The budget semantics after P0-2 leftover fix 2 of are that reflection uses its own namespace; this
     * case uses the periodic window instead of the shared engine tick window, which was the old root cause of
     * reflection being starved.
     */
    @Test
    void reflectFallsBackSilentlyOnAiFailure() {
        when(engineConfigPort.runModeOf(100L)).thenReturn(RunModes.STANDARD);
        when(worldClockService.currentGameHour(100L)).thenReturn(50L);
        when(worldClockService.gameHourAt(eq(100L), any())).thenReturn(50L);
        var prof = profile(null, 0, "full");
        when(brainProfileService.resolveByRef("npc:3")).thenReturn(prof);
        when(memoryRepository.findByProjectIdAndCharacterRefAndDeletedOrderByCreatedAtDesc(
                100L, "npc:3", 0)).thenReturn(new java.util.ArrayList<>(List.of(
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

        assertFalse(service.reflect(100L, "npc:3", 50L), "AI 失败静默降级");
        verify(agentMemoryService, never()).recordReflection(anyLong(), anyString(), anyString(), anyInt(), any());
        verify(agentProfilePort, never()).applyReflectCounter(anyLong(), anyLong(), anyInt());
        verify(aiChatGateway, times(2)).chatCompletion(anyLong(), anyLong(), any(), any());
    }

    // ==================== P0-2 leftover fix 2: a separate namespace for the reflection budget ====================

    /**
     * Reflection still runs when the engine tick budget is exhausted: the tick window, whose budget of 1 was already
     * consumed by the decision chain, is fully isolated from the reflection window. Reflection opens its own window with
     * an automatic budget and consumes from it, while the remaining and used amounts of the tick window stay untouched.
     * This guards directly against reflection being starved by the tick.
     */
    @Test
    void reflectRunsWhenTickBudgetExhaustedViaIndependentNamespace() {
        stubFullFlow("{\"insights\":[{\"content\":\"我更信任合作过的伙伴\",\"importance\":4}]}");
        // The engine tick window has a budget of 1 and was already exhausted by the decision chain, which is the
        // starvation scenario seen in the P0-2 smoke run.
        budgetGuard.beginTick(100L, 1);
        assertTrue(budgetGuard.tryConsume(100L), "决策链耗尽 tick 预算");

        boolean ok = service.reflect(100L, "npc:3", 50L);
        assertTrue(ok, "tick 预算耗尽时反思仍执行（独立命名空间，不再被饿死）");
        assertEquals(0, budgetGuard.remaining(100L), "tick 窗口剩余仍 0（反思不消费 tick 预算）");
        assertEquals(1, budgetGuard.used(100L), "tick 窗口已用仍 1（反思不计入 tick 计数）");
        verify(aiChatGateway).chatCompletion(anyLong(), anyLong(), any(), any());
    }

    /**
     * When the periodic window is already open, from openCycleBudget during the WorldEngine daily consolidation,
     * reflection consumes the budget inside that window and the tick window that coexists with it is consumed not at
     * all, so the two namespaces never compete.
     */
    @Test
    void reflectConsumesOpenCycleWindowNotTickWindow() {
        stubFullFlow("{\"insights\":[{\"content\":\"洞察内容\",\"importance\":4}]}");
        service.openCycleBudget(100L); // Automatic budget is the number of special NPCs times 2; the list is empty, so the floor of 1 applies.
        budgetGuard.beginTick(100L, 5); // The parallel decision-chain window.

        boolean ok = service.reflect(100L, "npc:3", 50L);
        assertTrue(ok);
        assertEquals(0, budgetGuard.remainingReflection(100L), "周期窗口预算 1 已消耗（自动预算下限 1）");
        assertEquals(1, budgetGuard.reflectionUsed(100L), "反思计数走独立命名空间");
        assertEquals(5, budgetGuard.remaining(100L), "tick 预算原封未动");
        assertEquals(0, budgetGuard.used(100L), "tick 零消耗");
        service.closeCycleBudget(100L);
        assertFalse(budgetGuard.hasReflectionWindow(100L), "周期结束窗口关闭");
    }

    /**
     * The floating budget is computed automatically: the budget of openCycleBudget is the number of special NPCs
     * multiplied by max-per-game-day, where ordinary NPCs do not count, so 5 special plus 2 ordinary gives a budget of
     * 10. A larger world scales it up without any configuration change.
     */
    @Test
    void openCycleBudgetAutoComputesFromSpecialNpcCount() {
        List<ActorCharacter> chars = new java.util.ArrayList<>();
        for (int i = 1; i <= 5; i++) {
            chars.add(character((long) i, "special"));
        }
        chars.add(character(6L, "common"));
        chars.add(character(7L, "crowd")); // The legacy ordinary-type form does not count either.
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(100L, 0)).thenReturn(chars);

        service.openCycleBudget(100L);
        assertTrue(budgetGuard.hasReflectionWindow(100L));
        assertEquals(10, budgetGuard.remainingReflection(100L), "自动预算=5 特殊 × 2 上限=10");
        service.closeCycleBudget(100L);
        assertFalse(budgetGuard.hasReflectionWindow(100L), "周期结束窗口关闭");
    }

    /**
     * The fixed override: when budget-per-cycle is greater than 0, openCycleBudget uses that fixed value and does not
     * count characters, which is the operational escape hatch.
     */
    @Test
    void openCycleBudgetFixedOverrideWins() {
        ReflectionTestUtils.setField(service, "budgetPerCycle", 3);
        service.openCycleBudget(100L);
        assertEquals(3, budgetGuard.remainingReflection(100L), "固定覆盖 3（不查角色数）");
        service.closeCycleBudget(100L);
    }

    /**
     * When the reflection budget is exhausted, because other reflections consumed the periodic window, this round of
     * reflection is skipped and no AI is called. The separate namespace still has a cost guardrail; it just does not
     * compete with the tick.
     */
    @Test
    void reflectSkipsWhenReflectionBudgetExhausted() {
        stubFullFlow("{\"insights\":[{\"content\":\"洞察\",\"importance\":4}]}");
        ReflectionTestUtils.setField(service, "budgetPerCycle", 1);
        service.openCycleBudget(100L);
        assertTrue(budgetGuard.tryConsumeReflection(100L), "周期内先消耗掉唯一预算");

        assertFalse(service.reflect(100L, "npc:3", 50L), "反思预算用尽跳过");
        verify(aiChatGateway, never()).chatCompletion(anyLong(), anyLong(), any(), any());
    }

    // ==================== Introspection drift closed-loop feedback (candidate A) ====================

    /**
     * Introspection drift closed loop: the reflection input injects a summary of the latest introspection drift traces
     * of this character, so the full reflect flow renders its template with a self_drift_summary placeholder whose
     * content is the drift line content with the ref prefix removed.
     */
    @Test
    void reflectInjectsSelfDriftSummaryIntoPlaceholders() throws Exception {
        com.holzyn.actor.shared.port.ai.AiCallObservationPort aiCallObservationPort =
                Mockito.mock(com.holzyn.actor.shared.port.ai.AiCallObservationPort.class);
        ReflectionTestUtils.setField(service, "aiCallObservationPort", aiCallObservationPort);
        com.holzyn.actor.shared.dto.ai.AiCallStepView driftLog = new com.holzyn.actor.shared.dto.ai.AiCallStepView(
                "self_check", "ref=npc:3 自省漂移：反思=「不能再冲动」决策=「与人争吵」（矛盾）", null);
        com.holzyn.actor.shared.dto.ai.AiCallStepView okLog = new com.holzyn.actor.shared.dto.ai.AiCallStepView(
                "self_check", "ref=npc:3 自省校验：与最近反思一致（反思=「要冷静」决策=「先退一步」）", null);
        com.holzyn.actor.shared.dto.ai.AiCallStepView otherRefLog = new com.holzyn.actor.shared.dto.ai.AiCallStepView(
                "self_check", "ref=npc:4 自省漂移：反思=「…」决策=「…」（别的角色）", null);
        when(aiCallObservationPort.recentSteps(100L, "self_check", 10))
                .thenReturn(List.of(driftLog, okLog, otherRefLog));
        budgetGuard.beginReflection(100L, 10);
        stubFullFlow("{\"insights\":[{\"content\":\"我发现自己容易冲动\",\"importance\":4}],\"goal_updates\":[]}");

        boolean ok = service.reflect(100L, "npc:3", 50L);

        assertTrue(ok, "闭环反馈不影响反思主流程");
        @SuppressWarnings("unchecked")
        ArgumentCaptor<com.holzyn.actor.shared.dto.platform.PromptVars> phCaptor =
                ArgumentCaptor.forClass(com.holzyn.actor.shared.dto.platform.PromptVars.class);
        verify(promptTemplateService).render(eq(1L), eq(100L), eq("reflection"), phCaptor.capture());
        java.util.Map<String, Object> ph = varsToMap(phCaptor.getValue());
        String summary = String.valueOf(ph.get("self_drift_summary"));
        assertTrue(summary.contains("自省漂移：反思=「不能再冲动」决策=「与人争吵」（矛盾）"),
                "漂移摘要含本角色漂移行（去 ref 前缀）: " + summary);
        assertFalse(summary.contains("ref=npc:3"), "摘要去 ref 前缀");
        assertFalse(summary.contains("ref=npc:4"), "不含其他角色漂移行");
        assertFalse(summary.contains("与最近反思一致"), "一致行不注入（只注入漂移）");
    }

    /** Introspection drift closed loop: without drift records or without the repository wired up, the summary is an empty placeholder, so the template stays noise-free. */
    @Test
    void reflectSelfDriftSummaryEmptyWhenNoLogs() throws Exception {
        com.holzyn.actor.shared.port.ai.AiCallObservationPort aiCallObservationPort =
                Mockito.mock(com.holzyn.actor.shared.port.ai.AiCallObservationPort.class);
        ReflectionTestUtils.setField(service, "aiCallObservationPort", aiCallObservationPort);
        when(aiCallObservationPort.recentSteps(100L, "self_check", 10))
                .thenReturn(List.of());
        budgetGuard.beginReflection(100L, 10);
        stubFullFlow("{\"insights\":[{\"content\":\"我发现自己容易冲动\",\"importance\":4}],\"goal_updates\":[]}");

        boolean ok = service.reflect(100L, "npc:3", 50L);

        assertTrue(ok);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<com.holzyn.actor.shared.dto.platform.PromptVars> phCaptor =
                ArgumentCaptor.forClass(com.holzyn.actor.shared.dto.platform.PromptVars.class);
        verify(promptTemplateService).render(eq(1L), eq(100L), eq("reflection"), phCaptor.capture());
        assertEquals("", String.valueOf(varsToMap(phCaptor.getValue()).get("self_drift_summary")), "无漂移 → 空段");
    }

    // ==================== Proactive memory retrieval (P1 item 2-1) ====================

    /**
     * Proactive memory retrieval: when the self-query at the reflection entry hits, the reflection input injects the
     * proactively recalled section through the proactive_memory placeholder.
     */
    @Test
    void reflectInjectsProactiveMemoryIntoPlaceholders() throws Exception {
        com.holzyn.actor.domain.agent.memory.ProactiveRetrievalService pro =
                Mockito.mock(com.holzyn.actor.domain.agent.memory.ProactiveRetrievalService.class);
        when(pro.maybeRetrieve(eq(100L), eq("npc:3"), eq(1L), anyString()))
                .thenReturn(new com.holzyn.actor.domain.agent.memory.ProactiveRetrievalService.ProactiveResult(
                        "【主动想起】此刻你主动想起与当前情况相关的往事与见闻：\n- [经历] 上次与旧友争吵后他再没来过茶馆",
                        java.util.List.of(new com.holzyn.actor.domain.agent.memory.ProactiveRetrievalService.Hit(
                                "mem", 11L, "上次与旧友争吵后他再没来过茶馆"))));
        ReflectionTestUtils.setField(service, "proactiveRetrievalService", pro);
        budgetGuard.beginReflection(100L, 10);
        stubFullFlow("{\"insights\":[{\"content\":\"我发现自己容易冲动\",\"importance\":4}],\"goal_updates\":[]}");

        boolean ok = service.reflect(100L, "npc:3", 50L);

        assertTrue(ok, "主动检索不影响反思主流程");
        @SuppressWarnings("unchecked")
        ArgumentCaptor<com.holzyn.actor.shared.dto.platform.PromptVars> phCaptor =
                ArgumentCaptor.forClass(com.holzyn.actor.shared.dto.platform.PromptVars.class);
        verify(promptTemplateService).render(eq(1L), eq(100L), eq("reflection"), phCaptor.capture());
        java.util.Map<String, Object> ph = varsToMap(phCaptor.getValue());
        String proactive = String.valueOf(ph.get("proactive_memory"));
        assertTrue(proactive.startsWith("【主动想起】"), "反思输入含主动想起段: " + proactive);
        assertTrue(proactive.contains("上次与旧友争吵"), "段内容为主动检索命中记忆");
    }

    /** Proactive memory retrieval: an unwired or degraded service yields an empty placeholder, so the template stays noise-free. */
    @Test
    void reflectProactiveMemoryEmptyWhenUnwired() throws Exception {
        // proactiveRetrievalService defaults to null because it is not wired, so the placeholder stays empty.
        budgetGuard.beginReflection(100L, 10);
        stubFullFlow("{\"insights\":[{\"content\":\"我发现自己容易冲动\",\"importance\":4}],\"goal_updates\":[]}");

        boolean ok = service.reflect(100L, "npc:3", 50L);

        assertTrue(ok);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<com.holzyn.actor.shared.dto.platform.PromptVars> phCaptor =
                ArgumentCaptor.forClass(com.holzyn.actor.shared.dto.platform.PromptVars.class);
        verify(promptTemplateService).render(eq(1L), eq(100L), eq("reflection"), phCaptor.capture());
        assertEquals("", String.valueOf(varsToMap(phCaptor.getValue()).get("proactive_memory")), "未装配 → 空段");
    }

    // ==================== P1 item 2-3, memory to knowledge bridge hook ====================

    /**
     * After a successful reflection the knowledge bridge is called through AfterCommit, which turns insights into
     * reusable factual knowledge candidates through an AI judgement. Without an outer transaction AfterCommit runs
     * immediately, so the bridge call can be asserted synchronously, and an unwired bridge, meaning null, is skipped.
     */
    @Test
    void reflectCallsKnowledgeBridgeAfterCommit() {
        com.holzyn.actor.domain.knowledge.service.KnowledgeBridgeService bridge =
                Mockito.mock(com.holzyn.actor.domain.knowledge.service.KnowledgeBridgeService.class);
        ReflectionTestUtils.setField(service, "knowledgeBridgeService", bridge);
        when(bridge.runForReflection(anyLong(), anyString(), any(), anyString(), any())).thenReturn(
                new com.holzyn.actor.domain.knowledge.service.KnowledgeBridgeService.BridgeResult(1, 0, 0));
        stubFullFlow("{\"insights\":[{\"content\":\"我更信任合作过的伙伴\",\"importance\":4}],\"goal_updates\":[]}");
        budgetGuard.beginReflection(100L, 10);

        boolean ok = service.reflect(100L, "npc:3", 50L);

        assertTrue(ok, "反思成功");
        // The bridge call receives the project, character, user and persona plus the insights list that feeds the AI
        // judgement.
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<String>> insCaptor = ArgumentCaptor.forClass(List.class);
        verify(bridge).runForReflection(eq(100L), eq("npc:3"), eq(1L), eq("林安档案"), insCaptor.capture());
        assertEquals(1, insCaptor.getValue().size(), "洞察列表传入桥接");
        assertEquals("我更信任合作过的伙伴", insCaptor.getValue().get(0), "洞察原文传入");
    }

    /**
     * A bridge failure, meaning an exception, is skipped silently and the reflection result is unaffected, which is the
     * fail-open path that blocks nothing.
     */
    @Test
    void reflectBridgeFailureIsFailOpen() {
        com.holzyn.actor.domain.knowledge.service.KnowledgeBridgeService bridge =
                Mockito.mock(com.holzyn.actor.domain.knowledge.service.KnowledgeBridgeService.class);
        ReflectionTestUtils.setField(service, "knowledgeBridgeService", bridge);
        when(bridge.runForReflection(anyLong(), anyString(), any(), anyString(), any()))
                .thenThrow(new RuntimeException("桥接网关故障"));
        stubFullFlow("{\"insights\":[{\"content\":\"我更信任合作过的伙伴\",\"importance\":4}],\"goal_updates\":[]}");
        budgetGuard.beginReflection(100L, 10);

        boolean ok = service.reflect(100L, "npc:3", 50L);

        assertTrue(ok, "桥接失败不阻断反思");
        verify(agentMemoryService).recordReflection(eq(100L), eq("npc:3"), eq("我更信任合作过的伙伴"),
                eq(4), any());
    }

    /**
     * Batch 4 alignment of the memory and reflection chain with segment 2F: the reflection input prefixes
     * memoryChainContext, made of segments 1A, 1C, 2D and 2E, so the AI also knows what the world is, who it is, what
     * season and weather it is and what its own state is when distilling an insight from recent memories.
     */
    @Test
    void reflectPrependsMemoryChainContextToPrompt() {
        com.holzyn.actor.domain.agent.context.AiContextInjector injector =
                Mockito.mock(com.holzyn.actor.domain.agent.context.AiContextInjector.class);
        when(injector.memoryChainContext(eq(100L), eq("npc:3"), eq(50L * 3600L)))
                .thenReturn("【World setting】\n青禾村四面环山。\n\n【Who you are】\n姓名：林安\n\n"
                        + "【World now】\n世界历 0420-05-15 06时00分 · 夏季\n\n【Current state】\n- 需求：饥饿 68/100（略饿）");
        ReflectionTestUtils.setField(service, "aiContextInjector", injector);
        stubFullFlow("{\"insights\":[{\"content\":\"我更信任合作过的伙伴\",\"importance\":4}],\"goal_updates\":[]}");
        budgetGuard.beginReflection(100L, 10);

        boolean ok = service.reflect(100L, "npc:3", 50L);

        assertTrue(ok, "反思成功");
        // Capture the real request: the user message must be prefixed with the memory chain segments, that is segment
        // 1A worldview, segment 1C character card, segment 2D world dynamics and segment 2E state.
        ArgumentCaptor<AiChatRequest> reqCaptor = ArgumentCaptor.forClass(AiChatRequest.class);
        verify(aiChatGateway).chatCompletion(anyLong(), eq(100L), any(), reqCaptor.capture());
        String user = reqCaptor.getValue().messages().get(1).content();
        assertTrue(user.contains("【World setting】"), "应含段1A世界观: " + user);
        assertTrue(user.contains("【Who you are】"), "应含段1C角色卡: " + user);
        assertTrue(user.contains("【World now】"), "应含段2D世界动态: " + user);
        assertTrue(user.contains("【Current state】"), "应含段2E当前状态: " + user);
        assertTrue(user.contains("反思 Prompt"), "模板仍在注入段之后: " + user);
    }

    /**
     * When the batch 4 injector is not wired, meaning null, the reflection request keeps the original template, which
     * blocks nothing and leaves the existing behaviour unchanged.
     */
    @Test
    void reflectWithoutInjectorKeepsPromptUntouched() {
        ReflectionTestUtils.setField(service, "aiContextInjector", com.holzyn.actor.testsupport.PortStubs.stub(com.holzyn.actor.domain.agent.context.AiContextInjector.class));
        stubFullFlow("{\"insights\":[{\"content\":\"我更信任合作过的伙伴\",\"importance\":4}],\"goal_updates\":[]}");
        budgetGuard.beginReflection(100L, 10);

        boolean ok = service.reflect(100L, "npc:3", 50L);

        assertTrue(ok, "反思成功");
        ArgumentCaptor<AiChatRequest> reqCaptor = ArgumentCaptor.forClass(AiChatRequest.class);
        verify(aiChatGateway).chatCompletion(anyLong(), eq(100L), any(), reqCaptor.capture());
        assertEquals("反思 Prompt", reqCaptor.getValue().messages().get(1).content(),
                "未装配注入器 → 模板原样透传");
    }

    // ==================== Helpers ====================

    /**
     * Stubs every gate that precedes the budget check in the full flow, namely the minimal mode, the profile gate, the
     * rhythm, the memory importance, the project ownership and the AI template, and makes the AI return the given
     * content. Each case arranges its own budget gate.
     */
    private void stubFullFlow(String aiContent) {
        when(engineConfigPort.runModeOf(100L)).thenReturn(RunModes.STANDARD);
        when(worldClockService.currentGameHour(100L)).thenReturn(50L);
        when(worldClockService.gameHourAt(eq(100L), any())).thenReturn(50L);
        var prof = profile(null, 0, "full");
        when(brainProfileService.resolveByRef("npc:3")).thenReturn(prof);
        when(memoryRepository.findByProjectIdAndCharacterRefAndDeletedOrderByCreatedAtDesc(
                100L, "npc:3", 0)).thenReturn(new java.util.ArrayList<>(List.of(
                mem(1L, 4, LocalDateTime.now().minusDays(1)),
                mem(2L, 4, LocalDateTime.now().minusDays(1)),
                mem(3L, 3, LocalDateTime.now().minusDays(1)))));
        when(projectPort.projectOf(100L)).thenReturn(project());
        when(planningService.characterInfoText("npc:3")).thenReturn("林安档案");
        when(planningService.goalsSummary(100L, "npc:3")).thenReturn("【当前目标】- 修复与旧友的关系");
        when(promptTemplateService.render(anyLong(), anyLong(), anyString(), any())).thenReturn("反思 Prompt");
        when(promptTemplateService.systemMessage(anyLong(), anyLong(), anyString(), any())).thenReturn("system");
        when(aiChatGateway.chatCompletion(anyLong(), anyLong(), any(), any()))
                .thenReturn(new AiChatResult(aiContent, "test-model", 20, 8, 28, 1L));
    }

    private ActorCharacter character(Long id, String type) {
        ActorCharacter ch = new ActorCharacter();
        ch.setId(id);
        ch.setType(type);
        return ch;
    }

    private com.holzyn.actor.shared.dto.project.ProjectView project() {
        return new com.holzyn.actor.shared.dto.project.ProjectView(100L, 1L, null, null);
    }

    private ActorWorldEngine engine(String runMode) {
        ActorWorldEngine e = new ActorWorldEngine();
        e.setProjectId(100L);
        e.setRunMode(runMode);
        return e;
    }

    private com.holzyn.actor.shared.dto.character.AgentProfileView profile(Long lastDay, int countToday) {
        return profile(lastDay, countToday, "full", 1);
    }

    private com.holzyn.actor.shared.dto.character.AgentProfileView profile(Long lastDay, int countToday, String brainLevel) {
        return profile(lastDay, countToday, brainLevel, 1);
    }

    private com.holzyn.actor.shared.dto.character.AgentProfileView profile(Long lastDay, int countToday, String brainLevel,
                                                                 int reflectionEnabled) {
        return com.holzyn.actor.testsupport.ViewFixtures.agent()
                .profileId(10L).agentType("special").agentRefId(3L)
                .brainLevel(brainLevel)
                .lastReflectGameDay(lastDay).reflectCountToday(countToday)
                .reflectionEnabled(reflectionEnabled)
                .build();
    }

    private ActorMemory mem(Long id, int importance, LocalDateTime createdAt) {
        ActorMemory m = new ActorMemory();
        m.setId(id);
        m.setType("semantic");
        m.setContent("记忆内容 " + id);
        m.setImportance(importance);
        m.setCreatedAt(createdAt);
        return m;
    }

    /**
 * Converts contract variables to a map. Since the fourth argument of PromptCatalog.render is PromptVars
     * instead of Map, while assertions are still written as key to value, which avoids iterating over items() in every
     * assertion.
     */
    private static java.util.Map<String, Object> varsToMap(com.holzyn.actor.shared.dto.platform.PromptVars vars) {
        java.util.Map<String, Object> out = new java.util.LinkedHashMap<>();
        if (vars != null) {
            for (com.holzyn.actor.shared.dto.platform.PromptVar v : vars.items()) {
                out.put(v.key(), v.value());
            }
        }
        return out;
    }
}
