package com.holzyn.actor.domain.agent.runtime;

import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.domain.agent.action.service.AgentActionService;
import com.holzyn.actor.domain.npc.goal.entity.ActorActionPlan;
import com.holzyn.actor.domain.npc.goal.repository.ActorActionPlanRepository;
import com.holzyn.actor.domain.npc.profile.entity.ActorCharacter;
import com.holzyn.actor.domain.npc.profile.repository.ActorCharacterRepository;
import com.holzyn.actor.domain.world.service.WorldClockService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for the wait plan service, the time-aware actions of in the real-time behavioural decision system, in the
 * same package domain/agent/runtime.
 *
 * It verifies scheduleWaitPlan, where the switch, a non-positive duration and an unknown instant yield null and mean
 * immediate execution, while success stores the planned game instant and clamps the duration and the consecutive count,
 * with a count beyond the limit yielding null; noteActionExecuted resetting that count; and runDueWaitPlans, where a due
 * plan is marked done and triggers a new AI decision with ctx.stimulusType=wait_plan_due, an inactive gate skips it, and a
 * plan beyond the consecutive limit executes the original action directly.
 */
class WaitPlanServiceTest {

    private RealtimeDecisionProperties props;
    private ActorActionPlanRepository planRepository;
    private ActorCharacterRepository characterRepository;
    private AgentRuntime agentRuntime;
    private AgentActionService agentActionService;
    private RealtimeDecisionActivationService activationService;
    private PersonalityInjectionService personalityInjectionService;
    private WorldClockService worldClockService;
    private com.holzyn.actor.shared.port.agent.ActionAdjudicationPort actionAdjudicationPort;
    private WaitPlanService service;

    private final List<DecisionContext> triggeredCtxs = new ArrayList<>();

    @BeforeEach
    void setUp() throws Exception {
        props = new RealtimeDecisionProperties();
        planRepository = Mockito.mock(ActorActionPlanRepository.class);
        characterRepository = Mockito.mock(ActorCharacterRepository.class);
        agentRuntime = Mockito.mock(AgentRuntime.class);
        agentActionService = Mockito.mock(AgentActionService.class);
        activationService = Mockito.mock(RealtimeDecisionActivationService.class);
        personalityInjectionService = Mockito.mock(PersonalityInjectionService.class);
        // plans are read and written only through contracts, with the real adapter wrapping the mock repository,
        // so the test still stubs at the repository.
        service = new WaitPlanService(props,
                com.holzyn.actor.testsupport.ViewFixtures.planPort(planRepository),
                com.holzyn.actor.testsupport.ViewFixtures.planCommandPort(planRepository),
                com.holzyn.actor.testsupport.ViewFixtures.queryPort(characterRepository, null));

        // The startup fix for the bean cycle made agentRuntime a @Lazy field, and the test wires the mock through
        // reflection.
        java.lang.reflect.Field f0 = WaitPlanService.class.getDeclaredField("agentRuntime");
        f0.setAccessible(true);
        f0.set(service, agentRuntime);

        worldClockService = Mockito.mock(WorldClockService.class);
        when(worldClockService.currentEngineGameSecond(any())).thenReturn(36000L);
        java.lang.reflect.Field f1 = WaitPlanService.class.getDeclaredField("worldClockService");
        f1.setAccessible(true);
        f1.set(service, worldClockService);

        IdentityPort currentUserProvider = Mockito.mock(IdentityPort.class);
        when(currentUserProvider.currentUserId()).thenReturn(1L);
        java.lang.reflect.Field f2 = WaitPlanService.class.getDeclaredField("currentUserProvider");
        f2.setAccessible(true);
        f2.set(service, currentUserProvider);

        java.lang.reflect.Field f3 = WaitPlanService.class.getDeclaredField("realtimeDecisionActivationService");
        f3.setAccessible(true);
        f3.set(service, activationService);
        when(activationService.isActive(any())).thenReturn(true);

        java.lang.reflect.Field f4 = WaitPlanService.class.getDeclaredField("personalityInjectionService");
        f4.setAccessible(true);
        f4.set(service, personalityInjectionService);
        when(personalityInjectionService.buildPersonalitySegment(any(), any(), any(), any())).thenReturn("");

        java.lang.reflect.Field f5 = WaitPlanService.class.getDeclaredField("agentActionService");
        f5.setAccessible(true);
        f5.set(service, agentActionService);

        // Execution leaves through the adjudication gate, the single execution entry point, so that is the collaborator
        // to observe.
        actionAdjudicationPort = Mockito.mock(com.holzyn.actor.shared.port.agent.ActionAdjudicationPort.class);
        java.lang.reflect.Field f6 = WaitPlanService.class.getDeclaredField("actionAdjudicationService");
        f6.setAccessible(true);
        f6.set(service, actionAdjudicationPort);

        Mockito.doAnswer(inv -> {
            triggeredCtxs.add(inv.getArgument(2));
            return AgentResult.success(inv.getArgument(0), inv.getArgument(1), null, List.of(), "mock");
        }).when(agentRuntime).trigger(any(), any(), any());

        when(planRepository.findByStatusAndPlannedGameSecondLessThanEqual(anyString(), any())).thenReturn(List.of());
        com.holzyn.actor.testsupport.PortStubs.fill(service);
    }

    // ==================== scheduleWaitPlan ====================

    @Test
    void scheduleWaitPlan_disabledReturnsNull() {
        props.setTimeSenseActionEnabled(false);
        assertNull(service.scheduleWaitPlan(1L, "npc:1", 36000L, 30, new java.util.LinkedHashMap<>()));
    }

    @Test
    void scheduleWaitPlan_invalidInputsReturnNull() {
        assertNull(service.scheduleWaitPlan(1L, "npc:1", 36000L, 0, new java.util.LinkedHashMap<>()),
                "waitMinutes<=0 → null 立即执行");
        // The game instant is unknown, with null passed explicitly and the world clock unavailable, so the result is null:
        // nothing can be scheduled and the action runs immediately.
        when(worldClockService.currentEngineGameSecond(any())).thenReturn(null);
        assertNull(service.scheduleWaitPlan(1L, "npc:1", null, 30, new java.util.LinkedHashMap<>()),
                "游戏时刻未知 → null（无法排期）");
    }

    @Test
    void scheduleWaitPlan_successComputesGameSecond() {
        Long until = service.scheduleWaitPlan(1L, "npc:1", 36000L, 30, new java.util.LinkedHashMap<>());
        assertEquals(Long.valueOf(36000L + 30 * 60L), until, "计划游戏时刻 = 当前 + wait_minutes×60");
        assertEquals(1, service.consecutiveCount(1L, "npc:1"), "连续等待计数 +1");
    }

    @Test
    void scheduleWaitPlan_capsMaxGameMinutes() {
        props.setWaitMaxGameMinutes(120);
        Long until = service.scheduleWaitPlan(1L, "npc:1", 36000L, 5000, new java.util.LinkedHashMap<>());
        assertEquals(Long.valueOf(36000L + 120 * 60L), until, "等待时长钳制到 wait-max-game-minutes");
    }

    @Test
    void scheduleWaitPlan_consecutiveCapReturnsNull() {
        props.setWaitMaxConsecutive(2);
        assertNotNull(service.scheduleWaitPlan(1L, "npc:1", 36000L, 10, new java.util.LinkedHashMap<>()));
        assertNotNull(service.scheduleWaitPlan(1L, "npc:1", 36100L, 10, new java.util.LinkedHashMap<>()));
        assertNull(service.scheduleWaitPlan(1L, "npc:1", 36200L, 10, new java.util.LinkedHashMap<>()),
                "连续等待超限 → 不再排期（立即执行，防死循环）");
    }

    @Test
    void scheduleWaitPlan_prefersEnginePositionOverPassedGameSecond() {
        // Smoke fix of an immediate decision carries ctx.gameSecond set to the event instant of the flow clock,
        // while the due check in runDueWaitPlans uses the engine position of hour times 3600. With two different sources the
        // wait plans would never become due and the Q12 re-decision would die. The engine position of the world clock, which
        // the mock returns as 36000, is therefore the single baseline, and the flow clock instant from the caller is
        // ignored.
        Long until = service.scheduleWaitPlan(1L, "npc:1", 999999999L, 30, new java.util.LinkedHashMap<>());
        assertEquals(Long.valueOf(36000L + 30 * 60L), until, "以引擎位置为基准，忽略入参（流动时钟）");
    }

    @Test
    void noteActionExecuted_resetsCounter() {
        service.scheduleWaitPlan(1L, "npc:1", 36000L, 10, new java.util.LinkedHashMap<>());
        assertEquals(1, service.consecutiveCount(1L, "npc:1"));
        service.noteActionExecuted(1L, "npc:1");
        assertEquals(0, service.consecutiveCount(1L, "npc:1"), "非等待行动执行后重置");
    }

    // ==================== runDueWaitPlans ====================

    private ActorActionPlan waitPlan(Long id, Long characterId, String action) {
        ActorActionPlan p = new ActorActionPlan();
        p.setId(id);
        p.setCharacterId(characterId);
        p.setStatus("planned");
        p.setPlannedGameSecond(36000L);
        p.setActionJson("{\"type\":\"custom\",\"action\":\"" + action + "\",\"target\":\"河边\",\"urgency\":2}");
        // The port marks completion by id, so without registering this row the state cannot be written back to this
        // entity.
        when(planRepository.findById(id)).thenReturn(java.util.Optional.of(p));
        return p;
    }

    /** Entity to contract view; the service entry point takes an ActionPlanView. */
    private static com.holzyn.actor.shared.dto.agent.ActionPlanView viewOf(ActorActionPlan p) {
        return com.holzyn.actor.testsupport.ViewFixtures.plan()
                .planId(p.getId()).characterId(p.getCharacterId())
                .actionJson(p.getActionJson()).status(p.getStatus())
                .plannedGameSecond(p.getPlannedGameSecond()).build();
    }

    private ActorCharacter charOf(Long id) {
        ActorCharacter ch = new ActorCharacter();
        ch.setId(id);
        ch.setProjectId(1L);
        ch.setName("甲");
        return ch;
    }

    @Test
    void runDueWaitPlans_marksDoneAndRedeciDes() throws Exception {
        ActorActionPlan plan = waitPlan(10L, 1L, "去河边打水");
        when(planRepository.findByStatusAndPlannedGameSecondLessThanEqual(eq("planned"), eq(36000L)))
                .thenReturn(List.of(plan));
        when(characterRepository.findById(1L)).thenReturn(java.util.Optional.of(charOf(1L)));

        service.runDueWaitPlans(1L, 36000L);

        assertEquals("done", plan.getStatus(), "原等待计划标记完成");
        verify(planRepository).save(plan);
        // made this asynchronous: the due re-decision is triggered on a virtual thread, so the test polls until it
        // lands.
        awaitTriggered(1);
        assertEquals(1, triggeredCtxs.size(), "到点重新决策一次");
        DecisionContext ctx = triggeredCtxs.get(0);
        assertEquals("wait_plan_due", ctx.stimulusType(), "等待到期刺激类型");
        assertTrue(ctx.situation().contains("去河边打水"), "情境含原动作提示");
        verify(agentRuntime).trigger(eq(AgentTrigger.STIMULUS), eq("npc:1"), any());
    }

    /** The asynchronous helper, which polls until the due re-decision lands on its virtual thread; the timeout is 3 seconds, and since the trigger is a mock returning at once the real wait is microseconds. */
    private void awaitTriggered(int expected) throws InterruptedException {
        long deadline = System.currentTimeMillis() + 3000;
        while (triggeredCtxs.size() < expected && System.currentTimeMillis() < deadline) {
            Thread.sleep(20);
        }
    }

    @Test
    void runDueWaitPlans_inactiveProjectSkips() {
        when(activationService.isActive(eq(1L))).thenReturn(false);
        ActorActionPlan plan = waitPlan(10L, 1L, "去河边打水");
        when(planRepository.findByStatusAndPlannedGameSecondLessThanEqual(eq("planned"), eq(36000L)))
                .thenReturn(List.of(plan));
        when(characterRepository.findById(1L)).thenReturn(java.util.Optional.of(charOf(1L)));

        service.runDueWaitPlans(1L, 36000L);

        assertEquals("planned", plan.getStatus(), "未激活项目：保持 planned 不触发");
        verify(agentRuntime, never()).trigger(any(), any(), any());
    }

    @Test
    void runDueWaitPlans_consecutiveCapDirectExecutes() {
        props.setWaitMaxConsecutive(2);
        service.scheduleWaitPlan(1L, "npc:1", 36000L, 10, new java.util.LinkedHashMap<>());
        service.scheduleWaitPlan(1L, "npc:1", 36100L, 10, new java.util.LinkedHashMap<>());
        // The consecutive limit is reached, so the third due plan executes the original action directly without a new
        // decision.
        ActorActionPlan plan = waitPlan(10L, 1L, "去河边打水");
        when(planRepository.findByStatusAndPlannedGameSecondLessThanEqual(eq("planned"), eq(37000L)))
                .thenReturn(List.of(plan));
        when(characterRepository.findById(1L)).thenReturn(java.util.Optional.of(charOf(1L)));

        service.runDueWaitPlans(1L, 37000L);

        verify(actionAdjudicationPort).executeGated(anyLong());
        verify(agentRuntime, never()).trigger(any(), any(), any());
        assertEquals(0, service.consecutiveCount(1L, "npc:1"), "直接执行后重置连续计数");
    }

    @Test
    void runDueWaitPlans_noDuePlansNoop() {
        service.runDueWaitPlans(1L, 36000L);
        verify(agentRuntime, never()).trigger(any(), any(), any());
        verify(actionAdjudicationPort, never()).executeGated(anyLong());
    }

    // ==================== P1-5 wait placeholders ====================

    /**
     * P1-5: when action_json has no action key, which is common for the ReAct contract names inside schedule plan effects,
     * the original action is read from action_detail instead of falling back to a placeholder sentence.
     */
    @Test
    void originalActionOfFallsBackToActionDetailKey() {
        var plan = com.holzyn.actor.testsupport.ViewFixtures.plan()
                .actionJson("{\"action_detail\":\"去铁匠铺催铁料\",\"action_type\":\"move_to\"}").build();
        assertEquals("去铁匠铺催铁料", service.originalActionOf(plan));
    }

    /**
     * P1-5: when the value inside action_json is itself a JSON string it is unwrapped into plain language, so JSON is
     * never spliced into the stimulus as if it were an action.
     */
    @Test
    void originalActionOfUnwrapsNestedJson() {
        var plan = com.holzyn.actor.testsupport.ViewFixtures.plan()
                .actionJson("{\"action\":\"{\\\"action\\\":\\\"去米行讨碗水喝\\\"}\"}").build();
        assertEquals("去米行讨碗水喝", service.originalActionOf(plan));
    }

    /**
     * P1-5: when no plain language can be recovered the result is null, and the caller rewrites the text into a neutral
     * hint without a quotation, instead of treating the thing the character meant to do as words it really said.
     */
    @Test
    void originalActionOfReturnsNullWhenNothingExtractable() {
        assertNull(service.originalActionOf(com.holzyn.actor.testsupport.ViewFixtures.plan().actionJson("{}").build()));
        assertNull(service.originalActionOf(
                com.holzyn.actor.testsupport.ViewFixtures.plan().actionJson("   ").build()));
        assertNull(service.originalActionOf(
                com.holzyn.actor.testsupport.ViewFixtures.plan().actionJson("{\"foo\": 1}").build()));
    }

    /**
     * P1-5: when the original action cannot be recovered the stimulus text must contain neither a placeholder sentence nor
     * an empty quotation bracket.
     */
    @Test
    void runDueWaitPlans_placeholderNeverLeaksIntoStimulus() throws Exception {
        ActorActionPlan plan = waitPlan(11L, 1L, "去河边打水");
        plan.setActionJson("{\"foo\": 1}");
        when(planRepository.findById(11L)).thenReturn(java.util.Optional.of(plan));
        when(planRepository.findByStatusAndPlannedGameSecondLessThanEqual(eq("planned"), eq(36000L)))
                .thenReturn(List.of(plan));
        when(characterRepository.findById(1L)).thenReturn(java.util.Optional.of(charOf(1L)));

        service.runDueWaitPlans(1L, 36000L);

        awaitTriggered(1);
        assertEquals(1, triggeredCtxs.size());
        String situation = triggeredCtxs.get(0).situation();
        assertTrue(!situation.contains("那件原本打算去做的事"), "不得再出现占位句：" + situation);
        assertTrue(!situation.contains("「」"), "不得出现空引用：" + situation);
        assertTrue(situation.contains("The moment has come"), "仍要给「到点了」的提示：" + situation);
    }
}
