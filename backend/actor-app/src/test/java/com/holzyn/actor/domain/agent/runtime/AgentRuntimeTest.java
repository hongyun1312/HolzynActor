package com.holzyn.actor.domain.agent.runtime;

import com.holzyn.actor.support.tick.TickBarrier;
import com.holzyn.actor.domain.agent.action.service.AgentActionService;
import com.holzyn.actor.domain.npc.profile.entity.ActorAgentProfile;
import com.holzyn.actor.domain.agent.brain.service.BrainProfileService;
import com.holzyn.actor.domain.agent.learning.LearningService;
import com.holzyn.actor.domain.memory.service.AgentMemoryService;
import com.holzyn.actor.domain.agent.perception.PerceptionService;
import com.holzyn.actor.domain.agent.thinking.DecisionService;
import com.holzyn.actor.domain.npc.goal.entity.ActorActionPlan;
import com.holzyn.actor.domain.npc.goal.repository.ActorActionPlanRepository;
import com.holzyn.actor.domain.npc.profile.entity.ActorCharacter;
import com.holzyn.actor.domain.npc.profile.repository.ActorCharacterRepository;
import com.holzyn.actor.domain.npc.profile.service.NpcTypeResolver;
import com.holzyn.actor.domain.character.service.CharacterService;
import com.holzyn.actor.domain.dialogue.entity.ActorConversation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mockito;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import com.holzyn.actor.domain.agent.runtime.service.DecisionLedgerService;

/**
 * Unit tests for AgentRuntime, the C3 decision loop pipeline of stage C with the composite action trigger wiring, in the
 * same package domain/agent/runtime.
 *
 * It verifies the dispatch of trigger sources, where a dialogue trigger only records the decision chain while an engine
 * tick executes the action component; the pipeline order of perception, memory, thinking through DecisionService, action
 * through the action adjudication gate and learning through LearningService; re-entrancy, where a second trigger while
 * running
 * returns at once; budget linkage, where the runtime opens or reuses a window and falls back to procedural decisions
 * instead of freezing when the budget runs out; ordinary and programmatic agents not delegating thinking to the AI; and
 * the composite action trigger with its ownership check, plan persistence, scheduling and execution plus the automatic
 * evaluation after a dialogue or an event.
 */
class AgentRuntimeTest {

    private PerceptionService perceptionService;
    private AgentMemoryService agentMemoryService;
    private DecisionService decisionService;
    private AgentActionService agentActionService;
    private LearningService learningService;
    private BudgetGuard budgetGuard;
    private BrainProfileService brainProfileService;
    private ActorCharacterRepository characterRepository;
    private CharacterService characterService;
    private ActorActionPlanRepository planRepository;
    private com.holzyn.actor.shared.port.dialogue.ConversationPort conversationPort;
    private com.holzyn.actor.shared.port.agent.ActionAdjudicationPort actionAdjudicationPort;
    private AgentRuntime runtime;

    @BeforeEach
    void setUp() {
        perceptionService = Mockito.mock(PerceptionService.class);
        agentMemoryService = Mockito.mock(AgentMemoryService.class);
        decisionService = Mockito.mock(DecisionService.class);
        agentActionService = Mockito.mock(AgentActionService.class);
        learningService = Mockito.mock(LearningService.class);
        budgetGuard = new BudgetGuard();
        brainProfileService = Mockito.mock(BrainProfileService.class);
        characterRepository = Mockito.mock(ActorCharacterRepository.class);
        characterService = Mockito.mock(CharacterService.class);
        planRepository = Mockito.mock(ActorActionPlanRepository.class);
        // Since action plans go through ActionPlanCommandPort, whose adapter maps the repository value to a view, a
        // mocked save returning null would make the adapter throw. Returning the argument matches JPA save semantics, and
        // so does assigning the generated id: execution is keyed by plan id, so an unsaved row could not be executed.
        AtomicLong planIds = new AtomicLong(1);
        when(planRepository.save(any(com.holzyn.actor.domain.npc.goal.entity.ActorActionPlan.class)))
                .thenAnswer(inv -> {
                    com.holzyn.actor.domain.npc.goal.entity.ActorActionPlan plan = inv.getArgument(0);
                    if (plan.getId() == null) {
                        plan.setId(planIds.getAndIncrement());
                    }
                    return plan;
                });
        conversationPort = Mockito.mock(com.holzyn.actor.shared.port.dialogue.ConversationPort.class);
        runtime = new AgentRuntime(perceptionService,
                com.holzyn.actor.testsupport.ViewFixtures.memoryQueryPort(agentMemoryService),
                decisionService,
                agentActionService, learningService, budgetGuard,
                brainProfileService,
                com.holzyn.actor.testsupport.ViewFixtures.queryPort(characterRepository, null, characterService),
                com.holzyn.actor.testsupport.ViewFixtures.planPort(planRepository),
                com.holzyn.actor.testsupport.ViewFixtures.planCommandPort(planRepository),
                conversationPort, new ObjectMapper(), null);
        // @Value fields are not injected in unit tests, so the production defaults are filled in explicitly.
        ReflectionTestUtils.setField(runtime, "agentEnabled", true);
        ReflectionTestUtils.setField(runtime, "defaultBudgetPerTick", 5);
        ReflectionTestUtils.setField(runtime, "autoEvaluate", true);
        // Brain profile resolution: npc:1 is full and goes through AI thinking, while npc:5 is light because it is
        // ordinary.
        when(brainProfileService.resolveByRef("npc:1"))
                .thenReturn(profile("full"));
        when(brainProfileService.resolveByRef("npc:5"))
                .thenReturn(profile("light"));
        // The special character entity loaded by the thinking step.
        ActorCharacter ch = new ActorCharacter();
        ch.setId(1L);
        ch.setProjectId(100L);
        ch.setName("测试角色");
        ch.setImportance(4);
        when(characterRepository.findById(1L)).thenReturn(Optional.of(ch));
        // The ordinary NPC fixture, which must set type=common explicitly under the single main table, so npc:5 takes the
        // branch that delegates neither thinking nor action.
        ActorCharacter commonNpc = new ActorCharacter();
        commonNpc.setId(5L);
        commonNpc.setProjectId(100L);
        commonNpc.setName("普通居民");
        commonNpc.setType("common");
        when(characterRepository.findById(5L)).thenReturn(Optional.of(commonNpc));
        // The composite action trigger gets the character entity back from the ownership check.
        when(characterService.requireOwned(1L, 1L)).thenReturn(ch);
        // Action execution leaves through the adjudication gate, the single execution entry point, so that is the
        // collaborator to observe rather than the action component one level below it.
        actionAdjudicationPort = Mockito.mock(com.holzyn.actor.shared.port.agent.ActionAdjudicationPort.class);
        ReflectionTestUtils.setField(runtime, "actionAdjudicationService", actionAdjudicationPort);
        com.holzyn.actor.testsupport.PortStubs.fill(runtime);
    }

    /** Builds an executed decision, as returned by the thinking component. */
    private Map<String, Object> decision() {
        return Map.of("type", "schedule", "action", "按日常习惯活动", "target", "驻地附近",
                "reason", "测试", "urgency", 3);
    }

    private com.holzyn.actor.shared.dto.character.AgentProfileView profile(String brainLevel) {
        return com.holzyn.actor.testsupport.ViewFixtures.agent()
                .profileId(10L).agentType("special").agentRefId(1L).brainLevel(brainLevel).build();
    }

    // ==================== Dispatch of trigger sources, where each enum routes correctly and C3 delegates to the new components ====================

    /**
     * An ENGINE_TICK trigger delegates thinking to DecisionService.generateDecision and, since it is not a dialogue,
     * persists the plan and hands it to the action adjudication gate, so the action component executes the decision
     * plan.
     */
    @Test
    void engineTickTriggerDelegatesThinkingAndAction() {
        when(decisionService.generateDecision(any(), any(), any(), anyBoolean())).thenReturn(decision());
        DecisionContext ctx = DecisionContext.builder().projectId(100L).userId(1L).build();

        AgentResult result = runtime.trigger(AgentTrigger.ENGINE_TICK, "npc:1", ctx);

        assertTrue(result.success());
        verify(decisionService, times(1)).generateDecision(any(), any(), any(), anyBoolean());
        // The action plan is persisted and the action component executes it, which is the C3 wiring.
        verify(planRepository, times(1)).save(any(ActorActionPlan.class));
        verify(actionAdjudicationPort, times(1)).executeGated(anyLong());
        assertTrue(result.steps().contains("roleplay_action"));
    }

    /**
     * A DIALOG trigger leaves the streaming reply to RoleplayService, which is the C3 wiring, so the facade only records the
     * decision chain and executes no action, which keeps the SSE input and output out of the facade.
     */
    @Test
    void dialogTriggerRecordsDecisionLinkWithoutExecutingAction() {
        when(decisionService.generateDecision(any(), any(), any(), anyBoolean())).thenReturn(decision());
        DecisionContext ctx = DecisionContext.builder()
                .projectId(100L).userId(1L).conversationId(200L).build();

        AgentResult result = runtime.trigger(AgentTrigger.DIALOG, "npc:1", ctx);

        assertTrue(result.success());
        assertEquals(AgentTrigger.DIALOG, result.trigger());
        // Thinking still happens inside the decision chain.
        verify(decisionService, times(1)).generateDecision(any(), any(), any(), anyBoolean());
        // A dialogue trigger executes no action, because RoleplayService carries the streaming reply.
        verify(actionAdjudicationPort, never()).executeGated(anyLong());
        assertTrue(result.steps().containsAll(List.of("perception", "memory", "thinking", "roleplay_action", "learning")));
    }

    /**
     * A MANUAL trigger routes correctly through the shell and, with no conversation, executes the action component.
     */
    @Test
    void manualTriggerRoutesCorrectly() {
        when(decisionService.generateDecision(any(), any(), any(), anyBoolean())).thenReturn(decision());
        DecisionContext ctx = DecisionContext.builder().projectId(100L).userId(1L).build();

        AgentResult result = runtime.manualTrigger("npc:1", ctx);

        assertEquals(AgentTrigger.MANUAL, result.trigger());
        verify(decisionService).generateDecision(any(), any(), any(), anyBoolean());
        verify(actionAdjudicationPort).executeGated(anyLong());
    }

    /**
     * An ordinary NPC, npc:5 with type=common, has no special decision chain, so neither thinking nor the action component is
     * delegated and only a placeholder runs, while perception and memory are still really called and the learning skeleton
     * still runs.
     */
    @Test
    void commonNpcRefSkipsComponentDelegation() {
        DecisionContext ctx = DecisionContext.builder()
                .projectId(100L).userId(1L).conversationId(200L).query("在吗").build();

        AgentResult result = runtime.trigger(AgentTrigger.DIALOG, "npc:5", ctx);

        assertTrue(result.success());
        assertEquals("light", result.brainLevel());
        verify(perceptionService).buildPerception(100L, "npc:5", null);
        verify(agentMemoryService).retrieve(100L, "npc:5", "在吗", 8);
        verify(decisionService, never()).generateDecision(any(), any(), any(), anyBoolean());
        verify(actionAdjudicationPort, never()).executeGated(anyLong());
        assertTrue(result.steps().containsAll(List.of("perception", "memory", "thinking", "roleplay_action", "learning")));
    }

    /**
     * With the master switch off, agentEnabled=false, the trigger is skipped outright and no pipeline step runs.
     */
    @Test
    void disabledAgentSkipsPipeline() {
        ReflectionTestUtils.setField(runtime, "agentEnabled", false);
        DecisionContext ctx = DecisionContext.builder().projectId(100L).build();

        AgentResult result = runtime.trigger(AgentTrigger.MANUAL, "npc:1", ctx);

        assertTrue(result.success());
        verify(perceptionService, never()).buildPerception(anyLong(), anyString(), any());
        verify(decisionService, never()).generateDecision(any(), any(), any(), anyBoolean());
    }

    // ==================== Pipeline order: perception, memory, thinking, action and learning ====================

    /**
     * The pipeline order assertion: perception, then memory, then thinking through DecisionService, then the action
     * adjudication gate.
     */
    @Test
    void pipelineRunsInOrder() {
        when(decisionService.generateDecision(any(), any(), any(), anyBoolean())).thenReturn(decision());
        DecisionContext ctx = DecisionContext.builder()
                .projectId(100L).userId(1L).query("聊聊").build();

        runtime.trigger(AgentTrigger.ENGINE_TICK, "npc:1", ctx);

        InOrder inOrder = Mockito.inOrder(perceptionService, agentMemoryService, decisionService, actionAdjudicationPort);
        inOrder.verify(perceptionService).buildPerception(100L, "npc:1", null);
        inOrder.verify(agentMemoryService).retrieve(100L, "npc:1", "聊聊", 8);
        inOrder.verify(decisionService).generateDecision(any(), any(), any(), anyBoolean());
        inOrder.verify(actionAdjudicationPort).executeGated(anyLong());
    }

    // ==================== Re-entrancy: per character since O6 G1a, with a configuration fallback to a project-wide single lock ====================

    /**
     * Re-entrancy, whose default granularity since O6 G1a is per character: a second trigger while the same character is
     * deciding returns reentrant at once without running any pipeline step, while another character is unaffected. This
     * locks the regression where stimulus-driven real-time decisions were crowded out by the tick decisions of other NPCs,
     * since before the change a single global lock blocked everything while any character was running.
     */
    @Test
    @SuppressWarnings("unchecked")
    void reentrantTriggerIsPerCharacter() {
        ReflectionTestUtils.setField(runtime, "reentrancyPerCharacter", true);
        java.util.Set<String> refs =
                (java.util.Set<String>) ReflectionTestUtils.getField(runtime, "runningRefs");
        DecisionContext ctx = DecisionContext.builder().projectId(100L).build();

        refs.add("100|npc:1");
        AgentResult same = runtime.trigger(AgentTrigger.MANUAL, "npc:1", ctx);
        assertTrue(same.reentrant(), "同一角色正在决策 → 重入直接返回");
        assertFalse(same.success());

        AgentResult other = runtime.trigger(AgentTrigger.MANUAL, "npc:2", ctx);
        assertFalse(other.reentrant(), "另一个角色不应被拦（按角色防重入）");
        refs.clear();
    }

    /**
     * The fallback switch: holzyn.actor.agent.reentrancy-per-character=false restores the project-wide single lock, so any
     * character is reentrant while running is true. It lets the concurrent model be rolled back quickly without a rebuild if
     * problems appear.
     */
    @Test
    void reentrantLegacyProjectLockStillWorks() {
        ReflectionTestUtils.setField(runtime, "reentrancyPerCharacter", false);
        ReflectionTestUtils.setField(runtime, "running", new AtomicBoolean(true));
        DecisionContext ctx = DecisionContext.builder().projectId(100L).build();

        AgentResult result = runtime.trigger(AgentTrigger.MANUAL, "npc:1", ctx);

        assertTrue(result.reentrant());
        assertFalse(result.success());
        verify(perceptionService, never()).buildPerception(anyLong(), anyString(), any());
        verify(decisionService, never()).generateDecision(any(), any(), any(), anyBoolean());
    }

    // ==================== Budget linkage across beginTick, tryConsume and endTick ====================

    /**
     * The budget window: without an outer window the trigger opens its own beginTick and clears it through endTick
     * afterwards, which returns budgetTotal to -1.
     */
    @Test
    void budgetWindowOpenedAndClosed() {
        assertEquals(-1, budgetGuard.budgetTotal(100L), "初始无窗口");
        when(decisionService.generateDecision(any(), any(), any(), anyBoolean())).thenReturn(decision());
        DecisionContext ctx = DecisionContext.builder().projectId(100L).userId(1L).build();

        runtime.trigger(AgentTrigger.ENGINE_TICK, "npc:1", ctx);

        assertEquals(-1, budgetGuard.budgetTotal(100L), "结束后窗口已清理（endTick）");
        verify(decisionService, times(1)).generateDecision(any(), any(), any(), anyBoolean());
    }

    /**
     * With the budget exhausted, and an outer window of budget 0, the thinking step takes a procedural decision instead of
     * delegating to AI thinking and never freezes, which fixes C-6, and the procedural decision still executes the action
     * while the outer window is not mistakenly cleared by endTick.
     */
    @Test
    void budgetExhaustedFallsBackProgrammaticAndPreservesOuterWindow() {
        budgetGuard.beginTick(100L, 0);
        when(decisionService.generateProgrammaticDecision(any())).thenReturn(decision());
        DecisionContext ctx = DecisionContext.builder().projectId(100L).userId(1L).build();

        AgentResult result = runtime.trigger(AgentTrigger.ENGINE_TICK, "npc:1", ctx);

        verify(decisionService, never()).generateDecision(any(), any(), any(), anyBoolean());
        verify(decisionService, times(1)).generateProgrammaticDecision(any());
        verify(actionAdjudicationPort, times(1)).executeGated(anyLong());
        assertTrue(result.success(), "预算用尽不中断管线（程序化兜底）");
        assertTrue(result.steps().contains("thinking"));
        assertEquals(0, budgetGuard.budgetTotal(100L), "外层窗口未被 endTick 清理");
    }

    /**
     * With an outer window holding enough budget the runtime reuses that budget instead of opening a new one, and the
     * thinking component delegates to DecisionService normally.
     */
    @Test
    void reusesOuterBudgetWindow() {
        budgetGuard.beginTick(100L, 3);
        when(decisionService.generateDecision(any(), any(), any(), anyBoolean())).thenReturn(decision());
        DecisionContext ctx = DecisionContext.builder().projectId(100L).userId(1L).build();

        runtime.trigger(AgentTrigger.ENGINE_TICK, "npc:1", ctx);

        assertEquals(2, budgetGuard.remaining(100L), "复用的外层窗口消耗 1 次预算");
        assertEquals(3, budgetGuard.budgetTotal(100L));
        verify(decisionService, times(1)).generateDecision(any(), any(), any(), anyBoolean());
    }

    // ==================== Composite action trigger (triggerAction, the C3 wiring of ActionController) ====================

    /**
     * triggerAction performs the ownership check, persists the plan and executes at once, by calling execute when there is
     * no planned time.
     */
    @Test
    void triggerActionPersistsPlanAndExecutesImmediately() {
        when(decisionService.generateDecision(any(), any(), any(), anyBoolean())).thenReturn(decision());
        when(characterService.requireOwned(1L, 1L))
                .thenReturn(character(1L, 100L, "测试角色"));

        com.holzyn.actor.shared.dto.agent.ActionPlanView plan = runtime.triggerAction(1L, 1L, "manual", null,
                "手动触发", null, null);

        assertNotNull(plan);
        assertEquals(Long.valueOf(1L), plan.characterId());
        assertEquals("manual", plan.triggerType());
        verify(characterService).requireOwned(1L, 1L);
        verify(planRepository).save(any(ActorActionPlan.class));
        verify(actionAdjudicationPort).executeGated(plan.planId());
        // Locked after the C3 fix: without an outer budget window triggerAction opens its own, so thinking goes to the AI
        // decision chain instead of the procedural fallback.
        verify(decisionService).generateDecision(any(), any(), any(), anyBoolean());
    }

    /**
     * triggerAction with a planned time in the future keeps the plan in the planned state for the scheduler, executed when
     * due by ActionScheduledJob, and does not execute it now.
     */
    @Test
    void triggerActionWithFuturePlannedTimeSchedules() {
        when(decisionService.generateDecision(any(), any(), any(), anyBoolean())).thenReturn(decision());
        when(characterService.requireOwned(1L, 1L)).thenReturn(character(1L, 100L, "测试角色"));

        com.holzyn.actor.shared.dto.agent.ActionPlanView plan = runtime.triggerAction(1L, 1L, "manual", null,
                null, LocalDateTime.now().plusMinutes(30), null);

        assertEquals("planned", plan.status());
        verify(actionAdjudicationPort, never()).executeGated(anyLong());
        // The scheduled path also goes through the AI decision chain first, opening its own budget window.
        verify(decisionService).generateDecision(any(), any(), any(), anyBoolean());
    }

    /**
     * triggerAction with a failed ownership check, because the character does not exist, throws and executes nothing.
     */
    @Test
    void triggerActionRequiresOwned() {
        when(characterService.requireOwned(1L, 1L)).thenThrow(new RuntimeException("角色不存在"));
        try {
            runtime.triggerAction(1L, 1L, "manual", null, null, null, null);
        } catch (RuntimeException e) {
            assertEquals("角色不存在", e.getMessage());
        }
        verify(actionAdjudicationPort, never()).executeGated(anyLong());
    }

    // ==================== Automatic evaluation after a dialogue or event (the C3 wiring of RoleplayService and WorldEventService) ====================

    /**
     * evaluateAfterDialogAsync walks the conversation members and triggers an automatic action after the dialogue only for
     * characters that are not deleted and have an importance of at least 3.
     */
    @Test
    void evaluateAfterDialogTriggersHighImportanceMembers() {
        com.holzyn.actor.shared.dto.dialogue.ConversationMemberView m1 = member(1L, 1L); // Importance 4, high enough to trigger.
        com.holzyn.actor.shared.dto.dialogue.ConversationMemberView m2 = member(1L, 9L); // Importance 2, low enough to skip.
        when(conversationPort.activeMembersOf(100L)).thenReturn(List.of(m1, m2));
        // A low-importance character with importance 2 is skipped by the automatic evaluation.
        ActorCharacter low = new ActorCharacter();
        low.setId(9L);
        low.setProjectId(100L);
        low.setImportance(2);
        when(characterRepository.findById(9L)).thenReturn(Optional.of(low));
        when(characterService.requireOwned(1L, 1L)).thenReturn(character(1L, 100L, "高重要度"));
        when(decisionService.generateDecision(any(), any(), any(), anyBoolean())).thenReturn(decision());

        // The evaluation core is called synchronously, which is the package-visible method and makes the check
        // deterministic, while the asynchronous wrapper is covered by evaluateAfterDialogAsync.
        runtime.evaluateMembers(100L, 1L, "after_dialog");

        verify(conversationPort).activeMembersOf(100L);
        verify(characterRepository).findById(1L);
        verify(characterService).requireOwned(1L, 1L);
        verify(characterService, never()).requireOwned(9L, 1L);
        verify(actionAdjudicationPort, times(1)).executeGated(anyLong());
        // The automatic evaluation after a dialogue also goes through the AI decision chain, opening its own budget window
        // rather than falling back to procedural decisions.
        verify(decisionService, times(1)).generateDecision(any(), any(), any(), anyBoolean());
    }

    private ActorCharacter character(Long id, Long projectId, String name) {
        ActorCharacter ch = new ActorCharacter();
        ch.setId(id);
        ch.setProjectId(projectId);
        ch.setName(name);
        return ch;
    }

    /**
 * The member row fixture, which since is the P125 contract view.
     */
    private com.holzyn.actor.shared.dto.dialogue.ConversationMemberView member(Long conversationId, Long characterId) {
        return new com.holzyn.actor.shared.dto.dialogue.ConversationMemberView(characterId, conversationId, characterId,
                "special", null, null);
    }

    // ==================== The tick shell (the engine_tick trigger shell, called by WorldEngine since C3) ====================

    /**
     * The tick shell walks the undeleted special characters of the project and triggers ENGINE_TICK once for each, which
     * WorldEngine drives hour by hour since C3.
     */
    @Test
    void tickShellTriggersPerCharacter() {
        ActorCharacter c1 = new ActorCharacter();
        c1.setId(1L);
        ActorCharacter c2 = new ActorCharacter();
        c2.setId(2L);
        c2.setProjectId(100L);
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(100L, 0))
                .thenReturn(List.of(c1, c2));
        when(characterRepository.findById(2L)).thenReturn(Optional.of(c2));
        when(brainProfileService.resolveByRef(anyString())).thenReturn(profile("full"));
        when(decisionService.generateDecision(any(), any(), any(), anyBoolean())).thenReturn(decision());

        List<AgentResult> results = runtime.tick(100L);

        assertEquals(2, results.size());
        assertTrue(results.stream().allMatch(r -> r.trigger() == AgentTrigger.ENGINE_TICK && r.success()));
        verify(decisionService, times(2)).generateDecision(any(), any(), any(), anyBoolean());
    }

    // ==================== of the real-time behavioural decision system: the interrupt recovery hook after a STIMULUS trigger ====================

    /**
     * A STIMULUS real-time decision runs maybeResume in the same flow after the response action completes, with the three
     * states of the recovery decision, and the context carries the game second and the stimulus text; the pipeline steps
     * include resume.
     */
    @Test
    void stimulusTriggerRunsResumeAfterAction() {
        InterruptRecoveryService recovery = Mockito.mock(InterruptRecoveryService.class);
        ReflectionTestUtils.setField(runtime, "interruptRecoveryService", recovery);
        when(decisionService.generateDecision(any(), any(), any(), anyBoolean())).thenReturn(decision());
        DecisionContext ctx = DecisionContext.builder().projectId(100L).userId(1L)
                .gameSecond(36000L).stimulusText("粮仓失火").build();

        AgentResult result = runtime.trigger(AgentTrigger.STIMULUS, "npc:1", ctx);

        assertTrue(result.success());
        verify(recovery).maybeResume(100L, "npc:1", 36000L, "粮仓失火");
        assertTrue(result.steps().contains("resume"), "STIMULUS 决策循环含恢复步骤");
    }

    /**
     * A trigger that is not STIMULUS, whether periodic, manual or dialogue, runs no interrupt recovery, so maybeResume is
     * never called, which keeps behaviour continuous: recovery is judged only after the response action of the real-time
     * channel ends.
     */
    @Test
    void nonStimulusTriggerSkipsResume() {
        InterruptRecoveryService recovery = Mockito.mock(InterruptRecoveryService.class);
        ReflectionTestUtils.setField(runtime, "interruptRecoveryService", recovery);
        when(decisionService.generateDecision(any(), any(), any(), anyBoolean())).thenReturn(decision());

        runtime.trigger(AgentTrigger.ENGINE_TICK, "npc:1",
                DecisionContext.builder().projectId(100L).userId(1L).build());

        verify(recovery, never()).maybeResume(any(), any(), any(), any());
    }

    /**
     * Without the interrupt recovery service wired, its field being null, the STIMULUS decision runs as usual and the
 * recovery step is skipped, which restores the behaviour of.
     */
    @Test
    void stimulusTriggerWithoutResumeServiceSkips() {
        when(decisionService.generateDecision(any(), any(), any(), anyBoolean())).thenReturn(decision());
        DecisionContext ctx = DecisionContext.builder().projectId(100L).userId(1L)
                .gameSecond(36000L).stimulusText("粮仓失火").build();

        AgentResult result = runtime.trigger(AgentTrigger.STIMULUS, "npc:1", ctx);

        assertTrue(result.success());
        assertFalse(result.steps().contains("resume"), "未装配恢复服务 → 无恢复步骤");
    }

    // ====================.5 micro-layer wiring: the AI intensity tier of decision generation ====================

    /** Builds the tier gate from a mocked engine row and injects it into the runtime. */
    private AiIntensityGate gateOf(String level) {
        com.holzyn.actor.shared.port.world.WorldEngineConfigPort config =
                Mockito.mock(com.holzyn.actor.shared.port.world.WorldEngineConfigPort.class);
        when(config.intensityOf(100L)).thenReturn(level);
        AiIntensityGate gate = new AiIntensityGate(config);
        ReflectionTestUtils.setField(runtime, "aiIntensityGate", gate);
        return gate;
    }

    /**
     * The programmatic tier forces a procedural decision even with brainProfile=full, which is the AI tier, so AI thinking
     * is never called, while the procedural decision still produces a plan and executes it, so the world never freezes.
     */
    @Test
    void intensityProgrammaticForcesProgrammaticDecision() {
        gateOf("programmatic");
        when(decisionService.generateProgrammaticDecision(any())).thenReturn(decision());
        DecisionContext ctx = DecisionContext.builder().projectId(100L).userId(1L).build();

        AgentResult result = runtime.trigger(AgentTrigger.ENGINE_TICK, "npc:1", ctx);

        assertTrue(result.success());
        verify(decisionService, never()).generateDecision(any(), any(), any(), anyBoolean());
        verify(decisionService, Mockito.times(1)).generateProgrammaticDecision(any());
        verify(planRepository, Mockito.times(1)).save(any(ActorActionPlan.class));
        verify(actionAdjudicationPort, Mockito.times(1)).executeGated(anyLong());
    }

    /**
     * The max tier lets the AI through even when the budget window is exhausted, since a full AI tier always calls without
     * a budget, so thinking is still delegated to the AI afterwards.
     */
    @Test
    void intensityMaxGrantsAiDespiteBudgetExhausted() {
        gateOf("max");
        budgetGuard.beginTick(100L, 1);
        assertTrue(budgetGuard.tryConsume(100L), "先耗尽预算");
        assertEquals(0, budgetGuard.remaining(100L));
        when(decisionService.generateDecision(any(), any(), any(), anyBoolean())).thenReturn(decision());
        DecisionContext ctx = DecisionContext.builder().projectId(100L).userId(1L).build();

        AgentResult result = runtime.trigger(AgentTrigger.ENGINE_TICK, "npc:1", ctx);

        assertTrue(result.success());
        verify(decisionService, Mockito.times(1)).generateDecision(any(), any(), any(), anyBoolean());
    }

    /**
     * The full tier, which is the standard one, falls back to a procedural decision once the budget is exhausted, locking
 * the.5 regression that every tier other than max keeps the existing budget semantics.
     */
    @Test
    void intensityFullFallsBackProgrammaticWhenBudgetExhausted() {
        gateOf("full");
        budgetGuard.beginTick(100L, 1);
        assertTrue(budgetGuard.tryConsume(100L));
        when(decisionService.generateProgrammaticDecision(any())).thenReturn(decision());
        DecisionContext ctx = DecisionContext.builder().projectId(100L).userId(1L).build();

        AgentResult result = runtime.trigger(AgentTrigger.ENGINE_TICK, "npc:1", ctx);

        assertTrue(result.success());
        verify(decisionService, never()).generateDecision(any(), any(), any(), anyBoolean());
        verify(decisionService, Mockito.times(1)).generateProgrammaticDecision(any());
    }

    // ==================== The engine asynchronous batch thread flag ====================

    /**
     * The lifecycle of the thread flag: mark makes inBatchDispatch true and clear makes it false again. WorldEngine wraps
     * its tasks in try and finally and calls both as a pair, and because the flag is a ThreadLocal a pooled thread is not
     * polluted by reuse, so the contract only holds once the flag has been cleared.
     */
    @Test
    void batchDispatchFlagLifecycle() {
        assertFalse(AgentRuntime.inBatchDispatch(), "初始非批次线程");
        AgentRuntime.markBatchDispatch();
        assertTrue(AgentRuntime.inBatchDispatch(), "标记后进入批次语义");
        AgentRuntime.clearBatchDispatch();
        assertFalse(AgentRuntime.inBatchDispatch(), "清除后恢复普通语义");
    }

    /**
 * asynchronous batch semantics 1: a decision chain inside a batch thread does not enter the tick barrier, so both
     * register and complete are skipped, because batch tasks run across engine ticks and scans and registering them in
     * flight would make every tick wait out awaitQuiescence for nothing, up to 30 seconds each time. The control group is a
     * trigger on a non-batch thread, which still registers and completes as usual.
     */
    @Test
    void batchDispatchSkipsTickBarrierRegistration() {
        RecordingTickBarrier barrier = new RecordingTickBarrier();
        ReflectionTestUtils.setField(runtime, "tickBarrier", barrier);
        when(decisionService.generateDecision(any(), any(), any(), anyBoolean())).thenReturn(decision());
        DecisionContext ctx = DecisionContext.builder().projectId(100L).userId(1L).build();

        // A batch thread registers nothing.
        AgentRuntime.markBatchDispatch();
        try {
            runtime.trigger(AgentTrigger.ENGINE_TICK, "npc:1", ctx);
        } finally {
            AgentRuntime.clearBatchDispatch();
        }
        assertEquals(0, barrier.registers(), "批次线程决策不得登记 tick 屏障");

        // The control group on an ordinary thread registers and completes as usual.
        runtime.trigger(AgentTrigger.ENGINE_TICK, "npc:1", ctx);
        assertEquals(1, barrier.registers(), "普通线程决策照常登记 tick 屏障");
        assertEquals(1, barrier.completes(), "普通线程决策照常完成登记");
    }

    /**
 * asynchronous batch semantics 2: the budget of a decision chain inside a batch thread uses its own batch namespace
     * through tryConsumeBatch and is isolated from the engine tick window. With a batch window open it consumes the batch
     * budget, an exhausted batch budget falls back to a procedural decision, and a missing batch window, where a batch was
     * marked without a context, also falls back to procedural decisions instead of misusing the tick window.
     */
    @Test
    void batchDispatchConsumesBatchBudgetNotTickBudget() {
        budgetGuard.beginBatch(100L, 1);
        when(decisionService.generateDecision(any(), any(), any(), anyBoolean())).thenReturn(decision());
        DecisionContext ctx = DecisionContext.builder().projectId(100L).userId(1L).build();

        AgentRuntime.markBatchDispatch();
        try {
            AgentResult result = runtime.trigger(AgentTrigger.ENGINE_TICK, "npc:1", ctx);
            assertTrue(result.success());
            // The batch window consumption counter must be asserted before endBatch, which clears the in-memory state.
            assertEquals(1, budgetGuard.batchUsed(100L), "批次预算消费 1 次");
            assertEquals(-1, budgetGuard.budgetTotal(100L), "tick 窗口完全未被触碰（命名空间隔离）");
        } finally {
            AgentRuntime.clearBatchDispatch();
            budgetGuard.endBatch(100L);
        }
        verify(decisionService, times(1)).generateDecision(any(), any(), any(), anyBoolean());
    }

    /**
 * A further note on asynchronous batch semantics 2: an exhausted batch budget falls back to a procedural decision
     * without freezing and without misusing the budget of the tick window.
     */
    @Test
    void batchDispatchBudgetExhaustedFallsBackProgrammatic() {
        budgetGuard.beginBatch(100L, 0);
        when(decisionService.generateProgrammaticDecision(any())).thenReturn(decision());
        DecisionContext ctx = DecisionContext.builder().projectId(100L).userId(1L).build();

        AgentRuntime.markBatchDispatch();
        try {
            runtime.trigger(AgentTrigger.ENGINE_TICK, "npc:1", ctx);
        } finally {
            AgentRuntime.clearBatchDispatch();
            budgetGuard.endBatch(100L);
        }
        verify(decisionService, never()).generateDecision(any(), any(), any(), anyBoolean());
        verify(decisionService, times(1)).generateProgrammaticDecision(any());
        assertEquals(0, budgetGuard.batchUsed(100L), "预算 0 → 无批次预算消费");
    }

    /**
 * Another note on asynchronous batch semantics 2: when the batch window was never opened, the budget gate of a
     * decision chain inside the batch flag fails and the code falls back to a procedural decision, which is fail-safe,
     * because a missing batch context never falls back to the tick window and deducts from it wrongly.
     */
    @Test
    void batchDispatchWithoutBatchWindowFallsBackProgrammatic() {
        // The batch window is not opened, which is the abnormal case where a batch was marked without a window, as in a race
        // where the task submission failed.
        when(decisionService.generateProgrammaticDecision(any())).thenReturn(decision());
        DecisionContext ctx = DecisionContext.builder().projectId(100L).userId(1L).build();

        AgentRuntime.markBatchDispatch();
        try {
            runtime.trigger(AgentTrigger.ENGINE_TICK, "npc:1", ctx);
        } finally {
            AgentRuntime.clearBatchDispatch();
        }
        verify(decisionService, never()).generateDecision(any(), any(), any(), anyBoolean());
        verify(decisionService, times(1)).generateProgrammaticDecision(any());
        assertEquals(-1, budgetGuard.budgetTotal(100L), "tick 窗口未被误开/误扣");
    }

    /**
     * Acceptance item 3 of P0-02, retryability: when a retried decision, marked with ctx.retry()=true, succeeds, the
     * decision point is tagged AI_RETRY, so it stays traceable that this AI decision went through a retry. The ledger source
     * becomes AI_RETRY, which aggregates as AI, and action_json carries the tag with the plan JSON, so the action log,
     * memories, events and chronicle downstream are tagged from the same source.
     */
    @Test
    void engineTickRetryContextTagsDecisionAsAiRetry() {
        when(decisionService.generateDecision(any(), any(), any(), anyBoolean())).thenReturn(decision());
        DecisionLedgerService ledger = Mockito.mock(DecisionLedgerService.class);
        ReflectionTestUtils.setField(runtime, "decisionLedgerService", ledger);
        DecisionContext ctx = DecisionContext.builder()
                .projectId(100L).userId(1L).gameSecond(3600L).retry(true).build();

        AgentResult result = runtime.trigger(AgentTrigger.ENGINE_TICK, "npc:1", ctx);

        assertTrue(result.success());
        // The ledger records the source AI_RETRY and the originally scheduled game second, which places it back at the
        // historical position.
        verify(ledger, times(1)).record(eq(100L), eq(1L), eq("npc:1"), eq(3600L),
                eq(DecisionSource.AI_RETRY), eq("按日常习惯活动"), eq("engine_tick"));
        // The downstream pass-through: the action plan action_json carries _decisionSource=AI_RETRY, which is what
        // AgentActionService uses to fill the decision_source column of the action log, events and memories.
        ArgumentCaptor<ActorActionPlan> planCap = ArgumentCaptor.forClass(ActorActionPlan.class);
        verify(planRepository, atLeastOnce()).save(planCap.capture());
        assertTrue(planCap.getAllValues().stream()
                        .anyMatch(p -> p.getActionJson() != null && p.getActionJson().contains("\"AI_RETRY\"")),
                "action_json 应透传 _decisionSource=AI_RETRY，实际=" + planCap.getAllValues());
    }

    /**
     * The non-retry path is never tagged AI_RETRY: a regular ENGINE_TICK decision, with ctx.retry()=false, keeps the native
     * marker of the decision chain, and because the mock sets none here it counts as AI and is not upgraded to AI_RETRY.
     */
    @Test
    void engineTickWithoutRetryKeepsOriginalSource() {
        when(decisionService.generateDecision(any(), any(), any(), anyBoolean())).thenReturn(decision());
        DecisionLedgerService ledger = Mockito.mock(DecisionLedgerService.class);
        ReflectionTestUtils.setField(runtime, "decisionLedgerService", ledger);
        DecisionContext ctx = DecisionContext.builder()
                .projectId(100L).userId(1L).gameSecond(7200L).build();

        runtime.trigger(AgentTrigger.ENGINE_TICK, "npc:1", ctx);

        // The regular path is not upgraded to AI_RETRY: the product of the decision chain carries no tag, since the mock
        // returns a plain map, so a null source is passed and DecisionLedgerService.record treats it as AI, which keeps the
        // ledger complete because an untagged decision still produces a row.
        verify(ledger, times(1)).record(eq(100L), eq(1L), eq("npc:1"), eq(7200L),
                isNull(), eq("按日常习惯活动"), eq("engine_tick"));
    }

    /**
 * A barrier double that records register and complete, used to assert that an batch never enters the barrier.
     */
    private static final class RecordingTickBarrier extends TickBarrier {

        private final java.util.concurrent.atomic.AtomicInteger registers = new java.util.concurrent.atomic.AtomicInteger();
        private final java.util.concurrent.atomic.AtomicInteger completes = new java.util.concurrent.atomic.AtomicInteger();

        @Override
        public void register(Long projectId) {
            registers.incrementAndGet();
            super.register(projectId);
        }

        @Override
        public void complete(Long projectId) {
            completes.incrementAndGet();
            super.complete(projectId);
        }

        private int registers() {
            return registers.get();
        }

        private int completes() {
            return completes.get();
        }
    }
}
