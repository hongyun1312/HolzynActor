package com.holzyn.actor.domain.agent.runtime;

import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.domain.agent.action.service.AgentActionService;
import com.holzyn.actor.shared.port.platform.PromptScenePort;
import com.holzyn.actor.domain.npc.goal.entity.ActorActionPlan;
import com.holzyn.actor.domain.npc.goal.entity.ActorInterruptRecord;
import com.holzyn.actor.domain.npc.goal.repository.ActorActionPlanRepository;
import com.holzyn.actor.domain.npc.goal.repository.ActorInterruptRecordRepository;
import com.holzyn.actor.domain.npc.profile.entity.ActorCharacter;
import com.holzyn.actor.domain.npc.profile.repository.ActorCharacterRepository;
import com.holzyn.actor.domain.npc.profile.service.NpcTypeResolver;
import com.holzyn.actor.shared.port.UsageMeter;
import com.holzyn.actor.shared.dto.ai.AiChatResult;
import com.holzyn.actor.ai.spring.AiSpringChatGateway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for the interrupt and recovery service, of the real-time behavioural decision system, in the same package
 * domain/agent/runtime.
 *
 * It verifies the creation of interrupt records, which happens only when there is a current activity, never overwrites an
 * existing active record, replaces an expired one, ignores the crowd and respects the switch; the three-state execution of
 * the AI recovery decision, where resume returns to the original place and continues the original activity, adjust picks a
 * new task and abandon only marks the record discarded, and all three create a new plan and really execute it; the
 * deterministic fallback of the shared P0 to P3 framework, which resumes an unexpired record with a sensible task and
 * abandons an expired one or one without a task; and the static logic of fallbackResumeDecision, expired and
 * ResumeDecisionParse.
 *
 * The design reference is section 4.3 of the development path V1.0 for the real-time behavioural decision system, plus the
 * per-question user decisions of the carrier is the new table actor_interrupt_record, recovery means the AI
 * adjusts its task immediately after the response action, execution is three-state, the same stream and budget are used,
 * and the context is the basic one plus a light L3 persona.
 */
class InterruptRecoveryServiceTest {

    private ActorInterruptRecordRepository interruptRepository;
    private ActorCharacterRepository characterRepository;
    private ActorActionPlanRepository planRepository;
    private AgentActionService agentActionService;
    private BudgetGuard budgetGuard;
    private RealtimeDecisionProperties props;
    private AiSpringChatGateway aiChatGateway;
    private PromptScenePort promptService;
    private UsageMeter usageLogService;
    private IdentityPort currentUserProvider;
    private com.holzyn.actor.shared.port.agent.ActionAdjudicationPort actionAdjudicationPort;
    private InterruptRecoveryService service;

    /** A snapshot of the new plans that were persisted, used to verify the product of the three-state execution. */
    private final List<ActorActionPlan> savedPlans = new ArrayList<>();

    @BeforeEach
    void setUp() {
        interruptRepository = Mockito.mock(ActorInterruptRecordRepository.class);
        characterRepository = Mockito.mock(ActorCharacterRepository.class);
        planRepository = Mockito.mock(ActorActionPlanRepository.class);
        agentActionService = Mockito.mock(AgentActionService.class);
        budgetGuard = Mockito.mock(BudgetGuard.class);
        props = new RealtimeDecisionProperties();
        aiChatGateway = Mockito.mock(AiSpringChatGateway.class);
        promptService = Mockito.mock(PromptScenePort.class);
        usageLogService = Mockito.mock(UsageMeter.class);
        currentUserProvider = Mockito.mock(IdentityPort.class);

        // interrupt records, characters and plans are all read and written through contracts, with the real adapter
        // wrapping the original mock repositories, so the stubbing stays the same.
        service = new InterruptRecoveryService(
                new com.holzyn.actor.domain.npc.plugin.InterruptRecordPortAdapter(interruptRepository),
                com.holzyn.actor.testsupport.ViewFixtures.queryPort(characterRepository, null),
                com.holzyn.actor.testsupport.ViewFixtures.planCommandPort(planRepository),
                agentActionService, budgetGuard, props, aiChatGateway, promptService, usageLogService,
                currentUserProvider, new ObjectMapper());

        when(currentUserProvider.currentUserId()).thenReturn(1L);
        when(interruptRepository.findByProjectIdAndNpcRefAndStatusOrderByIdDesc(any(), any(), any()))
                .thenReturn(List.of());
        // The write side of the port returns the key, since openInterrupt and settleInterrupt both read the id back.
        when(interruptRepository.save(any(ActorInterruptRecord.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        // The AI budget passes by default, since tryConsume returns true.
        when(budgetGuard.tryConsume(any())).thenReturn(true);
        // The snapshot of the persisted plans. The generated id is assigned here because execution is keyed by plan id,
        // so an unsaved row could not be handed to the gate.
        AtomicLong planIds = new AtomicLong(1);
        Mockito.doAnswer(inv -> {
            ActorActionPlan saved = inv.getArgument(0);
            if (saved.getId() == null) {
                saved.setId(planIds.getAndIncrement());
            }
            savedPlans.add(saved);
            return saved;
        }).when(planRepository).save(any(ActorActionPlan.class));
        // Execution leaves through the adjudication gate, the single execution entry point, so that is the collaborator
        // to observe.
        actionAdjudicationPort = Mockito.mock(com.holzyn.actor.shared.port.agent.ActionAdjudicationPort.class);
        ReflectionTestUtils.setField(service, "actionAdjudicationService", actionAdjudicationPort);
        com.holzyn.actor.testsupport.PortStubs.fill(service);
    }

    private ActorCharacter newChar(Long id, String name, String activity, String location) {
        ActorCharacter ch = new ActorCharacter();
        ch.setId(id);
        ch.setProjectId(1L);
        ch.setName(name);
        ch.setCurrentActivity(activity);
        ch.setLocation(location);
        return ch;
    }

    /** The ordinary NPC fixture; under G1a and the single main table it must set type=common explicitly, because the
     *  entity default is special, and NpcTypeResolver decides whether a character is special by reading
     *  actor_profile.type. */
    private ActorCharacter commonChar(Long id, String name, String activity, String location) {
        ActorCharacter ch = newChar(id, name, activity, location);
        ch.setType("common");
        return ch;
    }

    private ActorInterruptRecord newRecord(Long id, String activity, String location,
                                           Long interruptedAt, Long expireAt, String status) {
        ActorInterruptRecord rec = new ActorInterruptRecord();
        rec.setId(id);
        rec.setProjectId(1L);
        rec.setNpcType("special");
        rec.setNpcRef("npc:1");
        rec.setInterruptedActivity(activity);
        rec.setInterruptedLocation(location);
        rec.setInterruptedAtGameSecond(interruptedAt);
        rec.setExpireAtGameSecond(expireAt);
        rec.setStatus(status);
        // The port settles by id through settleInterrupt, so without registering this row save cannot write back to this
        // entity.
        when(interruptRepository.findById(id)).thenReturn(Optional.of(rec));
        return rec;
    }

    /** Interrupt record entity to contract view; the static checks expired and fallbackResumeDecision take views. */
    private static com.holzyn.actor.shared.dto.character.InterruptRecordView viewOf(ActorInterruptRecord rec) {
        return new com.holzyn.actor.shared.dto.character.InterruptRecordView(rec.getId(), rec.getProjectId(),
                rec.getNpcType(), rec.getNpcRef(), rec.getPlanId(), rec.getInterruptedActivity(),
                rec.getInterruptedLocation(), rec.getInterruptedAtGameSecond(), rec.getExpireAtGameSecond(),
                rec.getStatus(), rec.getConsumedAtGameSecond());
    }

    /** Mocks the AI recovery decision, where aiChatGateway.chatCompletion returns JSON text. */
    private void mockAiResume(String json) {
        AiChatResult result = Mockito.mock(AiChatResult.class);
        when(result.content()).thenReturn(json);
        when(result.providerId()).thenReturn(1L);
        when(result.model()).thenReturn("mock-model");
        when(aiChatGateway.chatCompletion(any(), any(), any(), any())).thenReturn(result);
    }

    // ==================== Interrupt record creation ====================

    @Test
    void interrupt_createsRecordWhenCurrentActivityExists() {
        when(characterRepository.findById(1L)).thenReturn(Optional.of(newChar(1L, "甲", "在茶馆喝茶", "茶馆")));
        Long planId = service.interrupt(1L, "npc:1", 36000L);
        assertNull(planId, "无对应计划行 → planId null");
        Mockito.verify(interruptRepository).save(Mockito.argThat(rec ->
                "active".equals(rec.getStatus())
                        && "在茶馆喝茶".equals(rec.getInterruptedActivity())
                        && "茶馆".equals(rec.getInterruptedLocation())
                        && Long.valueOf(36000L).equals(rec.getInterruptedAtGameSecond())
                        && Long.valueOf(36000L + 3600L).equals(rec.getExpireAtGameSecond())
                        && "npc:1".equals(rec.getNpcRef())));
    }

    @Test
    void interrupt_skipsWhenNoCurrentActivity() {
        when(characterRepository.findById(1L)).thenReturn(Optional.of(newChar(1L, "甲", "", "茶馆")));
        Long planId = service.interrupt(1L, "npc:1", 36000L);
        assertNull(planId);
        verify(interruptRepository, never()).save(any(ActorInterruptRecord.class));
    }

    @Test
    void interrupt_skipsDeletedCharacter() {
        ActorCharacter ch = newChar(1L, "甲", "在茶馆喝茶", "茶馆");
        ch.setDeleted(1);
        when(characterRepository.findById(1L)).thenReturn(Optional.of(ch));
        Long planId = service.interrupt(1L, "npc:1", 36000L);
        assertNull(planId, "已删除角色不得再产生打断记录");
        verify(interruptRepository, never()).save(any(ActorInterruptRecord.class));
    }

    @Test
    void interrupt_skipsWhenActiveRecordExists() {
        when(characterRepository.findById(1L)).thenReturn(Optional.of(newChar(1L, "甲", "在茶馆喝茶", "茶馆")));
        ActorInterruptRecord existing = newRecord(9L, "在集市采购", "集市", 36000L, 39600L, "active");
        when(interruptRepository.findByProjectIdAndNpcRefAndStatusOrderByIdDesc(eq(1L), eq("npc:1"), eq("active")))
                .thenReturn(List.of(existing));
        Long planId = service.interrupt(1L, "npc:1", 37000L);
        assertNull(planId, "已有未过期 active 不覆盖（返回其 planId=null）");
        verify(interruptRepository, never()).save(any(ActorInterruptRecord.class));
    }

    @Test
    void interrupt_discardsExpiredActiveAndCreatesNew() {
        when(characterRepository.findById(1L)).thenReturn(Optional.of(newChar(1L, "甲", "在茶馆喝茶", "茶馆")));
        ActorInterruptRecord existing = newRecord(9L, "在集市采购", "集市", 10000L, 13600L, "active");
        when(interruptRepository.findByProjectIdAndNpcRefAndStatusOrderByIdDesc(eq(1L), eq("npc:1"), eq("active")))
                .thenReturn(List.of(existing));
        service.interrupt(1L, "npc:1", 20000L);
        // The old record is marked discarded and a new one is created.
        verify(interruptRepository).save(Mockito.argThat(rec -> rec.getId() != null
                && "discarded".equals(rec.getStatus())));
        verify(interruptRepository).save(Mockito.argThat(rec -> rec.getId() == null
                && "active".equals(rec.getStatus())
                && "在茶馆喝茶".equals(rec.getInterruptedActivity())));
    }

    @Test
    void interrupt_crowdIgnored() {
        when(characterRepository.findById(1L)).thenReturn(Optional.of(commonChar(1L, "甲", "劳作", "田间")));
        Long planId = service.interrupt(1L, "npc:1", 36000L);
        assertNull(planId, "人群不打断（走分层概率化）");
        verify(interruptRepository, never()).save(any(ActorInterruptRecord.class));
    }

    @Test
    void interrupt_disabledSkips() {
        props.setInterruptEnabled(false);
        when(characterRepository.findById(1L)).thenReturn(Optional.of(newChar(1L, "甲", "在茶馆喝茶", "茶馆")));
        Long planId = service.interrupt(1L, "npc:1", 36000L);
        assertNull(planId);
        verify(interruptRepository, never()).save(any(ActorInterruptRecord.class));
    }

    // ==================== Three-state execution of the AI recovery decision (maybeResume) ====================

    @Test
    void maybeResume_noActiveRecordNoop() {
        when(interruptRepository.findByProjectIdAndNpcRefAndStatusOrderByIdDesc(eq(1L), eq("npc:1"), eq("active")))
                .thenReturn(List.of());
        service.maybeResume(1L, "npc:1", 40000L, "粮仓失火");
        verify(aiChatGateway, never()).chatCompletion(any(), any(), any(), any());
        verify(planRepository, never()).save(any(ActorActionPlan.class));
    }

    @Test
    void maybeResume_aiResumeExecutesOriginalActivity() {
        ActorInterruptRecord rec = newRecord(9L, "在茶馆喝茶", "茶馆", 36000L, 39600L, "active");
        when(interruptRepository.findByProjectIdAndNpcRefAndStatusOrderByIdDesc(eq(1L), eq("npc:1"), eq("active")))
                .thenReturn(List.of(rec));
        when(characterRepository.findById(1L)).thenReturn(Optional.of(newChar(1L, "甲", "救火中", "粮仓")));
        mockAiResume("{\"decision\":\"resume\",\"action\":\"在茶馆喝茶\",\"target\":\"茶馆\",\"reason\":\"先把茶喝完\"}");

        service.maybeResume(1L, "npc:1", 38000L, "粮仓失火");

        // The record is marked restored.
        verify(interruptRepository).save(Mockito.argThat(r -> "restored".equals(r.getStatus())
                && Long.valueOf(38000L).equals(r.getConsumedAtGameSecond())));
        // Three-state execution creates a new plan that returns to the original place and continues the original activity,
        // and really executes it.
        assertEquals(1, savedPlans.size());
        ActorActionPlan plan = savedPlans.get(0);
        assertEquals("stimulus_resume", plan.getTriggerType());
        assertTrue(plan.getActionJson().contains("在茶馆喝茶"));
        assertTrue(plan.getActionJson().contains("茶馆"));
        verify(actionAdjudicationPort).executeGated(anyLong());
    }

    @Test
    void maybeResume_aiAdjustExecutesNewTask() {
        ActorInterruptRecord rec = newRecord(9L, "在茶馆喝茶", "茶馆", 36000L, 39600L, "active");
        when(interruptRepository.findByProjectIdAndNpcRefAndStatusOrderByIdDesc(eq(1L), eq("npc:1"), eq("active")))
                .thenReturn(List.of(rec));
        when(characterRepository.findById(1L)).thenReturn(Optional.of(newChar(1L, "甲", "救火中", "粮仓")));
        mockAiResume("{\"decision\":\"adjust\",\"action\":\"前往医馆帮忙包扎伤员\",\"target\":\"医馆\",\"reason\":\"救人要紧\"}");

        service.maybeResume(1L, "npc:1", 38000L, "粮仓失火");

        verify(interruptRepository).save(Mockito.argThat(r -> "adjusted".equals(r.getStatus())));
        assertEquals(1, savedPlans.size());
        ActorActionPlan plan = savedPlans.get(0);
        assertEquals("stimulus_resume", plan.getTriggerType());
        assertTrue(plan.getActionJson().contains("前往医馆帮忙包扎伤员"));
        assertTrue(plan.getActionJson().contains("医馆"));
        verify(actionAdjudicationPort).executeGated(anyLong());
    }

    @Test
    void maybeResume_aiAbandonMarksDiscardedNoPlan() {
        ActorInterruptRecord rec = newRecord(9L, "在茶馆喝茶", "茶馆", 36000L, 39600L, "active");
        when(interruptRepository.findByProjectIdAndNpcRefAndStatusOrderByIdDesc(eq(1L), eq("npc:1"), eq("active")))
                .thenReturn(List.of(rec));
        when(characterRepository.findById(1L)).thenReturn(Optional.of(newChar(1L, "甲", "救火中", "粮仓")));
        mockAiResume("{\"decision\":\"abandon\",\"reason\":\"茶凉了不喝了\"}");

        service.maybeResume(1L, "npc:1", 38000L, "粮仓失火");

        verify(interruptRepository).save(Mockito.argThat(r -> "discarded".equals(r.getStatus())));
        assertEquals(0, savedPlans.size(), "abandon 不产生新计划");
        verify(actionAdjudicationPort, never()).executeGated(anyLong());
    }

    @Test
    void maybeResume_aiUnavailableFallbackResumeWhenNotExpired() {
        ActorInterruptRecord rec = newRecord(9L, "在茶馆喝茶", "茶馆", 36000L, 39600L, "active");
        when(interruptRepository.findByProjectIdAndNpcRefAndStatusOrderByIdDesc(eq(1L), eq("npc:1"), eq("active")))
                .thenReturn(List.of(rec));
        when(characterRepository.findById(1L)).thenReturn(Optional.of(newChar(1L, "甲", "救火中", "粮仓")));
        // With the AI budget unavailable the shared framework takes over as the fallback.
        when(budgetGuard.tryConsume(any())).thenReturn(false);

        service.maybeResume(1L, "npc:1", 38000L, "粮仓失火");

        verify(interruptRepository).save(Mockito.argThat(r -> "restored".equals(r.getStatus())));
        assertEquals(1, savedPlans.size(), "共性框架兜底：未过期且任务合理 → resume");
        assertTrue(savedPlans.get(0).getActionJson().contains("在茶馆喝茶"));
    }

    @Test
    void maybeResume_aiUnavailableFallbackAbandonWhenExpired() {
        ActorInterruptRecord rec = newRecord(9L, "在茶馆喝茶", "茶馆", 10000L, 13600L, "active");
        when(interruptRepository.findByProjectIdAndNpcRefAndStatusOrderByIdDesc(eq(1L), eq("npc:1"), eq("active")))
                .thenReturn(List.of(rec));
        when(characterRepository.findById(1L)).thenReturn(Optional.of(newChar(1L, "甲", "救火中", "粮仓")));
        when(budgetGuard.tryConsume(any())).thenReturn(false);

        service.maybeResume(1L, "npc:1", 20000L, "粮仓失火");

        verify(interruptRepository).save(Mockito.argThat(r -> "discarded".equals(r.getStatus())));
        assertEquals(0, savedPlans.size(), "共性框架兜底：已过期 → abandon");
    }

    @Test
    void maybeResume_crowdIgnored() {
        service.maybeResume(1L, "npc:1", 38000L, "粮仓失火");
        verify(aiChatGateway, never()).chatCompletion(any(), any(), any(), any());
    }

    // ==================== Shared framework fallback (the static P0 to P3 logic) ====================

    @Test
    void fallbackResumeDecision_notExpiredResumes() {
        ActorInterruptRecord rec = newRecord(9L, "在茶馆喝茶", "茶馆", 36000L, 39600L, "active");
        ResumeDecisionParse.ResumeDecision d = InterruptRecoveryService.fallbackResumeDecision(viewOf(rec), 37000L);
        assertNotNull(d);
        assertEquals("resume", d.decision());
        assertEquals("在茶馆喝茶", d.action());
        assertEquals("茶馆", d.target());
    }

    @Test
    void fallbackResumeDecision_expiredAbandons() {
        ActorInterruptRecord rec = newRecord(9L, "在茶馆喝茶", "茶馆", 36000L, 39600L, "active");
        ResumeDecisionParse.ResumeDecision d = InterruptRecoveryService.fallbackResumeDecision(viewOf(rec), 39600L);
        assertEquals("abandon", d.decision(), "过期（now >= expireAt）→ abandon");
    }

    @Test
    void fallbackResumeDecision_blankActivityAbandons() {
        ActorInterruptRecord rec = newRecord(9L, "", "茶馆", 36000L, 39600L, "active");
        ResumeDecisionParse.ResumeDecision d = InterruptRecoveryService.fallbackResumeDecision(viewOf(rec), 37000L);
        assertEquals("abandon", d.decision());
    }

    @Test
    void expired_boundaryRules() {
        ActorInterruptRecord rec = newRecord(9L, "任务", "地点", 36000L, 39600L, "active");
        assertFalse(InterruptRecoveryService.expired(viewOf(rec), 39599L), "未到过期时刻");
        assertTrue(InterruptRecoveryService.expired(viewOf(rec), 39600L), "到达过期时刻即过期");
        assertFalse(InterruptRecoveryService.expired(null, 39600L), "空记录视为未过期");
        ActorInterruptRecord noExpire = newRecord(9L, "任务", "地点", 36000L, null, "active");
        assertFalse(InterruptRecoveryService.expired(viewOf(noExpire), 99999L), "无过期时刻视为未过期");
    }

    // ==================== The recovery decision parser (ResumeDecisionParse) ====================

    @Test
    void resumeDecisionParse_validDecisions() {
        ResumeDecisionParse.ResumeDecision r = ResumeDecisionParse.parse(
                "{\"decision\":\"resume\",\"action\":\"在茶馆喝茶\",\"target\":\"茶馆\",\"reason\":\"继续\"}");
        assertNotNull(r);
        assertEquals("resume", r.decision());
        assertEquals("茶馆", r.target());
        ResumeDecisionParse.ResumeDecision a = ResumeDecisionParse.parse(
                "{\"decision\":\"ADJUST\",\"action\":\"去医馆\",\"target\":\"医馆\"}");
        assertEquals("adjust", a.decision(), "大小写归一化");
        ResumeDecisionParse.ResumeDecision b = ResumeDecisionParse.parse(
                "{\"decision\":\"abandon\",\"reason\":\"算了\"}");
        assertEquals("abandon", b.decision());
    }

    @Test
    void resumeDecisionParse_invalidReturnsNull() {
        assertNull(ResumeDecisionParse.parse(null));
        assertNull(ResumeDecisionParse.parse("不是 JSON"));
        assertNull(ResumeDecisionParse.parse("{\"decision\":\"maybe\",\"action\":\"x\"}"), "非法三态 → null");
        assertNull(ResumeDecisionParse.parse("{\"action\":\"x\"}"), "缺 decision → null");
    }

    // ==================== The pre-interrupt AI probe (probeInterrupt) ====================

    @Test
    void probeInterrupt_aiSaysInterruptReturnsTrue() {
        when(characterRepository.findById(1L)).thenReturn(Optional.of(newChar(1L, "甲", "在茶馆喝茶", "茶馆")));
        mockAiResume("{\"interrupt\":true,\"reason\":\"火情要紧\"}");
        assertEquals(Boolean.TRUE, service.probeInterrupt(1L, "npc:1", 36000L, "粮仓失火", "我是甲，稳重"));
        verify(promptService).interruptProbe(eq(1L), eq(1L), eq("我是甲，稳重"), eq("在茶馆喝茶"), eq("粮仓失火"));
    }

    @Test
    void probeInterrupt_aiSaysContinueReturnsFalse() {
        when(characterRepository.findById(1L)).thenReturn(Optional.of(newChar(1L, "甲", "在茶馆喝茶", "茶馆")));
        mockAiResume("{\"interrupt\":false,\"reason\":\"与我无关\"}");
        assertEquals(Boolean.FALSE, service.probeInterrupt(1L, "npc:1", 36000L, "集市闲谈", null));
    }

    @Test
    void probeInterrupt_budgetUnavailableReturnsNull() {
        when(characterRepository.findById(1L)).thenReturn(Optional.of(newChar(1L, "甲", "在茶馆喝茶", "茶馆")));
        when(budgetGuard.tryConsume(any())).thenReturn(false);
        assertNull(service.probeInterrupt(1L, "npc:1", 36000L, "粮仓失火", null),
                "预算门控：tryConsume false → null（上层兜底默认打断）");
        verify(aiChatGateway, never()).chatCompletion(any(), any(), any(), any());
    }

    @Test
    void probeInterrupt_parseFailureReturnsNull() {
        when(characterRepository.findById(1L)).thenReturn(Optional.of(newChar(1L, "甲", "在茶馆喝茶", "茶馆")));
        mockAiResume("{\"interrupt\":\"maybe\"}"); // A non-boolean value parses to null.
        assertNull(service.probeInterrupt(1L, "npc:1", 36000L, "粮仓失火", null));
    }

    @Test
    void probeInterrupt_aiThrowReturnsNull() {
        when(characterRepository.findById(1L)).thenReturn(Optional.of(newChar(1L, "甲", "在茶馆喝茶", "茶馆")));
        when(aiChatGateway.chatCompletion(any(), any(), any(), any()))
                .thenThrow(new RuntimeException("AI 宕机"));
        assertNull(service.probeInterrupt(1L, "npc:1", 36000L, "粮仓失火", null));
    }

    @Test
    void probeInterrupt_crowdOrDisabledReturnsNull() {
        when(characterRepository.findById(1L)).thenReturn(Optional.of(commonChar(1L, "甲", "劳作", "田间")));
        assertNull(service.probeInterrupt(1L, "npc:1", 36000L, "粮仓失火", null), "人群不探针");
        props.setInterruptProbeEnabled(false);
        assertNull(service.probeInterrupt(1L, "npc:1", 36000L, "粮仓失火", null), "开关关闭不探针");
        verify(aiChatGateway, never()).chatCompletion(any(), any(), any(), any());
    }

    @Test
    void interruptProbeParse_toleratesMarkdownAndNull() {
        assertTrue(InterruptProbeParse.parse("```json\n{\"interrupt\":true,\"reason\":\"救人\"}\n```").interrupt(),
                "Markdown 代码块容错");
        assertFalse(InterruptProbeParse.parse("{\"interrupt\":false}").interrupt(), "缺 reason 也可解析");
        assertNull(InterruptProbeParse.parse(null));
        assertNull(InterruptProbeParse.parse("不是 JSON"));
        assertNull(InterruptProbeParse.parse("{\"interrupt\":\"maybe\"}"), "非布尔 → null");
        assertNull(InterruptProbeParse.parse("{\"reason\":\"缺 interrupt\"}"), "缺 interrupt → null");
    }
}
