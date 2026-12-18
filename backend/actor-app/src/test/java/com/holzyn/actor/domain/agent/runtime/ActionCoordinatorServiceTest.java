package com.holzyn.actor.domain.agent.runtime;

import com.holzyn.actor.shared.dto.ai.AiChatResult;
import com.holzyn.actor.ai.spring.AiSpringChatGateway;
import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.domain.agent.runtime.entity.ActorResourceOccupancy;
import com.holzyn.actor.domain.agent.runtime.repository.ActorConflictRecordRepository;
import com.holzyn.actor.domain.agent.runtime.repository.ActorResourceOccupancyRepository;
import com.holzyn.actor.domain.npc.goal.entity.ActorActionPlan;
import com.holzyn.actor.domain.npc.goal.repository.ActorActionPlanRepository;
import com.holzyn.actor.domain.npc.profile.entity.ActorCharacter;
import com.holzyn.actor.domain.npc.profile.repository.ActorCharacterRepository;
import com.holzyn.actor.shared.port.PromptCatalog;
import com.holzyn.actor.shared.port.UsageMeter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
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
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for the intent conflict detection and negotiation service, from P1-3 of O2 decision and coordination, in the
 * same package domain/agent/runtime.
 *
 * It verifies the three conflict checks, covering resource occupancy, an in-progress plan holding the target and a target
 * character being busy; the priority ordering where the higher one takes over; negotiation through an AI kept inside the
 * budget, with a deterministic wait as the fallback on failure; the deterministic fallback itself, with waiting,
 * waitMinutes and a re-entry marker; the registration of occupancy when there is no conflict; and the skip when the
 * configuration is off.
 *
 * The design reference is section 7.2 P1-3 of the current-state optimisation track, following the user decision to mix the
 * existing checks with resource registration.
 */
class ActionCoordinatorServiceTest {

    private ActorResourceOccupancyRepository occupancyRepository;
    private ActorConflictRecordRepository conflictRepository;
    private ActorActionPlanRepository planRepository;
    private ActorCharacterRepository characterRepository;
    private AiSpringChatGateway aiChatGateway;
    private PromptCatalog promptTemplateService;
    private BudgetGuard budgetGuard;
    private RealtimeDecisionProperties props;
    private ActionCoordinatorService service;
    private UsageMeter usageLogService;
    private IdentityPort currentUserProvider;
    private final ObjectMapper mapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        occupancyRepository = Mockito.mock(ActorResourceOccupancyRepository.class);
        conflictRepository = Mockito.mock(ActorConflictRecordRepository.class);
        planRepository = Mockito.mock(ActorActionPlanRepository.class);
        characterRepository = Mockito.mock(ActorCharacterRepository.class);
        aiChatGateway = Mockito.mock(AiSpringChatGateway.class);
        promptTemplateService = Mockito.mock(PromptCatalog.class);
        usageLogService = Mockito.mock(UsageMeter.class);
        budgetGuard = Mockito.mock(BudgetGuard.class);
        currentUserProvider = Mockito.mock(IdentityPort.class);
        props = new RealtimeDecisionProperties();
        service = newService(null);
        when(currentUserProvider.currentUserId()).thenReturn(1L);
    }

    /** Rebuilds the service, since the redirect of D1 item 2 needs the location port; because it is constructor injected the service is rebuilt rather than mutated through reflection. */
    private ActionCoordinatorService newService(com.holzyn.actor.shared.port.world.LocationQueryPort locationPort) {
        return new ActionCoordinatorService(occupancyRepository, conflictRepository,
                com.holzyn.actor.testsupport.ViewFixtures.planPort(planRepository),
                com.holzyn.actor.testsupport.ViewFixtures.queryPort(characterRepository, null),
                props, aiChatGateway, promptTemplateService, usageLogService,
                budgetGuard, currentUserProvider, mapper, locationPort);
    }

    // ==================== Construction helpers ====================

    private ObjectNode decision(String action, String target, int urgency) {
        ObjectNode node = mapper.createObjectNode();
        node.put("type", "trade");
        node.put("action", action);
        node.put("target", target);
        node.put("reason", "理由");
        node.put("urgency", urgency);
        node.put("duration", 30);
        return node;
    }

    private ActorCharacter character(long id, String name, int importance, String activity) {
        ActorCharacter ch = new ActorCharacter();
        ch.setId(id);
        ch.setName(name);
        ch.setImportance(importance);
        ch.setCurrentActivity(activity);
        ch.setProjectId(100L);
        return ch;
    }

    private ActorResourceOccupancy occupancy(String ref, String name, String key, long until) {
        ActorResourceOccupancy occ = new ActorResourceOccupancy();
        occ.setId(1L);
        occ.setProjectId(100L);
        occ.setResourceKey(key);
        occ.setResourceName(key);
        occ.setNpcRef(ref);
        occ.setNpcName(name);
        occ.setUntilGameSecond(until);
        occ.setStatus("active");
        return occ;
    }

    private void noOccupancy() {
        when(occupancyRepository.findByProjectIdAndResourceKeyAndStatusOrderByIdDesc(anyLong(), anyString(), anyString()))
                .thenReturn(List.of());
        when(occupancyRepository.findByProjectIdAndNpcRefAndStatusOrderByIdDesc(anyLong(), anyString(), anyString()))
                .thenReturn(List.of());
    }

    // ==================== No conflict: register occupancy and let the action through unchanged ====================

    /** With no conflict and a location-like target the occupancy is registered and the decision is not adjusted. */
    @Test
    void noConflictRegistersOccupancy() {
        noOccupancy();
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(100L, 0)).thenReturn(List.of());
        when(characterRepository.findById(3L)).thenReturn(java.util.Optional.of(character(3L, "沈砚秋", 4, null)));

        var adj = service.resolveConflict(100L, "special:3", "沈砚秋",
                decision("去集市摊位买药", "集市摊位", 4), 1000L, false);

        assertFalse(adj.changed());
        verify(occupancyRepository).save(any());
    }

    /** Without a clear target nothing is checked and nothing is registered. */
    @Test
    void blankTargetUnchanged() {
        noOccupancy();
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(100L, 0)).thenReturn(List.of());
        var adj = service.resolveConflict(100L, "special:3", "沈砚秋",
                decision("原地休息", "", 2), 1000L, false);
        assertFalse(adj.changed());
        verify(occupancyRepository, never()).save(any());
    }

    /** An already coordinated decision, with _coordinated=true, is not checked a second time, which prevents recursion. */
    @Test
    void coordinatedMarkerSkipsDetection() {
        ObjectNode node = decision("见摊位有人用，稍候再去", "集市摊位", 2);
        node.put(ActionCoordinatorService.COORDINATED_MARKER, true);
        var adj = service.resolveConflict(100L, "special:3", "沈砚秋", node, 1000L, false);
        assertFalse(adj.changed());
        verify(occupancyRepository, never()).save(any());
    }

    // ==================== The three conflict checks ====================

    /** A resource occupancy conflict with the lower priority on our side falls back to a deterministic wait, carrying waitMinutes and the re-entry marker. */
    @Test
    void resourceConflictFallsBackToWait() {
        // A capacity of 1 restores the old exclusive-target rule, where one occupant is enough to conflict; this case
        // covers the yielding branch after the conflict.
        props.getCoordination().setSharedLocationCapacity(1);
        when(occupancyRepository.findByProjectIdAndResourceKeyAndStatusOrderByIdDesc(100L, "集市摊位", "active"))
                .thenReturn(List.of(occupancy("special:5", "陆沉舟", "集市摊位", 9000L)));
        when(occupancyRepository.findByProjectIdAndNpcRefAndStatusOrderByIdDesc(anyLong(), anyString(), anyString()))
                .thenReturn(List.of());
        // The opponent Lu Chenzhou scores 5 times 3, which is 15, while our side, Shen Yanqiu, scores 4 times 1 for
        // urgency 1, which is 4, so our side is lower and waits.
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(100L, 0)).thenReturn(List.of());
        when(characterRepository.findById(3L)).thenReturn(java.util.Optional.of(character(3L, "沈砚秋", 4, null)));
        when(characterRepository.findById(5L)).thenReturn(java.util.Optional.of(character(5L, "陆沉舟", 5, null)));

        var adj = service.resolveConflict(100L, "special:3", "沈砚秋",
                decision("去集市摊位买药", "集市摊位", 1), 1000L, false);

        assertTrue(adj.changed());
        assertNotNull(adj.decision());
        assertEquals("rest", adj.decision().get("type"));
        assertTrue(String.valueOf(adj.decision().get("action")).contains("稍候"));
        assertTrue(adj.decision().containsKey("waitMinutes"));
        assertTrue(Boolean.TRUE.equals(adj.decision().get(ActionCoordinatorService.COORDINATED_MARKER)));
        // The conflict record is persisted.
        verify(conflictRepository).save(any());
    }

    /** A resource occupancy conflict with the higher priority on our side takes over, releasing the other occupancy and registering our own, and the decision is not adjusted. */
    @Test
    void resourceConflictTakeoverWhenHigherPriority() {
        props.getCoordination().setSharedLocationCapacity(1);
        ActorResourceOccupancy occ = occupancy("special:5", "陆沉舟", "集市摊位", 9000L);
        occ.setId(7L);
        when(occupancyRepository.findByProjectIdAndResourceKeyAndStatusOrderByIdDesc(100L, "集市摊位", "active"))
                .thenReturn(List.of(occ));
        when(occupancyRepository.findByProjectIdAndNpcRefAndStatusOrderByIdDesc(anyLong(), anyString(), anyString()))
                .thenReturn(List.of());
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(100L, 0)).thenReturn(List.of());
        when(characterRepository.findById(3L)).thenReturn(java.util.Optional.of(character(3L, "沈砚秋", 4, null)));
        when(characterRepository.findById(5L)).thenReturn(java.util.Optional.of(character(5L, "陆沉舟", 5, null)));

        var adj = service.resolveConflict(100L, "special:3", "沈砚秋",
                decision("去集市摊位买药", "集市摊位", 5), 1000L, false);

        assertFalse(adj.changed());
        // The other occupancy is released and our own is registered.
        assertEquals("released", occ.getStatus());
        verify(occupancyRepository, Mockito.atLeastOnce()).save(any());
        verify(conflictRepository).save(any());
    }

    /** The existing check: an in-progress plan of another NPC targeting the same location is a conflict. */
    @Test
    void planOccupancyDetected() {
        props.getCoordination().setSharedLocationCapacity(1);
        noOccupancy();
        ActorCharacter other = character(5L, "陆沉舟", 5, null);
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(100L, 0)).thenReturn(List.of(other));
        ActorActionPlan plan = new ActorActionPlan();
        plan.setId(11L);
        plan.setCharacterId(5L);
        plan.setStatus("executing");
        plan.setActionJson("{\"type\":\"trade\",\"action\":\"摆摊卖货\",\"target\":\"集市摊位\",\"urgency\":3}");
        when(planRepository.findByCharacterIdAndStatusInOrderByIdDesc(5L, List.of("planned", "executing")))
                .thenReturn(List.of(plan));
        when(characterRepository.findById(3L)).thenReturn(java.util.Optional.of(character(3L, "沈砚秋", 4, null)));
        when(characterRepository.findById(5L)).thenReturn(java.util.Optional.of(character(5L, "陆沉舟", 5, null)));

        var adj = service.resolveConflict(100L, "special:3", "沈砚秋",
                decision("去集市摊位买药", "集市摊位", 1), 1000L, false);

        assertTrue(adj.changed()); // Our side scores 4 times 1, which is 4, below the 15 of the other side, so we wait.
    }

    /** The existing check: the target character is busy, meaning the target matches a character name that has a current activity, so it is a conflict. */
    @Test
    void targetCharacterBusyDetected() {
        noOccupancy();
        ActorCharacter busy = character(7L, "温叙", 4, "正在给病人诊脉");
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(100L, 0)).thenReturn(List.of(busy));
        when(characterRepository.findById(3L)).thenReturn(java.util.Optional.of(character(3L, "沈砚秋", 4, null)));
        when(characterRepository.findById(7L)).thenReturn(java.util.Optional.of(busy));

        var adj = service.resolveConflict(100L, "special:3", "沈砚秋",
                decision("去医馆找温叙请教药方", "温叙", 2), 1000L, false);

        assertTrue(adj.changed());
    }

    // ==================== Shared location capacity (coordination.shared-location-capacity) ====================

    /** With the default capacity of 3, two people already at the location count as coexisting, so no conflict is judged and no conflict record is written. */
    @Test
    void sharedCapacityAllowsCoexistingOccupants() {
        when(occupancyRepository.findByProjectIdAndResourceKeyAndStatusOrderByIdDesc(100L, "集市摊位", "active"))
                .thenReturn(List.of(
                        occupancy("special:5", "陆沉舟", "集市摊位", 9000L),
                        occupancy("special:9", "阿苔", "集市摊位", 9000L)));
        when(occupancyRepository.findByProjectIdAndNpcRefAndStatusOrderByIdDesc(anyLong(), anyString(), anyString()))
                .thenReturn(List.of());
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(100L, 0)).thenReturn(List.of());
        when(characterRepository.findById(3L)).thenReturn(java.util.Optional.of(character(3L, "沈砚秋", 4, null)));

        var adj = service.resolveConflict(100L, "special:3", "沈砚秋",
                decision("去集市摊位买药", "集市摊位", 1), 1000L, false);

        assertFalse(adj.changed(), "两人在场未超容量 3，不该让位");
        verify(conflictRepository, never()).save(any());
        verify(occupancyRepository, Mockito.atLeastOnce()).save(any());
    }

    /** A conflict is judged only once the capacity of 3 is full, and a capacity of 1 degrades to the old exclusive rule. */
    @Test
    void sharedCapacityConflictsOnlyWhenFull() {
        when(occupancyRepository.findByProjectIdAndResourceKeyAndStatusOrderByIdDesc(100L, "集市摊位", "active"))
                .thenReturn(List.of(
                        occupancy("special:5", "陆沉舟", "集市摊位", 9000L),
                        occupancy("special:9", "阿苔", "集市摊位", 9000L),
                        occupancy("special:11", "白砚", "集市摊位", 9000L)));
        when(occupancyRepository.findByProjectIdAndNpcRefAndStatusOrderByIdDesc(anyLong(), anyString(), anyString()))
                .thenReturn(List.of());
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(100L, 0)).thenReturn(List.of());
        when(characterRepository.findById(3L)).thenReturn(java.util.Optional.of(character(3L, "沈砚秋", 4, null)));
        when(characterRepository.findById(5L)).thenReturn(java.util.Optional.of(character(5L, "陆沉舟", 5, null)));

        var adj = service.resolveConflict(100L, "special:3", "沈砚秋",
                decision("去集市摊位买药", "集市摊位", 1), 1000L, false);

        assertTrue(adj.changed(), "第三人已占满容量 3，第四人应让位");
        verify(conflictRepository, Mockito.atLeastOnce()).save(any());
    }

    // ==================== AI negotiation within the budget ====================

    /** With negotiation enabled, the budget passing and the AI answering wait, the adjusted decision carries waitMinutes, while a failure falls back to the deterministic wait. */
    @Test
    void negotiateAiWait() {
        props.getCoordination().setSharedLocationCapacity(1);
        when(occupancyRepository.findByProjectIdAndResourceKeyAndStatusOrderByIdDesc(100L, "集市摊位", "active"))
                .thenReturn(List.of(occupancy("special:5", "陆沉舟", "集市摊位", 9000L)));
        when(occupancyRepository.findByProjectIdAndNpcRefAndStatusOrderByIdDesc(anyLong(), anyString(), anyString()))
                .thenReturn(List.of());
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(100L, 0)).thenReturn(List.of());
        when(characterRepository.findById(3L)).thenReturn(java.util.Optional.of(character(3L, "沈砚秋", 4, null)));
        when(characterRepository.findById(5L)).thenReturn(java.util.Optional.of(character(5L, "陆沉舟", 5, null)));
        when(budgetGuard.tryConsume(100L)).thenReturn(true);
        when(promptTemplateService.render(anyLong(), anyLong(), anyString(), any())).thenReturn("协商提示");
        when(aiChatGateway.chatCompletion(anyLong(), anyLong(), any(), any())).thenReturn(
                new AiChatResult("{\"decision\":\"wait\",\"action\":\"在摊位附近稍候片刻\",\"target\":\"集市摊位\",\"reason\":\"对方先用\"}",
                        "qwen", 100, 50, 150, 0, 0, 0L));

        var adj = service.resolveConflict(100L, "special:3", "沈砚秋",
                decision("去集市摊位买药", "集市摊位", 1), 1000L, true);

        assertTrue(adj.changed());
        assertEquals("rest", adj.decision().get("type"));
        assertTrue(adj.decision().containsKey("waitMinutes"));
        verify(aiChatGateway).chatCompletion(anyLong(), anyLong(), any(), any());
    }

    /** A failed negotiation AI or illegal output falls back to the deterministic wait without throwing. */
    @Test
    void negotiateFailureFallsBackToDeterministic() {
        props.getCoordination().setSharedLocationCapacity(1);
        when(occupancyRepository.findByProjectIdAndResourceKeyAndStatusOrderByIdDesc(100L, "集市摊位", "active"))
                .thenReturn(List.of(occupancy("special:5", "陆沉舟", "集市摊位", 9000L)));
        when(occupancyRepository.findByProjectIdAndNpcRefAndStatusOrderByIdDesc(anyLong(), anyString(), anyString()))
                .thenReturn(List.of());
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(100L, 0)).thenReturn(List.of());
        when(characterRepository.findById(3L)).thenReturn(java.util.Optional.of(character(3L, "沈砚秋", 4, null)));
        when(characterRepository.findById(5L)).thenReturn(java.util.Optional.of(character(5L, "陆沉舟", 5, null)));
        when(budgetGuard.tryConsume(100L)).thenReturn(true);
        when(promptTemplateService.render(anyLong(), anyLong(), anyString(), any())).thenReturn("提示");
        when(aiChatGateway.chatCompletion(anyLong(), anyLong(), any(), any())).thenThrow(new RuntimeException("AI 挂了"));

        var adj = service.resolveConflict(100L, "special:3", "沈砚秋",
                decision("去集市摊位买药", "集市摊位", 1), 1000L, true);

        assertTrue(adj.changed());
        // The reason states only what happened, that the location is occupied, and never that this is a fallback branch,
        // per D-05.
        String reason = String.valueOf(adj.decision().get("reason"));
        assertTrue(reason.contains("被占") || reason.contains("用着"), "理由应说明地点被占: " + reason);
        assertFalse(reason.contains("确定性兜底"), "理由不得含实现层标记: " + reason);
    }

    // ==================== Configuration gates ====================

    /** With the master conflict check off nothing is checked or registered and no conflict record is written. */
    @Test
    void disabledSkipsAll() {
        props.getCoordination().setConflictDetectEnabled(false);
        noOccupancy();
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(100L, 0)).thenReturn(List.of());
        var adj = service.resolveConflict(100L, "special:3", "沈砚秋",
                decision("去集市摊位买药", "集市摊位", 4), 1000L, false);
        assertFalse(adj.changed());
        verify(occupancyRepository, never()).save(any());
        verify(conflictRepository, never()).save(any());
    }

    /** With resource registration off nothing is registered even without a conflict, and only the check runs. */
    @Test
    void occupancyDisabledStillDetects() {
        props.getCoordination().setOccupancyEnabled(false);
        noOccupancy();
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(100L, 0)).thenReturn(List.of());
        var adj = service.resolveConflict(100L, "special:3", "沈砚秋",
                decision("去集市摊位买药", "集市摊位", 4), 1000L, false);
        assertFalse(adj.changed());
        verify(occupancyRepository, never()).save(any());
    }

    // ==================== Resource key normalisation (static) ====================

    @Test
    void resourceKeyNormalizes() {
        assertEquals("集市摊位", ActionCoordinatorService.resourceKey(" 集市摊位 "));
        assertEquals("market", ActionCoordinatorService.resourceKey("MARKET"));
    }

    /** The containment rule for same-place checks: the rice shop and its doorway count as the same place, while the bare word rice does not. */
    @Test
    void samePlaceMatchesContainmentOnlyForRealNames() {
        assertTrue(ActionCoordinatorService.samePlace("米行", "米行门口"));
        assertTrue(ActionCoordinatorService.samePlace("半月港", "半月港"));
        assertFalse(ActionCoordinatorService.samePlace("米", "米行门口"), "单字不参与包含判定");
        assertFalse(ActionCoordinatorService.samePlace(null, "米行门口"));
    }

    // ==================== A1: redirect is preferred to waiting in place when yielding ====================

    /**
     * With an alternative location available the fallback becomes a redirect: the type is move, the target becomes the
     * alternative, the wording carries no request to wait a moment, and the conflict handling is recorded as
     * fallback_redirect. This is the behavioural answer to D1 item 2, where a whole settlement does the same thing on one
     * screen.
     */
    @Test
    void fallbackRedirectsToAlternativeLocation() {
        props.getCoordination().setSharedLocationCapacity(1);
        when(occupancyRepository.findByProjectIdAndResourceKeyAndStatusOrderByIdDesc(100L, "集市摊位", "active"))
                .thenReturn(List.of(occupancy("special:5", "陆沉舟", "集市摊位", 9000L)));
        when(occupancyRepository.findByProjectIdAndNpcRefAndStatusOrderByIdDesc(anyLong(), anyString(), anyString()))
                .thenReturn(List.of());
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(100L, 0)).thenReturn(List.of());
        when(characterRepository.findById(3L)).thenReturn(java.util.Optional.of(character(3L, "沈砚秋", 4, null)));
        when(characterRepository.findById(5L)).thenReturn(java.util.Optional.of(character(5L, "陆沉舟", 5, null)));
        service = newService(locationPort(List.of(
                location("集市摊位", "集市"), location("河埠头", "码头"))));

        var adj = service.resolveConflict(100L, "special:3", "沈砚秋",
                decision("去集市摊位买药", "集市摊位", 1), 1000L, false);

        assertTrue(adj.changed());
        assertEquals("move", adj.decision().get("type"), "改道是移动，不是休息");
        assertEquals("河埠头", adj.decision().get("target"));
        String action = String.valueOf(adj.decision().get("action"));
        assertTrue(action.contains("那边正忙"), "改道要说明为什么换地方：" + action);
        assertFalse(action.contains("稍候片刻"), "改道不是等待，不能落等待模板句：" + action);
        org.mockito.ArgumentCaptor<com.holzyn.actor.domain.agent.runtime.entity.ActorConflictRecord> cap =
                org.mockito.ArgumentCaptor.forClass(
                        com.holzyn.actor.domain.agent.runtime.entity.ActorConflictRecord.class);
        verify(conflictRepository).save(cap.capture());
        assertEquals("fallback_redirect", cap.getValue().getResolution());
    }

    /** Without an alternative, because the location table is empty or holds only the target itself, the decision falls back to waiting in place, since a redirect is used when available and is never a new failure point. */
    @Test
    void fallbackWaitsWhenNoAlternativeLocation() {
        props.getCoordination().setSharedLocationCapacity(1);
        when(occupancyRepository.findByProjectIdAndResourceKeyAndStatusOrderByIdDesc(100L, "集市摊位", "active"))
                .thenReturn(List.of(occupancy("special:5", "陆沉舟", "集市摊位", 9000L)));
        when(occupancyRepository.findByProjectIdAndNpcRefAndStatusOrderByIdDesc(anyLong(), anyString(), anyString()))
                .thenReturn(List.of());
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(100L, 0)).thenReturn(List.of());
        when(characterRepository.findById(3L)).thenReturn(java.util.Optional.of(character(3L, "沈砚秋", 4, null)));
        when(characterRepository.findById(5L)).thenReturn(java.util.Optional.of(character(5L, "陆沉舟", 5, null)));
        service = newService(locationPort(List.of(location("集市摊位", "集市"))));

        var adj = service.resolveConflict(100L, "special:3", "沈砚秋",
                decision("去集市摊位买药", "集市摊位", 1), 1000L, false);

        assertTrue(adj.changed());
        assertEquals("rest", adj.decision().get("type"));
        assertTrue(String.valueOf(adj.decision().get("action")).contains("沈砚秋"),
                "有名字时要带人称，避免全项目共用「我在…」");
        assertTrue(adj.decision().containsKey("waitMinutes"));
    }

    /** When the character name is missing the wait sentence does not use the first person, because the historical implementation did and a dozen characters ended up with the same sentence word for word. */
    @Test
    void waitActionOmitsPronounWhenNameMissing() {
        props.getCoordination().setSharedLocationCapacity(1);
        when(occupancyRepository.findByProjectIdAndResourceKeyAndStatusOrderByIdDesc(100L, "集市摊位", "active"))
                .thenReturn(List.of(occupancy("special:5", "陆沉舟", "集市摊位", 9000L)));
        when(occupancyRepository.findByProjectIdAndNpcRefAndStatusOrderByIdDesc(anyLong(), anyString(), anyString()))
                .thenReturn(List.of());
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(100L, 0)).thenReturn(List.of());
        when(characterRepository.findById(3L)).thenReturn(java.util.Optional.of(character(3L, "沈砚秋", 4, null)));
        when(characterRepository.findById(5L)).thenReturn(java.util.Optional.of(character(5L, "陆沉舟", 5, null)));

        var adj = service.resolveConflict(100L, "special:3", null,
                decision("去集市摊位买药", "集市摊位", 1), 1000L, false);

        String action = String.valueOf(adj.decision().get("action"));
        assertFalse(action.startsWith("我"), "无名字时不写第一人称：" + action);
        assertTrue(action.contains("稍候片刻"), action);
    }

    /** With the redirect switch off the old pure-wait semantics return, so the change can be rolled back. */
    @Test
    void fallbackRedirectCanBeDisabled() {
        props.getCoordination().setSharedLocationCapacity(1);
        props.getCoordination().setFallbackRedirectEnabled(false);
        when(occupancyRepository.findByProjectIdAndResourceKeyAndStatusOrderByIdDesc(100L, "集市摊位", "active"))
                .thenReturn(List.of(occupancy("special:5", "陆沉舟", "集市摊位", 9000L)));
        when(occupancyRepository.findByProjectIdAndNpcRefAndStatusOrderByIdDesc(anyLong(), anyString(), anyString()))
                .thenReturn(List.of());
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(100L, 0)).thenReturn(List.of());
        when(characterRepository.findById(3L)).thenReturn(java.util.Optional.of(character(3L, "沈砚秋", 4, null)));
        when(characterRepository.findById(5L)).thenReturn(java.util.Optional.of(character(5L, "陆沉舟", 5, null)));
        service = newService(locationPort(List.of(location("河埠头", "码头"))));

        var adj = service.resolveConflict(100L, "special:3", "沈砚秋",
                decision("去集市摊位买药", "集市摊位", 1), 1000L, false);

        assertEquals("rest", adj.decision().get("type"), "开关关闭时不再改道");
    }

    // ==================== D1 item 2: redirect wording spread over hour buckets ====================

    /**
     * The same character, the same occupied target and the same alternative must change their wording across game hours.
     *
     * The defect found on re-verification was that, in a real run of 12 game hours, one character redirected six times with
     * the same sentence word for word. The redirect rate was 31 percent, yet that single sentence filled six memories. The
     * alternatives are already spread over hour buckets, so keeping the wording fixed means the place changes while the
     * sentence does not.
     */
    @Test
    void redirectWordingChangesAcrossGameHours() {
        java.util.Set<String> texts = new java.util.LinkedHashSet<>();
        for (long h = 0; h < 48; h++) {
            texts.add(ActionCoordinatorService.redirectAction("沈砚秋", "集市摊位", "河埠头", h));
        }
        assertTrue(texts.size() >= 3, "跨 48 个游戏小时至少 3 种说法，实际 " + texts.size() + " 种: " + texts);
        for (String t : texts) {
            assertFalse(t.contains("稍候片刻"), "改道措辞不得含占位句: " + t);
            assertTrue(t.startsWith("沈砚秋见集市摊位那边正忙，") && t.contains("河埠头"),
                    "措辞结构必须是「谁见哪儿忙 + 去备选」: " + t);
        }
        assertEquals(ActionCoordinatorService.redirectAction("沈砚秋", "集市摊位", "河埠头", 12L),
                ActionCoordinatorService.redirectAction("沈砚秋", "集市摊位", "河埠头", 12L),
                "同一小时桶内必须稳定（不会在一次行动里反复换说法）");
    }

    /** An empty character name leaves no dangling subject, so the sentence starts with the verb instead of showing null. */
    @Test
    void redirectWordingOmitsSubjectWhenNameMissing() {
        String t = ActionCoordinatorService.redirectAction("", "集市摊位", "河埠头", 7L);
        assertTrue(t.startsWith("见集市摊位那边正忙，"), "无名字时不能留悬空主语: " + t);
        assertFalse(t.contains("null"), t);
    }

    // ==================== Test helper: the location port ====================

    private com.holzyn.actor.shared.port.world.LocationQueryPort locationPort(
            List<com.holzyn.actor.shared.dto.world.WorldLocationView> locations) {
        return new com.holzyn.actor.shared.port.world.LocationQueryPort() {
            @Override
            public List<com.holzyn.actor.shared.dto.world.WorldLocationView> locationsOf(long projectId) {
                return locations;
            }

            @Override
            public com.holzyn.actor.shared.dto.world.WorldLocationView findById(long locationId) {
                return null;
            }

            @Override
            public long countOfProject(long projectId) {
                return locations.size();
            }

            @Override
            public List<com.holzyn.actor.shared.dto.world.WorldLocationView> search(long projectId,
                                                                              String keyword, int limit) {
                return List.of();
            }

            @Override
            public Long locationIdOf(long projectId, String freeText) {
                return null;
            }

            @Override
            public String canonicalLocationName(long projectId, String freeText) {
                return null;
            }
        };
    }

    private com.holzyn.actor.shared.dto.world.WorldLocationView location(String name, String type) {
        return new com.holzyn.actor.shared.dto.world.WorldLocationView(1L, name, type, null, 3, 0,
                null, null, null, null);
    }
}
