package com.holzyn.actor.domain.evaluation;

import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.domain.evaluation.entity.ActorTestRun;
import com.holzyn.actor.domain.evaluation.repository.ActorTestRunEventRepository;
import com.holzyn.actor.domain.evaluation.repository.ActorTestRunRepository;
import com.holzyn.actor.shared.port.character.NpcDiagnosticsPort;
import com.holzyn.actor.domain.world.service.TimelineService;
import com.holzyn.actor.domain.world.service.WorldClockService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import com.holzyn.actor.domain.evaluation.service.TestRunService;

/**
 * Unit tests of TestRunService, the O2.5 facade of the dedicated test API, covering the test.enabled gate, the dispatch
 * of phase control commands, the intervention triggers and the persistence of a complete replay.
 */
class TestRunServiceTest {

    private ActorTestRunRepository runRepository;
    private ActorTestRunEventRepository eventRepository;
    private com.holzyn.actor.shared.port.world.WorldRuntimePort worldClockService;
    private com.holzyn.actor.shared.port.world.WorldAdvancePort worldAdvancePort;
    private com.holzyn.actor.shared.port.ai.AiIntensityPort aiIntensityPort;
    private com.holzyn.actor.shared.port.world.WorldTimelinePort timelineService;
    private com.holzyn.actor.shared.port.agent.AgentActionTriggerPort agentActionTriggerPort;
    private com.holzyn.actor.shared.port.dialogue.AutonomousChatPort autonomousChatPort;
    private TestStateAggregator stateAggregator;
    private EvaluationProperties properties;
    private IdentityPort currentUserProvider;
    private NpcDiagnosticsPort npcDiagnosticsPort;
    private TestRunService service;

    @BeforeEach
    void setUp() {
        runRepository = Mockito.mock(ActorTestRunRepository.class);
        eventRepository = Mockito.mock(ActorTestRunEventRepository.class);
        worldClockService = Mockito.mock(com.holzyn.actor.shared.port.world.WorldRuntimePort.class);
        worldAdvancePort = Mockito.mock(com.holzyn.actor.shared.port.world.WorldAdvancePort.class);
        aiIntensityPort = Mockito.mock(com.holzyn.actor.shared.port.ai.AiIntensityPort.class);
        timelineService = Mockito.mock(com.holzyn.actor.shared.port.world.WorldTimelinePort.class);
        agentActionTriggerPort = Mockito.mock(com.holzyn.actor.shared.port.agent.AgentActionTriggerPort.class);
        autonomousChatPort = Mockito.mock(com.holzyn.actor.shared.port.dialogue.AutonomousChatPort.class);
        stateAggregator = Mockito.mock(TestStateAggregator.class);
        properties = new EvaluationProperties();
        currentUserProvider = Mockito.mock(IdentityPort.class);
        npcDiagnosticsPort = Mockito.mock(NpcDiagnosticsPort.class);
        service = new TestRunService(runRepository, eventRepository, worldClockService, worldAdvancePort,
                aiIntensityPort, timelineService, agentActionTriggerPort, autonomousChatPort, stateAggregator,
                properties, currentUserProvider, npcDiagnosticsPort);
        when(currentUserProvider.currentUserId()).thenReturn(1L);
        when(eventRepository.countByRunId(any())).thenReturn(0L);
        when(eventRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
    }

    /** With test.enabled=false, the default of Q8, creating a run answers 403. */
    @Test
    void gateBlocksWhenTestDisabled() {
        ReflectionTestUtils.setField(properties, "testEnabled", false);
        BizException e = assertThrows(BizException.class, () -> service.createRun(1L, "x", "y"));
        assertEquals(403, e.getCode());
        assertTrue(e.getMessage().contains("测试接口未启用"));
    }

    /** Creating a run stores status=active together with the starting game position. */
    @Test
    void createRunLifecycle() {
        ReflectionTestUtils.setField(properties, "testEnabled", true);
        when(worldClockService.findClockView(1L)).thenReturn(clock(86400L));
        when(runRepository.save(any(ActorTestRun.class))).thenAnswer(inv -> {
            ActorTestRun r = inv.getArgument(0);
            r.setId(1L);
            return r;
        });
        var vo = service.createRun(1L, "冒烟", "验证五能力");
        assertEquals("active", vo.status());
        assertEquals(86400L, vo.startGameSecond());
    }

    /** phase_pause delegates to updateClock(paused=true), records a command event and takes an automatic snapshot. */
    @Test
    void phasePauseDispatchesAndLogs() {
        ReflectionTestUtils.setField(properties, "testEnabled", true);
        when(worldClockService.findClockView(1L)).thenReturn(clock(100L));
        when(runRepository.findById(1L)).thenReturn(Optional.of(activeRun(1L)));
        when(runRepository.save(any(ActorTestRun.class))).thenAnswer(inv -> inv.getArgument(0));
        when(stateAggregator.aggregate(eq(1L), any())).thenReturn(Map.of("engine", Map.of()));

        service.executeCommand(1L, 1L, "phase_pause", Map.of());

        verify(worldClockService).applyPaused(1L, 1L, true);
        // One command event and one snapshot event
        ArgumentCaptor<com.holzyn.actor.domain.evaluation.entity.ActorTestRunEvent> ev =
                ArgumentCaptor.forClass(com.holzyn.actor.domain.evaluation.entity.ActorTestRunEvent.class);
        verify(eventRepository, Mockito.times(2)).save(ev.capture());
        assertEquals("command", ev.getAllValues().get(0).getEventType());
        assertEquals("phase_pause", ev.getAllValues().get(0).getAction());
        assertEquals("snapshot", ev.getAllValues().get(1).getEventType());
    }

    /** phase_fastforward passes targetGameSecond through and increments the count by one. */
    @Test
    void phaseFastForwardDispatches() {
        ReflectionTestUtils.setField(properties, "testEnabled", true);
        when(worldClockService.findClockView(1L)).thenReturn(clock(100L));
        when(runRepository.findById(1L)).thenReturn(Optional.of(activeRun(1L)));
        when(runRepository.save(any(ActorTestRun.class))).thenAnswer(inv -> inv.getArgument(0));
        when(stateAggregator.aggregate(eq(1L), any())).thenReturn(Map.of());
        when(worldClockService.fastForward(eq(1L), eq(999999L), eq(null), eq(null), eq(null)))
                .thenReturn(clock(999999L));

        service.executeCommand(1L, 1L, "phase_fastforward", Map.of("targetGameSecond", 999999L));
        verify(worldClockService).fastForward(eq(1L), eq(999999L), eq(null), eq(null), eq(null));
    }

    /** phase_fastforward without any target parameter answers 400. */
    @Test
    void phaseFastForwardRequiresParams() {
        ReflectionTestUtils.setField(properties, "testEnabled", true);
        when(runRepository.findById(1L)).thenReturn(Optional.of(activeRun(1L)));
        BizException e = assertThrows(BizException.class,
                () -> service.executeCommand(1L, 1L, "phase_fastforward", Map.of()));
        assertEquals(400, e.getCode());
    }

    /** phase_intensity delegates to the P28 AiIntensityPort.setIntensity. */
    @Test
    void phaseIntensityDispatches() {
        ReflectionTestUtils.setField(properties, "testEnabled", true);
        when(worldClockService.findClockView(1L)).thenReturn(clock(100L));
        when(runRepository.findById(1L)).thenReturn(Optional.of(activeRun(1L)));
        when(runRepository.save(any(ActorTestRun.class))).thenAnswer(inv -> inv.getArgument(0));
        when(stateAggregator.aggregate(eq(1L), any())).thenReturn(Map.of());
        service.executeCommand(1L, 1L, "phase_intensity", Map.of("level", "max"));
        verify(aiIntensityPort).setIntensity(1L, "max");
    }

    /** trigger_chat delegates to the P139 AutonomousChatPort episode trigger, the group-chat intervention. */
    @Test
    void triggerChatDispatches() {
        ReflectionTestUtils.setField(properties, "testEnabled", true);
        when(worldClockService.findClockView(1L)).thenReturn(clock(100L));
        when(runRepository.findById(1L)).thenReturn(Optional.of(activeRun(1L)));
        when(runRepository.save(any(ActorTestRun.class))).thenAnswer(inv -> inv.getArgument(0));
        when(stateAggregator.aggregate(eq(1L), any())).thenReturn(Map.of());
        when(autonomousChatPort.triggerEpisodeJson(eq(1L), eq(1L), eq(null), eq("青禾集市")))
                .thenReturn("{\"status\":\"started\",\"locationName\":\"青禾集市\"}");
        service.executeCommand(1L, 1L, "trigger_chat", Map.of("locationName", "青禾集市"));
        verify(autonomousChatPort).triggerEpisodeJson(eq(1L), eq(1L), eq(null), eq("青禾集市"));
    }

    /** An unknown action answers 400. */
    @Test
    void unknownActionRejected() {
        ReflectionTestUtils.setField(properties, "testEnabled", true);
        when(runRepository.findById(1L)).thenReturn(Optional.of(activeRun(1L)));
        BizException e = assertThrows(BizException.class,
                () -> service.executeCommand(1L, 1L, "fly_to_moon", Map.of()));
        assertEquals(400, e.getCode());
    }

    /** Finishing a run stores status=finished and a summary JSON holding the counters. */
    @Test
    void finishRunSummarizes() {
        ReflectionTestUtils.setField(properties, "testEnabled", true);
        ActorTestRun run = activeRun(1L);
        run.setStartRealMs(1000L);
        run.setStartGameSecond(100L);
        run.setCommandCount(3);
        run.setInterveneCount(1);
        when(worldClockService.findClockView(1L)).thenReturn(clock(200L));
        when(runRepository.findById(1L)).thenReturn(Optional.of(run));
        when(runRepository.save(any(ActorTestRun.class))).thenAnswer(inv -> inv.getArgument(0));
        when(eventRepository.countByRunId(1L)).thenReturn(5L);
        var vo = service.finishRun(1L, 1L);
        assertEquals("finished", vo.status());
        assertTrue(vo.summaryJson().contains("\"commandCount\":3"));
        assertTrue(vo.summaryJson().contains("\"eventCount\":5"));
        assertTrue(vo.summaryJson().contains("\"advancedGameSeconds\":100"));
    }

    private ActorTestRun activeRun(Long id) {
        ActorTestRun r = new ActorTestRun();
        r.setId(id);
        r.setProjectId(1L);
        r.setStatus("active");
        return r;
    }

    /** A clock view that only provides the engine position, since this test does not use the other columns. */
    private static com.holzyn.actor.shared.dto.world.ClockView clock(Long engineGameSecond) {
        return new com.holzyn.actor.shared.dto.world.ClockView(null, null, null, null, engineGameSecond, null, null,
                null, null, null, null, null, null, null, null, null, null, null, null, null, null, null);
    }
}
