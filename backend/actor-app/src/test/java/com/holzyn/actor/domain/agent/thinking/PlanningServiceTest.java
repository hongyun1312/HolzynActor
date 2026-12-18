package com.holzyn.actor.domain.agent.thinking;

import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.domain.growth.persona.service.PersonaService;
import com.holzyn.actor.domain.agent.brain.service.BrainProfileService;
import com.holzyn.actor.domain.memory.service.AgentMemoryService;
import com.holzyn.actor.domain.world.engine.entity.ActorWorldEngine;
import com.holzyn.actor.shared.port.world.WorldEngineConfigPort;
import com.holzyn.actor.domain.agent.runtime.BudgetGuard;
import com.holzyn.actor.shared.util.RunModes;
import com.holzyn.actor.domain.npc.goal.entity.ActorCharacterGoal;
import com.holzyn.actor.domain.npc.goal.repository.ActorCharacterGoalRepository;
import com.holzyn.actor.domain.npc.profile.entity.ActorCharacter;
import com.holzyn.actor.domain.npc.profile.repository.ActorCharacterRepository;
import com.holzyn.actor.domain.npc.profile.service.NpcTypeResolver;
import com.holzyn.actor.domain.memory.entity.ActorMemory;
import com.holzyn.actor.domain.memory.repository.ActorMemoryRepository;
import com.holzyn.actor.domain.project.entity.ActorProject;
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
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import com.holzyn.actor.domain.agent.thinking.service.PlanningService;

/**
 * Unit tests for the planning component of thinking, D2 F7, in the same package domain/agent/thinking.
 *
 * They cover the static pure logic (parseGoals, parsePlan, mechanismPlan and seedOf) together with the mocked flows:
 * manual CRUD through createGoal, lazy generation through ensurePlanDay with the mechanism fallback, AI generation
 * through generateGoal (skipped in minimal mode, skipped while an active goal exists, and gated by the budget), plus
 * goalsSummary and planSummary.
 */
class PlanningServiceTest {

    private ActorCharacterGoalRepository goalRepository;
    private ActorMemoryRepository memoryRepository;
    private ActorCharacterRepository characterRepository;
    private ActorCharacterRepository npcRepository;
    private WorldEngineConfigPort engineConfigPort;
    private com.holzyn.actor.shared.port.project.ProjectPort projectPort;
    private BrainProfileService brainProfileService;
    private WorldClockService worldClockService;
    private PromptCatalog promptTemplateService;
    private AiSpringChatGateway aiChatGateway;
    private UsageMeter usageLogService;
    private AgentMemoryService agentMemoryService;
    private BudgetGuard budgetGuard;
    private NpcTypeResolver npcTypeResolver;
    private com.holzyn.actor.domain.npc.action.repository.ActorActionLogRepository actionLogRepository;
    /** D10: the write entry that projects the daily plan into actor_state.daily_plan_json (constructor injection). */
    private com.holzyn.actor.shared.port.character.NpcActivityPort npcActivityPort;
    private PlanningService service;

    @BeforeEach
    void setUp() {
        goalRepository = Mockito.mock(ActorCharacterGoalRepository.class);
        memoryRepository = Mockito.mock(ActorMemoryRepository.class);
        characterRepository = Mockito.mock(ActorCharacterRepository.class);
        npcRepository = Mockito.mock(ActorCharacterRepository.class);
        engineConfigPort = Mockito.mock(WorldEngineConfigPort.class);
        projectPort = Mockito.mock(com.holzyn.actor.shared.port.project.ProjectPort.class);
        brainProfileService = Mockito.mock(BrainProfileService.class);
        worldClockService = Mockito.mock(WorldClockService.class);
        promptTemplateService = Mockito.mock(PromptCatalog.class);
        aiChatGateway = Mockito.mock(AiSpringChatGateway.class);
        usageLogService = Mockito.mock(UsageMeter.class);
        agentMemoryService = Mockito.mock(AgentMemoryService.class);
        budgetGuard = new BudgetGuard();
        // O6 G1a: npc:{id} no longer encodes the type, so the real NpcTypeResolver is used; it reads
        // actor_profile.type and falls back to special, and the fixture character(3L) defaults to type=special while
        // commonCharacter(...) sets type=common explicitly
        npcTypeResolver = new NpcTypeResolver(characterRepository);
        actionLogRepository = Mockito.mock(com.holzyn.actor.domain.npc.action.repository.ActorActionLogRepository.class);
        npcActivityPort = Mockito.mock(com.holzyn.actor.shared.port.character.NpcActivityPort.class);
        // G1a: the profile reader is the single source of the type, field-injected with @Autowired(required=false) and
        // backfilled with a mock by hand in the tests
        com.holzyn.actor.shared.port.growth.PersonaPort personaService =
                Mockito.mock(com.holzyn.actor.shared.port.growth.PersonaPort.class);
        service = new PlanningService(
                com.holzyn.actor.testsupport.ViewFixtures.goalPort(goalRepository),
                com.holzyn.actor.testsupport.ViewFixtures.memoryQueryPort(memoryRepository, agentMemoryService),
                com.holzyn.actor.testsupport.ViewFixtures.queryPort(characterRepository, null),
                engineConfigPort, projectPort, brainProfileService, worldClockService,
                promptTemplateService, aiChatGateway, usageLogService,
                com.holzyn.actor.testsupport.ViewFixtures.memoryPort(agentMemoryService), budgetGuard,
                new ObjectMapper(), com.holzyn.actor.testsupport.ViewFixtures.fixedRandomSource(),
                npcActivityPort);
        ReflectionTestUtils.setField(service, "personaService", personaService);
        // the action log reading side moved to the ActionLogPort contract (field injection) and still runs
        // through a real adapter wrapping the existing repository stub
        ReflectionTestUtils.setField(service, "actionLogPort",
                com.holzyn.actor.testsupport.ViewFixtures.logPort(actionLogRepository));
    }

    // ==================== Recent-action section (D1 item 3) ====================

    /**
     * With action records the section lists the most recent ones and demands avoiding repetition and empty talk, so the
     * content differs between characters.
     *
     * The section is the only cheap lever against prompt-level homogenization: the resident prefix is 85 percent
     * identical word for word, which is where the cache savings come from, so it cannot be removed; what can be done is
     * to make the small character-specific part more concrete.
     */
    @Test
    void recentActionsSegmentListsRecentActionsWithAntiRepeatHint() {
        com.holzyn.actor.shared.port.character.ActionLogPort logPort =
                Mockito.mock(com.holzyn.actor.shared.port.character.ActionLogPort.class);
        when(logPort.logsOfCharacter(3L)).thenReturn(List.of(
                new com.holzyn.actor.shared.dto.character.ActionLogView(1L, 3L, null,
                        "去米行问今日粮价", null, null, "AI", null),
                new com.holzyn.actor.shared.dto.character.ActionLogView(2L, 3L, null,
                        "在渡口替人搬了两筐鱼", null, null, "AI", null),
                new com.holzyn.actor.shared.dto.character.ActionLogView(3L, 3L, null,
                        "回家补了半截篱笆", null, null, "AI", null)));
        ReflectionTestUtils.setField(service, "actionLogPort", logPort);

        String seg = service.recentActionsSegment(1L, "npc:3", 0);

        assertTrue(seg.contains("【What you just did】"), seg);
        assertTrue(seg.contains("去米行问今日粮价"), "要列出真实做过的具体事：" + seg);
        assertTrue(seg.contains("补了半截篱笆"), seg);
        assertTrue(seg.contains("Do not write filler") && seg.contains("wait a moment"),
                "必须带反空话的负面清单：" + seg);
    }

    /** No records or no port yields an empty string, so nothing blocks and the prompt gains no noise section. */
    @Test
    void recentActionsSegmentEmptyWhenNoLogs() {
        com.holzyn.actor.shared.port.character.ActionLogPort logPort =
                Mockito.mock(com.holzyn.actor.shared.port.character.ActionLogPort.class);
        when(logPort.logsOfCharacter(anyLong())).thenReturn(List.of());
        ReflectionTestUtils.setField(service, "actionLogPort", logPort);

        assertEquals("", service.recentActionsSegment(1L, "npc:3", 0));
        assertEquals("", service.recentActionsSegment(1L, "  ", 0));
        assertEquals("", service.recentActionsSegment(1L, "npc:3", 0));
    }

    // ==================== Static pure logic ====================
    /**
     * parseGoals: arrays, single objects and code-block wrapped payloads all parse, while illegal or empty payloads
     * yield an empty list.
     */
    @Test
    void parseGoalsReadsArrayObjectAndCodeFence() {
        assertEquals(2, PlanningService.parseGoals(
                "[{\"title\":\"修复与旧友的关系\",\"description\":\"多年误会\",\"priority\":5},"
                        + "{\"title\":\"经营好药材铺\"}]").size());
        assertEquals(1, PlanningService.parseGoals("{\"title\":\"成为城主护卫队长\",\"priority\":4}").size());
        assertEquals(1, PlanningService.parseGoals("```json\n[{\"title\":\"完成任务\"}]\n```").size());
        assertTrue(PlanningService.parseGoals(null).isEmpty());
        assertTrue(PlanningService.parseGoals("不是 JSON").isEmpty());
        assertTrue(PlanningService.parseGoals("").isEmpty());
    }

    /**
     * parsePlan: a legal plan carrying date_game_day and items parses, while a missing items array or an illegal
     * payload yields null.
     */
    @Test
    void parsePlanReadsValidAndRejectsInvalid() {
        String ok = "{\"date_game_day\":3,\"fromAi\":true,\"items\":["
                + "{\"hour\":8,\"action\":\"前往城东市场采购药材\",\"target\":\"城东市场\",\"location\":\"城东\",\"state\":\"walk\"},"
                + "{\"hour\":12,\"action\":\"午间小憩\",\"state\":\"rest\"}]}";
        PlanningService.PlanData p = PlanningService.parsePlan(ok);
        assertNotNull(p);
        assertEquals(3, p.gameDay());
        assertTrue(p.fromAi());
        assertEquals(2, p.items().size());
        assertEquals(8, p.items().get(0).hour());
        assertEquals("城东市场", p.items().get(0).target());
        assertNull(PlanningService.parsePlan("{\"date_game_day\":1}"), "缺 items 返回 null");
        assertNull(PlanningService.parsePlan("不是 JSON"));
        assertNull(PlanningService.parsePlan(null));
        assertNull(PlanningService.parsePlan("{\"items\":[]}"), "空 items 返回 null");
    }

    /**
     * mechanismPlan: exactly five to eight entries, ascending by hour and consistent in game day, and the same seed with
     * the same game day produces the same output, with individual variation coming from the seed.
     *
 * moved the random stream to a parameter, derived by the container random source from seed*31+gameDay, so
     * the test builds a stream of the same seed itself and follows the production planStream bit for bit.
     */
    @Test
    void mechanismPlanIsDeterministicAndSorted() {
        PlanningService.PlanData a = PlanningService.mechanismPlan(3, 100, new java.util.Random(100 * 31L + 3));
        PlanningService.PlanData b = PlanningService.mechanismPlan(3, 100, new java.util.Random(100 * 31L + 3));
        PlanningService.PlanData c = PlanningService.mechanismPlan(3, 200, new java.util.Random(200 * 31L + 3));
        assertNotNull(a);
        assertEquals(3, a.gameDay());
        assertFalse(a.fromAi(), "机制计划非 AI 来源");
        assertTrue(a.items().size() >= 5 && a.items().size() <= 8, "条目 5~8 条");
        for (int i = 1; i < a.items().size(); i++) {
            assertTrue(a.items().get(i).hour() > a.items().get(i - 1).hour(), "小时升序");
        }
        assertEquals(a.items().size(), b.items().size(), "同 seed+游戏日稳定");
        assertEquals(a.items().get(0).action(), b.items().get(0).action());
        assertFalse(a.items().get(0).action().equals(c.items().get(0).action()) && a.items().size() == c.items().size(),
                "不同 seed 有差异（个体差异）——防御性断言，同 seed 也合法");
    }

    /**
     * seedOf: the unified reference npc:{id} uses the id directly, while the historic two-prefix forms and anything
     * else go through a hash that stays stable and non-zero.
     */
    @Test
    void seedOfParsesRefs() {
        assertEquals(5, PlanningService.seedOf("npc:5"));
        assertEquals(7, PlanningService.seedOf("npc:7"));
        // G1a: the historic special: and crowd: prefixes are no longer legal identity references, since only one
        // prefix is allowed, so the hash fallback applies and the id is not taken
        assertNotEquals(5, PlanningService.seedOf("special:5"), "历史 special: 前缀不再取 id 作种子");
        assertNotEquals(7, PlanningService.seedOf("crowd:7"), "历史 crowd: 前缀不再取 id 作种子");
        assertTrue(PlanningService.seedOf("unknown-ref") > 0);
        assertEquals(1, PlanningService.seedOf(null));
        assertEquals(1, PlanningService.seedOf(""));
    }

    // ==================== Mocked flows: manual CRUD ====================

    /**
     * createGoal: creates an active goal once the project exists, clamps the priority into 1 to 5 and rejects an empty
     * title.
     */
    @Test
    void createGoalPersistsWithDefaults() {
        when(projectPort.projectOf(100L)).thenReturn(project(100L));
        when(projectPort.exists(100L)).thenReturn(true);
        // persistence goes through the CharacterGoalPort contract, whose adapter saves and then reads the primary
        // key back before fetching the view by id
        java.util.concurrent.atomic.AtomicReference<ActorCharacterGoal> saved =
                new java.util.concurrent.atomic.AtomicReference<>();
        when(goalRepository.save(any())).thenAnswer(inv -> {
            ActorCharacterGoal g = inv.getArgument(0);
            g.setId(51L);
            saved.set(g);
            return g;
        });
        when(goalRepository.findById(51L)).thenAnswer(inv -> Optional.ofNullable(saved.get()));

        com.holzyn.actor.shared.dto.character.CharacterGoalView g = service.createGoal(100L, "npc:3",
                "  修复与旧友的关系  ", "多年误会", 9);
        assertNotNull(g);
        assertEquals(Long.valueOf(100L), g.projectId());
        assertEquals("npc:3", g.agentRef());
        assertEquals("修复与旧友的关系", g.title());
        assertEquals("active", g.status());
        assertEquals(5, g.priority(), "优先级钳制上限 5");
        verify(goalRepository).save(any(ActorCharacterGoal.class));

        assertThrows(BizException.class, () -> service.createGoal(100L, "npc:3", "  ", null, null),
                "空标题拒绝");
    }

    /**
     * updateGoal: updates the status, title and priority, rejects an illegal status and refreshes finishedAt on
     * completion.
     */
    @Test
    void updateGoalAppliesFieldsAndValidatesStatus() {
        when(projectPort.projectOf(100L)).thenReturn(project(100L));
        when(projectPort.exists(100L)).thenReturn(true);
        ActorCharacterGoal g = new ActorCharacterGoal();
        g.setId(1L);
        g.setProjectId(100L);
        g.setStatus("active");
        g.setTitle("旧标题");
        g.setPriority(3);
        when(goalRepository.findById(1L)).thenReturn(Optional.of(g));
        when(goalRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        com.holzyn.actor.shared.dto.character.CharacterGoalView updated = service.updateGoal(1L, "done", "新标题", 4);
        assertEquals("done", updated.status());
        assertEquals("新标题", updated.title());
        assertEquals(4, updated.priority());
        // Note: finished_at is filled by the entity's @PreUpdate lifecycle callback, which the mocked environment never
        // fires, so finishedAt is not asserted here; a real JPA save refreshes it automatically
        verify(goalRepository).save(g);

        assertThrows(BizException.class, () -> service.updateGoal(1L, "paused", null, null), "非法状态拒绝");
        assertThrows(BizException.class, () -> service.updateGoal(999L, "done", null, null), "不存在 404");
    }

    /**
     * deleteGoal: performs a soft delete by setting deleted=1.
     */
    @Test
    void deleteGoalSoftDeletes() {
        when(projectPort.projectOf(100L)).thenReturn(project(100L));
        when(projectPort.exists(100L)).thenReturn(true);
        ActorCharacterGoal g = new ActorCharacterGoal();
        g.setId(2L);
        g.setProjectId(100L);
        g.setStatus("active");
        when(goalRepository.findById(2L)).thenReturn(Optional.of(g));
        service.deleteGoal(2L);
        assertEquals(1, g.getDeleted());
        verify(goalRepository).save(g);
    }

    // ==================== Mocked flows: daily plan ====================

    /**
     * ensurePlanDay: an existing plan for the day yields null and nothing is generated again, while a missing plan is
     * generated mechanically and written to memory with kind=plan.
     */
    @Test
    void ensurePlanDayGeneratesMechanismPlanWhenMissing() {
        when(worldClockService.currentGameHour(100L)).thenReturn(50L); // game day 2
        when(engineConfigPort.runModeOf(100L)).thenReturn(RunModes.STANDARD);
        when(memoryRepository.findByProjectIdAndCharacterRefAndTypeAndDeletedOrderByCreatedAtDesc(
                100L, "npc:3", "plan", 0)).thenReturn(List.of());
        budgetGuard.beginTick(100L, 0); // no budget, so the mechanism plan is used

        String json = service.ensurePlanDay(100L, "npc:3", 50L);
        assertNotNull(json);
        assertTrue(json.contains("\"date_game_day\":2"), "计划归属游戏日 2");
        verify(agentMemoryService).recordPlan(eq(100L), eq("npc:3"), anyString(), anyInt());
    }

    /**
     * D10: once a daily plan is generated it must be projected into actor_state.daily_plan_json in the same step.
     *
     * That column used to have readers only, namely the debug hologram, the personality projection and the ordinary-type
     * state machine, and no writer at all, and two measured worlds left 15 and 25 characters entirely NULL, which made
     * the idea of a character with its own schedule invisible on the page. This case locks down that writing the memory
     * stream and writing the runtime column are two landings of one plan generation, with identical content.
     */
    @Test
    void planDayProjectsDailyPlanToRuntimeState() {
        when(worldClockService.currentGameHour(100L)).thenReturn(50L);
        when(engineConfigPort.runModeOf(100L)).thenReturn(RunModes.STANDARD);
        when(memoryRepository.findByProjectIdAndCharacterRefAndTypeAndDeletedOrderByCreatedAtDesc(
                100L, "npc:3", "plan", 0)).thenReturn(List.of());
        budgetGuard.beginTick(100L, 0); // no budget, so the mechanism plan is used

        String json = service.ensurePlanDay(100L, "npc:3", 50L);

        assertNotNull(json);
        verify(npcActivityPort).setDailyPlan(eq(100L), eq("npc:3"), eq(json));
    }

    /**
     * ensurePlanDay: a plan already existing for the day yields null, a second safeguard against generating it twice.
     */
    @Test
    void ensurePlanDaySkipsWhenExists() {
        when(worldClockService.currentGameHour(100L)).thenReturn(50L); // game day 2
        ActorMemory m = new ActorMemory();
        m.setId(9L);
        m.setContent("{\"date_game_day\":2,\"items\":[{\"hour\":8,\"action\":\"劳作\"}]}");
        when(memoryRepository.findByProjectIdAndCharacterRefAndTypeAndDeletedOrderByCreatedAtDesc(
                100L, "npc:3", "plan", 0)).thenReturn(List.of(m));

        assertNull(service.ensurePlanDay(100L, "npc:3", 50L));
        verify(agentMemoryService, never()).recordPlan(anyLong(), anyString(), anyString(), anyInt());
    }

    // ==================== Mocked flows: AI goal generation ====================

    /**
     * generateGoal: minimal mode is skipped because the system degrades its automatic capability, so the AI is not
     * called.
     */
    @Test
    void generateGoalSkipsInMinimalMode() {
        when(engineConfigPort.runModeOf(100L)).thenReturn(RunModes.MINIMAL);
        assertEquals(0, service.generateGoal(100L, "npc:3", 50L));
        verify(aiChatGateway, never()).chatCompletion(anyLong(), anyLong(), any(), any());
    }

    /**
     * generateGoal: an active goal already exists, so nothing is generated a second time and the count stays 0.
     */
    @Test
    void generateGoalSkipsWhenActiveExists() {
        when(engineConfigPort.runModeOf(100L)).thenReturn(RunModes.STANDARD);
        when(goalRepository.findByProjectIdAndAgentRefAndStatusAndDeletedOrderByCreatedAtDesc(
                100L, "npc:3", "active", 0)).thenReturn(List.of(goal(1L, "已有目标")));
        assertEquals(0, service.generateGoal(100L, "npc:3", 50L));
        verify(aiChatGateway, never()).chatCompletion(anyLong(), anyLong(), any(), any());
    }

    /**
     * generateGoal: with no active goal and no outer budget window, as on the manual path, the call opens its own budget
     * window in ownsTick mode and generates through the AI.
     */
    @Test
    void generateGoalSelfOpensBudgetWhenNoWindow() {
        when(engineConfigPort.runModeOf(100L)).thenReturn(RunModes.STANDARD);
        when(goalRepository.findByProjectIdAndAgentRefAndStatusAndDeletedOrderByCreatedAtDesc(
                100L, "npc:3", "active", 0)).thenReturn(List.of());
        when(projectPort.projectOf(100L)).thenReturn(project(100L));
        when(projectPort.exists(100L)).thenReturn(true);
        when(characterRepository.findById(3L)).thenReturn(Optional.of(character(3L)));
        when(promptTemplateService.render(anyLong(), anyLong(), anyString(), any())).thenReturn("目标 Prompt");
        when(promptTemplateService.systemMessage(anyLong(), anyLong(), anyString(), any())).thenReturn("system");
        String ai = "[{\"title\":\"修复与旧友的关系\",\"description\":\"多年误会\",\"priority\":5}]";
        when(aiChatGateway.chatCompletion(anyLong(), anyLong(), any(), any()))
                .thenReturn(new AiChatResult(ai, "test-model", 10, 5, 15, 1L));
        // goals are persisted through the contract port, and the repository save must echo the entity back,
        // otherwise reading the primary key through the port throws a NullPointerException
        when(goalRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        // Note: beginTick is not called because there is no outer window, so the call relies on opening its own

        int created = service.generateGoal(100L, "npc:3", 50L);
        assertEquals(1, created, "手动路径自开预算窗口后正常 AI 生成");
        verify(goalRepository, times(1)).save(any(ActorCharacterGoal.class));
        verify(usageLogService).record(Mockito.argThat((com.holzyn.actor.shared.dto.ai.AiUsageRecord r) ->
                r != null && "goal_gen".equals(r.scene())));
        verify(aiChatGateway, times(1)).chatCompletion(anyLong(), anyLong(), any(), any());
    }

    /**
     * generateGoal: the budget is spent, since a window exists with nothing left, so the call is skipped without calling
     * the AI and the count stays 0.
     */
    @Test
    void generateGoalSkipsWhenBudgetExhausted() {
        when(engineConfigPort.runModeOf(100L)).thenReturn(RunModes.STANDARD);
        when(goalRepository.findByProjectIdAndAgentRefAndStatusAndDeletedOrderByCreatedAtDesc(
                100L, "npc:3", "active", 0)).thenReturn(List.of());
        budgetGuard.beginTick(100L, 0); // a window exists but its budget is 0
        assertEquals(0, service.generateGoal(100L, "npc:3", 50L));
        verify(aiChatGateway, never()).chatCompletion(anyLong(), anyLong(), any(), any());
    }

    /**
     * ensurePlanDay: the AI template emits date_game_day=gameDay+1 as a display day number, and it is normalized back to
 * the zero-based query convention before persistence; the smoke fix covers this inconsistency, which kept
     * planToday and planSummary empty.
     */
    @Test
    void planDayNormalizesAiOutputGameDay() {
        when(engineConfigPort.runModeOf(100L)).thenReturn(RunModes.STANDARD);
        when(memoryRepository.findByProjectIdAndCharacterRefAndTypeAndDeletedOrderByCreatedAtDesc(
                100L, "npc:3", "plan", 0)).thenReturn(List.of());
        when(projectPort.projectOf(100L)).thenReturn(project(100L));
        when(projectPort.exists(100L)).thenReturn(true);
        when(characterRepository.findById(3L)).thenReturn(Optional.of(character(3L)));
        when(promptTemplateService.render(anyLong(), anyLong(), anyString(), any())).thenReturn("日计划 Prompt");
        when(promptTemplateService.systemMessage(anyLong(), anyLong(), anyString(), any())).thenReturn("system");
        // The AI emits date_game_day=3, the template placeholder gameDay+1, while the current game day is 2
        String ai = "{\"date_game_day\":3,\"items\":[{\"hour\":8,\"action\":\"上午劳作\",\"state\":\"stop\"},"
                + "{\"hour\":12,\"action\":\"午间小憩\",\"state\":\"rest\"}]}";
        when(aiChatGateway.chatCompletion(anyLong(), anyLong(), any(), any()))
                .thenReturn(new AiChatResult(ai, "test-model", 10, 5, 15, 1L));
        budgetGuard.beginTick(100L, 5);

        String json = service.ensurePlanDay(100L, "npc:3", 50L); // game day 2
        assertNotNull(json);
        assertTrue(json.contains("\"date_game_day\":2"), "AI 输出归一化回 0 基游戏日（2），实际=" + json);
        assertFalse(json.contains("\"date_game_day\":3"), "不应残留 AI 的 +1 日号");
        ArgumentCaptor<String> cap = ArgumentCaptor.forClass(String.class);
        verify(agentMemoryService).recordPlan(eq(100L), eq("npc:3"), cap.capture(), anyInt());
    }

    // ==================== Batch 5 of world and narration: the 1A, 1C, 2D and 2E prefix ====================

    /**
     * Daily plan generation (plan_day) is prefixed with the V2.0 memoryChainContext, covering section 1A the world view,
     * section 1C the character card, section 2D the current world dynamics and section 2E the current state, so that the
     * AI knows the world and its own situation while scheduling the day.
     */
    @Test
    void planDay_prependsMemoryChainContextPrefix() {
        when(engineConfigPort.runModeOf(100L)).thenReturn(RunModes.STANDARD);
        when(memoryRepository.findByProjectIdAndCharacterRefAndTypeAndDeletedOrderByCreatedAtDesc(
                100L, "npc:3", "plan", 0)).thenReturn(List.of());
        when(projectPort.projectOf(100L)).thenReturn(project(100L));
        when(projectPort.exists(100L)).thenReturn(true);
        when(characterRepository.findById(3L)).thenReturn(Optional.of(character(3L)));
        when(promptTemplateService.render(anyLong(), anyLong(), anyString(), any())).thenReturn("日计划 Prompt");
        when(promptTemplateService.systemMessage(anyLong(), anyLong(), anyString(), any())).thenReturn("system");
        com.holzyn.actor.domain.agent.context.AiContextInjector inj =
                Mockito.mock(com.holzyn.actor.domain.agent.context.AiContextInjector.class);
        when(inj.memoryChainContext(eq(100L), eq("npc:3"), eq((2L * 24L + 8) * 3600L)))
                .thenReturn("【World setting】青禾村志\n【Who you are】沈砚秋\n"
                        + "【World now】青禾村历 0420年 秋 · 天气晴\n【Current state】\n- 需求：安闲");
        ReflectionTestUtils.setField(service, "aiContextInjector", inj);
        String ai = "{\"date_game_day\":3,\"items\":[{\"hour\":8,\"action\":\"上午劳作\",\"state\":\"stop\"}]}";
        when(aiChatGateway.chatCompletion(anyLong(), anyLong(), any(), any()))
                .thenReturn(new AiChatResult(ai, "test-model", 10, 5, 15, 1L));
        budgetGuard.beginTick(100L, 5);

        service.ensurePlanDay(100L, "npc:3", 50L);
        ArgumentCaptor<AiChatRequest> reqCaptor = ArgumentCaptor.forClass(AiChatRequest.class);
        verify(aiChatGateway).chatCompletion(anyLong(), anyLong(), Mockito.isNull(), reqCaptor.capture());
        String user = String.valueOf(reqCaptor.getValue().messages().get(1).content());
        assertTrue(user.contains("【World setting】"), "应含段1A 世界观: " + user);
        assertTrue(user.contains("【Who you are】"), "应含段1C 角色卡: " + user);
        assertTrue(user.contains("【World now】"), "应含段2D: " + user);
        assertTrue(user.contains("【Current state】"), "应含段2E: " + user);
        assertTrue(user.contains("日计划 Prompt"), "模板 prompt 保留: " + user);
    }

    /**
     * Plan rescheduling after a disruption (plan_replan) is prefixed with the memoryChainContext, sections 1A, 1C, 2D and
     * 2E.
     */
    @Test
    void replan_prependsMemoryChainContextPrefix() {
        when(engineConfigPort.runModeOf(100L)).thenReturn(RunModes.STANDARD);
        // The day already has a plan, which rescheduling requires
        ActorMemory oldPlan = new ActorMemory();
        oldPlan.setContent("{\"date_game_day\":2,\"items\":[{\"hour\":8,\"action\":\"上午劳作\",\"state\":\"stop\"}]}");
        when(memoryRepository.findByProjectIdAndCharacterRefAndTypeAndDeletedOrderByCreatedAtDesc(
                100L, "npc:3", "plan", 0)).thenReturn(List.of(oldPlan));
        when(projectPort.projectOf(100L)).thenReturn(project(100L));
        when(projectPort.exists(100L)).thenReturn(true);
        when(characterRepository.findById(3L)).thenReturn(Optional.of(character(3L)));
        when(promptTemplateService.render(anyLong(), anyLong(), anyString(), any())).thenReturn("重排 Prompt");
        when(promptTemplateService.systemMessage(anyLong(), anyLong(), anyString(), any())).thenReturn("system");
        com.holzyn.actor.domain.agent.context.AiContextInjector inj =
                Mockito.mock(com.holzyn.actor.domain.agent.context.AiContextInjector.class);
        when(inj.memoryChainContext(eq(100L), eq("npc:3"), eq((2L * 24L + 10) * 3600L)))
                .thenReturn("【World setting】青禾村志\n【Who you are】沈砚秋\n"
                        + "【World now】青禾村历 0420年 秋 · 天气晴\n【Current state】\n- 需求：安闲");
        ReflectionTestUtils.setField(service, "aiContextInjector", inj);
        String ai = "{\"date_game_day\":3,\"items\":[{\"hour\":10,\"action\":\"应对事件\",\"state\":\"stop\"}]}";
        when(aiChatGateway.chatCompletion(anyLong(), anyLong(), any(), any()))
                .thenReturn(new AiChatResult(ai, "test-model", 10, 5, 15, 1L));
        budgetGuard.beginTick(100L, 5);

        service.replanOnDisruption(100L, "npc:3", 58L, "突降暴雨冲垮村口石桥"); // game day 2, hour 10 of that day
        ArgumentCaptor<AiChatRequest> reqCaptor = ArgumentCaptor.forClass(AiChatRequest.class);
        verify(aiChatGateway).chatCompletion(anyLong(), anyLong(), Mockito.isNull(), reqCaptor.capture());
        String user = String.valueOf(reqCaptor.getValue().messages().get(1).content());
        assertTrue(user.contains("【World setting】"), "应含段1A 世界观: " + user);
        assertTrue(user.contains("【World now】"), "应含段2D: " + user);
        assertTrue(user.contains("【Current state】"), "应含段2E: " + user);
        assertTrue(user.contains("重排 Prompt"), "模板 prompt 保留: " + user);
    }

    /**
     * Goal generation (goal_gen) is prefixed with the memoryChainContext, sections 1A, 1C, 2D and 2E.
     */
    @Test
    void generateGoal_prependsMemoryChainContextPrefix() {
        when(engineConfigPort.runModeOf(100L)).thenReturn(RunModes.STANDARD);
        when(goalRepository.findByProjectIdAndAgentRefAndStatusAndDeletedOrderByCreatedAtDesc(
                100L, "npc:3", "active", 0)).thenReturn(List.of());
        when(projectPort.projectOf(100L)).thenReturn(project(100L));
        when(projectPort.exists(100L)).thenReturn(true);
        when(characterRepository.findById(3L)).thenReturn(Optional.of(character(3L)));
        when(promptTemplateService.render(anyLong(), anyLong(), anyString(), any())).thenReturn("目标 Prompt");
        when(promptTemplateService.systemMessage(anyLong(), anyLong(), anyString(), any())).thenReturn("system");
        com.holzyn.actor.domain.agent.context.AiContextInjector inj =
                Mockito.mock(com.holzyn.actor.domain.agent.context.AiContextInjector.class);
        when(inj.memoryChainContext(eq(100L), eq("npc:3"), eq(50L * 3600L)))
                .thenReturn("【World setting】青禾村志\n【Who you are】沈砚秋\n"
                        + "【World now】青禾村历 0420年 秋 · 天气晴\n【Current state】\n- 需求：安闲");
        ReflectionTestUtils.setField(service, "aiContextInjector", inj);
        String ai = "[{\"title\":\"修复与旧友的关系\",\"description\":\"多年误会\",\"priority\":5}]";
        when(aiChatGateway.chatCompletion(anyLong(), anyLong(), any(), any()))
                .thenReturn(new AiChatResult(ai, "test-model", 10, 5, 15, 1L));

        service.generateGoal(100L, "npc:3", 50L);
        ArgumentCaptor<AiChatRequest> reqCaptor = ArgumentCaptor.forClass(AiChatRequest.class);
        verify(aiChatGateway).chatCompletion(anyLong(), anyLong(), Mockito.isNull(), reqCaptor.capture());
        String user = String.valueOf(reqCaptor.getValue().messages().get(1).content());
        assertTrue(user.contains("【World setting】"), "应含段1A 世界观: " + user);
        assertTrue(user.contains("【Who you are】"), "应含段1C 角色卡: " + user);
        assertTrue(user.contains("【World now】"), "应含段2D: " + user);
        assertTrue(user.contains("【Current state】"), "应含段2E: " + user);
        assertTrue(user.contains("目标 Prompt"), "模板 prompt 保留: " + user);
    }

    // ==================== Mocked flows: perception summary ====================

    /**
     * goalsSummary: the active goals are sorted by priority and the top two are injected, while no goal or an ordinary
     * common-type character yields an empty string.
     */
    @Test
    void goalsSummaryInjectsTopActiveGoals() {
        when(characterRepository.findById(3L)).thenReturn(Optional.of(character(3L)));
        ActorCharacterGoal low = goal(1L, "低优先目标");
        low.setPriority(2);
        ActorCharacterGoal high = goal(2L, "高优先目标");
        high.setPriority(5);
        ActorCharacterGoal mid = goal(3L, "中优先目标");
        mid.setPriority(3);
        when(goalRepository.findByProjectIdAndAgentRefAndStatusAndDeletedOrderByCreatedAtDesc(
                100L, "npc:3", "active", 0)).thenReturn(new java.util.ArrayList<>(List.of(low, high, mid)));
        String s = service.goalsSummary(100L, "npc:3");
        assertTrue(s.startsWith("【Current goal】"));
        assertTrue(s.contains("高优先目标"), "高优先在前");
        assertTrue(s.contains("中优先目标"), "第二高优先入 top2");
        assertFalse(s.contains("低优先目标"), "仅注入 top2（最低优先被截断）");
        // G1a: an ordinary-type character (type=common) takes no part in the goal table and yields an empty string; the
        // type is read from actor_profile.type rather than the reference prefix
        when(characterRepository.findById(9L)).thenReturn(Optional.of(commonCharacter(9L)));
        assertEquals("", service.goalsSummary(100L, "npc:9"), "普通型（common）无目标表返回空串");
    }

    /**
     * planSummary: injects the current time slot together with a preview of what comes later, and yields an empty string
     * when no plan exists.
     */
    @Test
    void planSummaryInjectsCurrentAndUpcoming() {
        when(worldClockService.currentGameHour(100L)).thenReturn(50L); // game day 2, hour 2 of that day
        ActorMemory m = new ActorMemory();
        m.setId(9L);
        m.setContent("{\"date_game_day\":2,\"items\":[{\"hour\":6,\"action\":\"晨起出门\"},"
                + "{\"hour\":8,\"action\":\"上午劳作\"},{\"hour\":12,\"action\":\"午间小憩\"}]}");
        when(memoryRepository.findByProjectIdAndCharacterRefAndTypeAndDeletedOrderByCreatedAtDesc(
                100L, "npc:3", "plan", 0)).thenReturn(List.of(m));

        String s = service.planSummary(100L, "npc:3", 50L);
        assertTrue(s.startsWith("【Today's plan】"));
        assertTrue(s.contains("next (6:00)"), "2 时之前无当前条目，取第一条作「即将」");
        assertTrue(s.contains("later (8:00)"));
        assertFalse(s.contains("later (6:00)"), "「即将」已展示首条，稍后不再重复");
        assertFalse(s.contains("later (12:00)"), "仅预告 2 条后续");

        when(memoryRepository.findByProjectIdAndCharacterRefAndTypeAndDeletedOrderByCreatedAtDesc(
                100L, "npc:3", "plan", 0)).thenReturn(List.of());
        assertEquals("", service.planSummary(100L, "npc:3", 50L), "无计划返回空串");
    }

    // ==================== P0-3 goal state machine (lifecycle sweep + stuck section) ====================

    /** Three consecutive game days without progress mark the goal blocked and record the reason it is stuck. */
    @Test
    void sweepGoalLifecycle_blocksAfterStallDays() {
        ActorCharacterGoal g = goal(9L, "攒钱修屋顶");
        g.setProgressGameDay(10L);
        when(goalRepository.findByProjectIdAndDeletedOrderByIdAsc(100L, 0)).thenReturn(List.of(g));
        when(goalRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        indexGoals(g);

        int changed = service.sweepGoalLifecycle(100L, 13L * 86400L);

        assertEquals(1, changed);
        assertEquals(PlanningService.STATUS_BLOCKED, g.getStatus(), "3 天没动 → 卡住");
        assertNotNull(g.getBlockedReason());
        assertTrue(g.getBlockedReason().contains("3"), "原因应带天数: " + g.getBlockedReason());
    }

    /** Below the threshold nothing moves, while going past the abandonment threshold marks the goal abandoned outright. */
    @Test
    void sweepGoalLifecycle_abandonsAfterAbandonDays() {
        ActorCharacterGoal fresh = goal(9L, "攒钱修屋顶");
        fresh.setProgressGameDay(10L);
        ActorCharacterGoal stale = goal(10L, "把女儿嫁到县城");
        stale.setProgressGameDay(2L);
        when(goalRepository.findByProjectIdAndDeletedOrderByIdAsc(100L, 0))
                .thenReturn(List.of(fresh, stale));
        when(goalRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        indexGoals(fresh, stale);

        service.sweepGoalLifecycle(100L, 11L * 86400L);

        assertEquals(PlanningService.STATUS_ACTIVE, fresh.getStatus(), "1 天无进展仍在正常波动内");
        assertEquals(PlanningService.STATUS_ABANDONED, stale.getStatus(), "9 天卡死 → 认了");
        assertNotNull(stale.getBlockedReason());
    }

    /** A recent action matching the goal title with at least two two-character fragments counts as progress, so a blocked goal returns to active and its reason is cleared. */
    @Test
    void sweepGoalLifecycle_restoresActiveWhenActionMentionsGoal() {
        ActorCharacterGoal g = goal(9L, "修屋顶");
        g.setStatus(PlanningService.STATUS_BLOCKED);
        g.setBlockedReason("连续 4 个游戏日没有进展");
        g.setProgressGameDay(10L);
        when(goalRepository.findByProjectIdAndDeletedOrderByIdAsc(100L, 0)).thenReturn(List.of(g));
        when(goalRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        indexGoals(g);
        com.holzyn.actor.domain.npc.action.entity.ActorActionLog log =
                new com.holzyn.actor.domain.npc.action.entity.ActorActionLog();
        log.setCharacterId(3L);
        log.setSummary("上房修屋顶，换了两片瓦");
        when(actionLogRepository.findByCharacterIdOrderByLogTimeDesc(3L)).thenReturn(List.of(log));

        service.sweepGoalLifecycle(100L, 14L * 86400L);

        assertEquals(PlanningService.STATUS_ACTIVE, g.getStatus(), "有人动了一下就不该继续卡着");
        assertNull(g.getBlockedReason());
        assertEquals(Long.valueOf(14L), g.getProgressGameDay(), "基准日应推到当天");
    }

    /** The first sweep sees an empty baseline date, so it only records the baseline and changes no state. */
    @Test
    void sweepGoalLifecycle_seedsProgressDayOnFirstSight() {
        ActorCharacterGoal g = goal(9L, "攒钱修屋顶");
        g.setProgressGameDay(null);
        when(goalRepository.findByProjectIdAndDeletedOrderByIdAsc(100L, 0)).thenReturn(List.of(g));
        when(goalRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        indexGoals(g);

        assertEquals(0, service.sweepGoalLifecycle(100L, 30L * 86400L));
        assertEquals(Long.valueOf(30L), g.getProgressGameDay());
        assertEquals(PlanningService.STATUS_ACTIVE, g.getStatus());
    }

    /** Keyword matching needs more than one two-character fragment, so a passing mention of the river bank cannot advance a goal of saving up to marry. */
    @Test
    void mentionsAnyRequiresTwoBigrams() {
        assertTrue(PlanningService.mentionsAny("上房修屋顶，换了两片瓦", "修屋顶"));
        assertFalse(PlanningService.mentionsAny("去河边挑水", "攒钱娶媳妇"));
        assertFalse(PlanningService.mentionsAny(null, "修屋顶"));
        assertFalse(PlanningService.mentionsAny("上房修屋顶", null));
    }

    /** The stuck section lists blocked goals only, each with its day count and the either-or choice of trying another way or giving up. */
    @Test
    void stalledGoalsSegmentRendersBlockedGoalsOnly() {
        when(characterRepository.findById(3L)).thenReturn(Optional.of(character(3L)));
        ActorCharacterGoal blocked = goal(9L, "攒钱修屋顶");
        blocked.setStatus(PlanningService.STATUS_BLOCKED);
        blocked.setProgressGameDay(10L);
        when(goalRepository.findByProjectIdAndAgentRefAndStatusAndDeletedOrderByCreatedAtDesc(
                100L, "npc:3", PlanningService.STATUS_BLOCKED, 0)).thenReturn(List.of(blocked));

        String seg = service.stalledGoalsSegment(100L, "npc:3", 13L * 86400L);

        assertTrue(seg.startsWith("【Stalled goals】"), seg);
        assertTrue(seg.contains("攒钱修屋顶"));
        assertTrue(seg.contains("has not moved for 3 days"), "应给出卡了多久: " + seg);
        assertTrue(seg.contains("give it up"), "应给出「换个法子/认了」的选择: " + seg);
    }

    /** With no blocked goal the section is an empty string, so the decision situation is unchanged. */
    @Test
    void stalledGoalsSegmentEmptyWhenNone() {
        when(characterRepository.findById(3L)).thenReturn(Optional.of(character(3L)));
        when(goalRepository.findByProjectIdAndAgentRefAndStatusAndDeletedOrderByCreatedAtDesc(
                100L, "npc:3", PlanningService.STATUS_BLOCKED, 0)).thenReturn(List.of());
        assertEquals("", service.stalledGoalsSegment(100L, "npc:3", 13L * 86400L));
    }

    /** Manual transitions accept blocked as a legal status, and switching back to active clears the stuck reason. */
    @Test
    void updateGoalAcceptsBlockedAndClearsReasonOnReactivate() {
        ActorCharacterGoal g = goal(9L, "攒钱修屋顶");
        g.setStatus(PlanningService.STATUS_BLOCKED);
        g.setBlockedReason("连续 3 个游戏日没有进展");
        when(goalRepository.findById(9L)).thenReturn(Optional.of(g));
        when(goalRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(projectPort.projectOf(100L)).thenReturn(project(100L));
        when(projectPort.exists(100L)).thenReturn(true);

        service.updateGoal(9L, PlanningService.STATUS_ACTIVE, null, null);

        assertEquals(PlanningService.STATUS_ACTIVE, g.getStatus());
        assertNull(g.getBlockedReason(), "恢复进行中应清空卡住原因");
    }

    // ==================== Helpers ====================

    private com.holzyn.actor.shared.dto.project.ProjectView project(Long id) {
        return new com.holzyn.actor.shared.dto.project.ProjectView(id, 1L, null, null);
    }

    private ActorCharacter character(Long id) {
        ActorCharacter c = new ActorCharacter();
        c.setId(id);
        c.setProjectId(100L);
        c.setName("林安");
        c.setImportance(4);
        return c;
    }

    /** Fixture of an ordinary-type NPC; G1a requires setType("common") explicitly under the single main table, since the entity defaults to special. */
    private ActorCharacter commonCharacter(Long id) {
        ActorCharacter c = character(id);
        c.setType("common");
        return c;
    }

    private ActorWorldEngine engine(String runMode) {
        ActorWorldEngine e = new ActorWorldEngine();
        e.setProjectId(100L);
        e.setRunMode(runMode);
        return e;
    }

    /**
     * Makes the goal port resolve the same entity by id, matching the real repository semantics where the write side
     * calls findById first and then modifies the row.
     *
 * Since both reading and writing goals go through the CharacterGoalPort, and the mark* methods of the adapter
     * look the entity up again by id, so a unit test that only stubs the list query would see the write side silently
     * turn into a no-op. The parameter is the goal entity, whose id is already set.
     */
    private void indexGoals(ActorCharacterGoal... goals) {
        for (ActorCharacterGoal g : goals) {
            when(goalRepository.findById(g.getId())).thenReturn(Optional.of(g));
        }
    }

    private ActorCharacterGoal goal(Long id, String title) {
        ActorCharacterGoal g = new ActorCharacterGoal();
        g.setId(id);
        g.setProjectId(100L);
        g.setAgentRef("npc:3");
        g.setTitle(title);
        g.setStatus("active");
        g.setPriority(3);
        return g;
    }
}
