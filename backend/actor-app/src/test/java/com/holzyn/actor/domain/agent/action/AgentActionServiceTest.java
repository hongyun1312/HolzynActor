package com.holzyn.actor.domain.agent.action;

import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.domain.npc.action.entity.ActorActionLog;
import com.holzyn.actor.domain.npc.goal.entity.ActorActionPlan;
import com.holzyn.actor.domain.npc.action.repository.ActorActionLogRepository;
import com.holzyn.actor.domain.npc.goal.repository.ActorActionPlanRepository;
import com.holzyn.actor.domain.action.service.ActionSseHub;
import com.holzyn.actor.domain.agent.event.WorldEventBus;
import com.holzyn.actor.domain.memory.service.AgentMemoryService;
import com.holzyn.actor.domain.npc.profile.entity.ActorCharacter;
import com.holzyn.actor.domain.npc.profile.repository.ActorCharacterRepository;
import com.holzyn.actor.domain.project.entity.ActorProject;
import com.holzyn.actor.shared.port.project.ProjectPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import com.holzyn.actor.domain.agent.action.service.AgentActionService;

/**
 * Unit tests for the action component, taken over from ActionEngine.execute by C2, in the same package
 * domain/agent/action.
 *
 * It verifies action execution (updating character state, writing the log, marking the plan done), action event
 * publication through WorldEventBus.publish, memory deposition (writing an observation when importance reaches the
 * threshold), and the absence of deposition for low importance.
 */
class AgentActionServiceTest {

    private ActorCharacterRepository characterRepository;
    private ActorActionPlanRepository planRepository;
    private ActorActionLogRepository logRepository;
    private com.holzyn.actor.shared.port.project.ProjectPort projectPort;
    private WorldEventBus worldEventBus;
    private AgentMemoryService agentMemoryService;
    private AgentActionService service;

    @BeforeEach
    void setUp() {
        characterRepository = Mockito.mock(ActorCharacterRepository.class);
        planRepository = Mockito.mock(ActorActionPlanRepository.class);
        logRepository = Mockito.mock(ActorActionLogRepository.class);
        projectPort = Mockito.mock(com.holzyn.actor.shared.port.project.ProjectPort.class);
        ActionSseHub actionSseHub = Mockito.mock(ActionSseHub.class);
        IdentityPort currentUserProvider = Mockito.mock(IdentityPort.class);
        worldEventBus = Mockito.mock(WorldEventBus.class);
        agentMemoryService = Mockito.mock(AgentMemoryService.class);
        service = new AgentActionService(
                com.holzyn.actor.testsupport.ViewFixtures.queryPort(characterRepository, null),
                new com.holzyn.actor.domain.npc.plugin.CharacterCommandPortAdapter(null, characterRepository,
                        Mockito.mock(com.holzyn.actor.domain.character.service.CharacterService.class),
                        Mockito.mock(com.holzyn.actor.domain.character.service.CharacterCardService.class)),
                com.holzyn.actor.testsupport.ViewFixtures.planPort(planRepository),
                com.holzyn.actor.testsupport.ViewFixtures.planCommandPort(planRepository),
                com.holzyn.actor.testsupport.ViewFixtures.logPort(logRepository),
                projectPort, actionSseHub, currentUserProvider, worldEventBus,
                com.holzyn.actor.testsupport.ViewFixtures.memoryPort(agentMemoryService),
                new ObjectMapper(),
                // Duplicate action lookup: this suite does not cover merge logic, so an empty result is enough (a null
                // makes the service skip the check internally).
                Mockito.mock(com.holzyn.actor.shared.port.world.WorldEventQueryPort.class),
                // Language stub: a null language renders the Chinese note, which is what these assertions pin.
                Mockito.mock(com.holzyn.actor.shared.port.world.WorldSettingPort.class));
        // @Value fields are not injected in unit tests, so the production defaults are filled in explicitly.
        ReflectionTestUtils.setField(service, "actionMemoryImportanceThreshold", 4);
        when(planRepository.save(any(ActorActionPlan.class))).thenAnswer(inv -> inv.getArgument(0));
        when(logRepository.save(any(ActorActionLog.class))).thenAnswer(inv -> inv.getArgument(0));
        com.holzyn.actor.testsupport.PortStubs.fill(service);
    }

    private ActorActionPlan plan(String actionJson) {
        ActorActionPlan p = new ActorActionPlan();
        p.setId(42L);
        p.setCharacterId(3L);
        p.setActionJson(actionJson);
        p.setStatus("planned");
        // The write side of the port locates rows by id: without registering this row, markDone and recordVerdict
        // cannot write to this entity.
        when(planRepository.findById(42L)).thenReturn(Optional.of(p));
        return p;
    }

    /** Entity to contract view; the execution entry point of the service takes an ActionPlanView. */
    private static com.holzyn.actor.shared.dto.agent.ActionPlanView viewOf(ActorActionPlan p) {
        return com.holzyn.actor.testsupport.ViewFixtures.plan()
                .planId(p.getId()).characterId(p.getCharacterId())
                .actionJson(p.getActionJson()).status(p.getStatus()).build();
    }

    private ActorCharacter character(int importance) {
        ActorCharacter ch = new ActorCharacter();
        ch.setId(3L);
        ch.setProjectId(100L);
        ch.setName("林安");
        ch.setImportance(importance);
        return ch;
    }

    private String decisionJson(int urgency) {
        ObjectNode node = new ObjectMapper().createObjectNode();
        node.put("type", "move");
        node.put("action", "前往城东市场采购药材");
        node.put("target", "城东市场");
        node.put("reason", "药材告急");
        node.put("urgency", urgency);
        return node.toString();
    }

    private void stubBase(ActorCharacter ch) {
        when(characterRepository.findById(3L)).thenReturn(Optional.of(ch));
        // project ownership comes through the P17 projection (id plus owner), and the project repository is
        // no longer injected.
        when(projectPort.projectOf(100L)).thenReturn(
                new com.holzyn.actor.shared.dto.project.ProjectView(100L, 1L, null, null));
    }

    /**
     * Action execution updates character state, marks the plan done, publishes the action event, and writes an
     * observation memory for high importance, where urgency=5 is at least the threshold of 4.
     */
    @Test
    void executeUpdatesStatePublishesEventAndWritesMemory() {
        stubBase(character(4));

        ActorActionPlan row = plan(decisionJson(5));
        service.execute(viewOf(row));

        // MemoryPort uses the four-argument overload; the decision source is carried by the byAi flag of
        // MemoryWrite instead of a separate argument.
        verify(agentMemoryService).recordObservation(eq(100L), eq("npc:3"),
                eq("前往城东市场采购药材（目标：城东市场）"), eq(5));
        verify(worldEventBus).publish(eq(1L), eq(100L), any());
        assertEquals("done", row.getStatus(), "行动计划应标记 done");
    }

    /**
     * A low-importance action, urgency=3 below the threshold of 4, deposits no memory, yet the action still completes
     * normally and the event is still published.
     */
    @Test
    void lowUrgencySkipsMemoryButActionCompletes() {
        stubBase(character(4));
        ActorActionPlan p = plan(decisionJson(3));

        service.execute(viewOf(p));

        verify(agentMemoryService, never()).recordObservation(any(), any(), any(), any(), any());
        verify(worldEventBus).publish(eq(1L), eq(100L), any());
        assertEquals("done", p.getStatus(), "行动仍正常完成");
    }

    /**
     * A failed action execution caused by illegal decision JSON sets the state to cancelled and publishes no event,
     * because the exception is caught and handled by degradation.
     */
    @Test
    void executeFailureMarksCancelled() {
        stubBase(character(4));
        ActorActionPlan p = plan("这不是JSON{{{");

        service.execute(viewOf(p));

        assertEquals("cancelled", p.getStatus(), "非法决策 JSON 行动标记取消");
    }

    /**
     * Existing plans of an already soft-deleted character are cancelled right at the execution entry: no event, no
     * memory write and no state change is allowed.
     *
 * Regression background from the seven-day run: deleting a character only sets deleted=1, and plans
     * scheduled before the deletion were still picked up by the scheduled executor and really executed, producing the
     * ghost behaviour of a deleted person still acting.
     */
    @Test
    void deletedCharacterPlanIsCancelledWithoutSideEffects() {
        ActorCharacter ch = character(4);
        ch.setDeleted(1);
        when(characterRepository.findById(3L)).thenReturn(Optional.of(ch));
        ActorActionPlan p = plan(decisionJson(5));

        service.execute(viewOf(p));

        assertEquals("cancelled", p.getStatus(), "已删除角色的计划必须取消");
        verify(worldEventBus, never()).publish(any(), anyLong(), any());
        verify(agentMemoryService, never()).recordObservation(any(), any(), any(), any(), any());
    }

    // ============= Governance batch 0, card 1 regression: locationId normalisation for special NPC move actions =============

    /**
     * G-ACTION-LOC-01, the card 1 regression assertion, which already passed at the start: after a move action of a
     * special NPC the locationId is normalised correctly, and the onNpcMoved hook is not disturbed by the card 1 fix.
     *
     * It is the counterpart of G-CROWD-LOC-01: the special path was already correct (normalizeLocationId around line
     * 192 plus the hook around line 196), while the crowd path still needed fixing, because applyCrowdAction does not
     * write locationId.
     */
    @Test
    void execute_moveAction_normalizesLocationIdAndHooksSandbox() {
        ActorCharacter ch = new ActorCharacter();
        ch.setId(5L);
        ch.setProjectId(1L);
        ch.setName("赵铁柱");
        ch.setType("special");
        ch.setLocation("村口");
        ch.setLocationId(5L);
        when(characterRepository.findById(5L)).thenReturn(Optional.of(ch));
        when(projectPort.projectOf(1L)).thenReturn(
                new com.holzyn.actor.shared.dto.project.ProjectView(1L, 1L, null, null));
        // The real location normalisation service, backed by an in-memory location table where the market is 21.
        com.holzyn.actor.shared.port.world.LocationQueryPort locPort =
                Mockito.mock(com.holzyn.actor.shared.port.world.LocationQueryPort.class);
        when(locPort.canonicalLocationName(1L, "集市")).thenReturn("集市");
        when(locPort.locationIdOf(1L, "集市")).thenReturn(21L);
        ReflectionTestUtils.setField(service, "locationQueryPort", locPort);
        // The authoritative movement port fails here, which is the only case where the sandbox teleport fallback runs;
        // the movement path itself is asserted right below.
        com.holzyn.actor.shared.port.map.MovementPort movement =
                Mockito.mock(com.holzyn.actor.shared.port.map.MovementPort.class);
        Mockito.doThrow(new IllegalStateException("移动通道不可用")).when(movement)
                .startMove(anyLong(), any(), any(), any(), any(), any(), any());
        ReflectionTestUtils.setField(service, "movementService", movement);
        com.holzyn.actor.shared.port.map.SandboxStatePort sandbox =
                Mockito.mock(com.holzyn.actor.shared.port.map.SandboxStatePort.class);
        ReflectionTestUtils.setField(service, "worldSandboxStateService", sandbox);

        ActorActionPlan p = new ActorActionPlan();
        p.setId(42L);
        p.setCharacterId(5L);
        p.setActionJson("{\"type\":\"move\",\"action\":\"前往集市采购药材\",\"target\":\"集市\","
                + "\"params\":{\"move\":{\"to\":\"集市\"}},\"reason\":\"药材告急\",\"urgency\":5}");
        p.setStatus("planned");
        when(planRepository.findById(42L)).thenReturn(Optional.of(p));

        service.execute(viewOf(p));

        assertEquals("集市", ch.getLocation(), "中间态：位置已更新");
        assertEquals(21L, ch.getLocationId(), "move 行动后 locationId 归一（集市=21）");
        verify(movement).startMove(eq(1L), eq("npc:5"), eq("special"),
                eq(com.holzyn.actor.shared.port.map.MovementPort.REASON_DECISION), any(), any(), any());
        verify(sandbox).onNpcMoved(eq(1L), eq("npc:5"), eq("special"), eq("集市"), any(), isNull());
    }


    // ========== long-run defect P2-10 regression: AI actions write back actor_state.activity_state ==========

    /**
     * P2-10 regression for movement semantics: with all-npc-hourly=true, where every NPC goes through AI decision
     * making, both programmatic paths (applyCrowdAction and programmaticUpdate) no longer run, and
 * actor_state.activity_state used to stay at its initial value idle. of the long run measured 23 NPCs out
     * of 23 as idle, so the director view could not see what anyone was doing at that moment.
     *
     * This class is the only execution outlet for AI actions, so it must write back through toActivityState, the
     * single source provided by the mapping table: "going to the east market to buy herbs" carries movement
     * semantics, hence walk, and last_action holds the original action text.
     */
    @Test
    void execute_mapsActionTextToActivityState_walk() {
        stubBase(character(4));
        com.holzyn.actor.domain.npc.state.service.NpcActivityStateService activity =
                Mockito.mock(com.holzyn.actor.domain.npc.state.service.NpcActivityStateService.class);
        ReflectionTestUtils.setField(service, "npcActivityStateService",
                com.holzyn.actor.testsupport.ViewFixtures.activityPort(activity));

        service.execute(viewOf(plan(decisionJson(5))));

        verify(activity).setActivity(eq(100L), eq("npc:3"), eq("walk"), eq("前往城东市场采购药材"));
    }

    /**
     * P2-10 regression for non-movement semantics: the same write point yields rest from the mapping table, which
     * proves the write-back goes through the shared table instead of hard-coding one state in the action layer.
     */
    @Test
    void execute_mapsActionTextToActivityState_rest() {
        stubBase(character(4));
        com.holzyn.actor.domain.npc.state.service.NpcActivityStateService activity =
                Mockito.mock(com.holzyn.actor.domain.npc.state.service.NpcActivityStateService.class);
        ReflectionTestUtils.setField(service, "npcActivityStateService",
                com.holzyn.actor.testsupport.ViewFixtures.activityPort(activity));

        service.execute(viewOf(plan("{\"type\":\"rest\",\"action\":\"回屋就寝歇息\",\"target\":\"\","
                + "\"reason\":\"夜深\",\"urgency\":2}")));

        verify(activity).setActivity(eq(100L), eq("npc:3"), eq("rest"), eq("回屋就寝歇息"));
    }

    // ========== P4: the adjudication verdict is no longer written on the character side ==========
    //
    // Two cases used to live here, executeWithVerdictFailCancelsAndPublishesFailure and
    // executeWithVerdictPartialRunsNormally. They asserted that the character side writes the three verdict columns and
    // publishes the failure event with source=adjudication. P4 moved both responsibilities into the world-side
    // ActionResolutionService, as a single writer inside the same transaction, and the decision logic moved with the
    // implementation to ActionResolutionServiceTest in actor-module-world.

    // ========== closed-loop regression: the target of speak_to is a person, not a location ==========

    /**
     * Regression: when the target of a speak decision matches a character name inside the project, the position must
     * resolve to where that character currently is, instead of writing a person name into actor_profile.location. A
     * real run left npc:65 with location set to Shen Boyuan after acting, which corrupted the current position,
     * same-location visibility and fact filtering alike.
     */
    @Test
    @DisplayName("speak 行动目标是角色：位置取对方所在地，绝不写成人物名")
    void execute_speakTargetCharacter_resolvesToTheirLocation() {
        ActorCharacter ch = character(4);
        ch.setLocation("菜畦");
        stubBase(ch);
        ActorCharacter target = new ActorCharacter();
        target.setId(9L);
        target.setProjectId(100L);
        target.setName("沈伯远");
        target.setLocation("长明灯塔");
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(100L, 0))
                .thenReturn(List.of(ch, target));
        // The resolved destination still has to be a known place, so the location table knows the lighthouse.
        com.holzyn.actor.shared.port.world.LocationQueryPort locPort =
                Mockito.mock(com.holzyn.actor.shared.port.world.LocationQueryPort.class);
        when(locPort.canonicalLocationName(100L, "长明灯塔")).thenReturn("长明灯塔");
        when(locPort.locationIdOf(100L, "长明灯塔")).thenReturn(31L);
        ReflectionTestUtils.setField(service, "locationQueryPort", locPort);

        service.execute(viewOf(plan("{\"type\":\"speak\",\"action\":\"向沈伯远拱手问安\",\"target\":\"沈伯远\","
                + "\"reason\":\"同族长辈\",\"urgency\":2}")));

        assertEquals("长明灯塔", ch.getLocation(), "位置取目标角色所在地，不是人物名");
    }

    /**
     * Regression: when the target is a character whose location is unknown, the actor keeps its original position and
     * no guess is made.
     */
    @Test
    @DisplayName("speak 行动目标角色无地点：位置保持原值")
    void execute_speakTargetCharacterWithoutLocation_keepsCurrentLocation() {
        ActorCharacter ch = character(4);
        ch.setLocation("菜畦");
        stubBase(ch);
        ActorCharacter target = new ActorCharacter();
        target.setId(9L);
        target.setProjectId(100L);
        target.setName("沈伯远");
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(100L, 0))
                .thenReturn(List.of(ch, target));

        service.execute(viewOf(plan("{\"type\":\"speak\",\"action\":\"向沈伯远拱手问安\",\"target\":\"沈伯远\","
                + "\"reason\":\"同族长辈\",\"urgency\":2}")));

        assertEquals("菜畦", ch.getLocation(), "对方无地点时不得把人物名写成位置");
    }

    /**
     * Regression: the gameHour of the action event of an initiative plan comes from _initiative.createdGameSecond
     * divided by 3600, not from the persisted clock at the instant of execution. The engine advances the clock only at
     * the end of a tick, and a real run recorded a scan at 16:00 against events stamped 14:00.
     */
    @Test
    @DisplayName("initiative 行动事件使用计划扫描时刻作为 gameHour")
    void execute_initiativeActionEvent_usesPlanScanGameHour() {
        stubBase(character(4));
        org.mockito.ArgumentCaptor<com.holzyn.actor.domain.agent.event.EventSpec> captor =
                org.mockito.ArgumentCaptor.forClass(com.holzyn.actor.domain.agent.event.EventSpec.class);

        service.execute(viewOf(plan("{\"type\":\"move\",\"action\":\"前往长明灯塔找旅行者\",\"target\":\"长明灯塔\","
                + "\"reason\":\"契约快到期了\",\"urgency\":4,"
                + "\"_initiative\":{\"kind\":\"contract\",\"factKey\":\"contract:1\","
                + "\"causeEventId\":10,\"createdGameSecond\":7200}}")));

        verify(worldEventBus).publish(eq(1L), eq(100L), captor.capture());
        assertEquals(2L, captor.getValue().getGameHour(), "7200/3600=2 时");
        assertEquals(10L, captor.getValue().getCauseEventId());
    }
}
