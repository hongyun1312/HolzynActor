package com.holzyn.actor.domain.evaluation;

import com.holzyn.actor.domain.agent.runtime.BudgetGuard;
import com.holzyn.actor.domain.debug.entity.ActorAiCallLog;
import com.holzyn.actor.domain.debug.repository.ActorAiCallLogRepository;
import com.holzyn.actor.shared.dto.character.NpcDiagnosticView;
import com.holzyn.actor.shared.port.character.NpcDiagnosticsPort;
import com.holzyn.actor.domain.world.entity.ActorWorldClock;
import com.holzyn.actor.domain.world.service.WorldClockService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

/**
 * Unit tests of TestStateAggregator, the O2.5 status aggregation over its four blocks: engine progress, group-chat
 * activity, budget and usage attribution.
 */
class TestStateAggregatorTest {

    private com.holzyn.actor.shared.port.world.WorldRuntimePort worldClockService;
    private com.holzyn.actor.shared.port.decision.DecisionActivationPort activationService;
    private com.holzyn.actor.shared.port.ai.AiIntensityPort aiIntensityPort;
    private com.holzyn.actor.shared.port.agent.AgentRuntimeAdminPort agentRuntimeAdminPort;
    private BudgetGuard budgetGuard;
    private com.holzyn.actor.shared.port.dialogue.AutonomousChatPort autonomousChatPort;
    private ActorAiCallLogRepository aiCallLogRepository;
    private com.holzyn.actor.shared.port.dialogue.ConversationPort conversationPort;
    private NpcDiagnosticsPort npcDiagnosticsPort;
    private TestStateAggregator aggregator;

    @BeforeEach
    void setUp() {
        worldClockService = Mockito.mock(com.holzyn.actor.shared.port.world.WorldRuntimePort.class);
        activationService = Mockito.mock(com.holzyn.actor.shared.port.decision.DecisionActivationPort.class);
        aiIntensityPort = Mockito.mock(com.holzyn.actor.shared.port.ai.AiIntensityPort.class);
        agentRuntimeAdminPort = Mockito.mock(com.holzyn.actor.shared.port.agent.AgentRuntimeAdminPort.class);
        // The budget window is still computed by the real BudgetGuard and then fed to the aggregator in the JSON shape
        // of P138
        budgetGuard = new BudgetGuard();
        autonomousChatPort = Mockito.mock(com.holzyn.actor.shared.port.dialogue.AutonomousChatPort.class);
        aiCallLogRepository = Mockito.mock(ActorAiCallLogRepository.class);
        conversationPort = Mockito.mock(com.holzyn.actor.shared.port.dialogue.ConversationPort.class);
        npcDiagnosticsPort = Mockito.mock(NpcDiagnosticsPort.class);
        EvaluationProperties properties = new EvaluationProperties();
        ReflectionTestUtils.setField(properties, "defaultWindowGameMinutes", 1440);
        aggregator = new TestStateAggregator(worldClockService, activationService, aiIntensityPort,
                agentRuntimeAdminPort, autonomousChatPort, aiCallLogRepository, new ObjectMapper(),
                conversationPort, npcDiagnosticsPort, properties);
    }

    /**
     * Translates the window state of the real BudgetGuard into the JSON of P138, keeping the assertions unchanged. The
     * parameter is the project ID.
     */
    private void stubBudgetWindows(long projectId) {
        int tickTotal = budgetGuard.budgetTotal(projectId);
        String json = "{\"tick\":{\"hasWindow\":" + (tickTotal >= 0)
                + ",\"remaining\":" + budgetGuard.remaining(projectId)
                + ",\"used\":" + budgetGuard.used(projectId)
                + ",\"total\":" + (tickTotal < 0 ? 0 : tickTotal) + "},"
                + "\"episode\":{\"hasWindow\":" + budgetGuard.hasEpisodeWindow(projectId)
                + ",\"remaining\":" + budgetGuard.remainingEpisode(projectId)
                + ",\"used\":" + budgetGuard.episodeUsed(projectId) + "}}";
        when(agentRuntimeAdminPort.budgetWindowsJson(projectId)).thenReturn(json);
    }

    /** Builds a character diagnostic row for project 1, since the assertion only needs the name. */
    private static NpcDiagnosticView user(Long id, String name) {
        return new NpcDiagnosticView(id, 1L, name, "special", null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null, null, null, null, null, null, 0);
    }

    /** Full aggregation of the four blocks: engine position, activity and AI intensity, group-chat messages with the speaker distribution, budget namespaces and usage attribution. */
    @Test
    @SuppressWarnings("unchecked")
    void aggregateFourBlocks() {
        when(worldClockService.clockView(1L)).thenReturn(new com.holzyn.actor.shared.dto.world.ClockView(
                24, 0, 1, 86400L, null, null, null, null, null, null, null, null, null,
                86400L / 3600L, null, null, null, null, null, null, null, null));
        when(activationService.isActive(1L)).thenReturn(true);
        when(activationService.isManualEnabled(1L)).thenReturn(true);
        when(activationService.isSandboxActive(1L)).thenReturn(false);
        when(activationService.isEvolutionActive(1L)).thenReturn(false);
        when(aiIntensityPort.intensityOf(1L)).thenReturn("max");
        when(agentRuntimeAdminPort.engineConfigJson(1L))
                .thenReturn("{\"runMode\":\"ultimate\",\"budgetPerTick\":8}");
        when(autonomousChatPort.runningEpisodeCount()).thenReturn(2);

        // Group chat: one group conversation with three messages, two from Shen Yanqiu and one from Wang Er
        com.holzyn.actor.shared.dto.dialogue.ConversationView conv =
                new com.holzyn.actor.shared.dto.dialogue.ConversationView(1L, 1L, 1L, "group", null, null, null, null, 0,
                        null, "active", null, null, null, null);
        when(conversationPort.conversationsOfProjectByMode(1L, "group")).thenReturn(List.of(conv));
        com.holzyn.actor.shared.dto.dialogue.ConversationTurnView m1 = msg(1L, 5L, LocalDateTime.now());
        com.holzyn.actor.shared.dto.dialogue.ConversationTurnView m2 = msg(2L, 5L, LocalDateTime.now());
        com.holzyn.actor.shared.dto.dialogue.ConversationTurnView m3 = msg(3L, 9L, LocalDateTime.now());
        when(conversationPort.turnsOfType(eq(List.of(1L)), eq(null))).thenReturn(List.of(m1, m2, m3));
        when(npcDiagnosticsPort.characterOf(5L)).thenReturn(user(5L, "沈砚秋"));
        when(npcDiagnosticsPort.characterOf(9L)).thenReturn(user(9L, "王二"));

        // Budget: the engine tick window with 5 and the episode window with 32 of which 20 remain
        budgetGuard.beginTick(1L, 5);
        budgetGuard.beginEpisode(1L, 32);
        for (int i = 0; i < 12; i++) {
            budgetGuard.tryConsumeEpisode(1L);
        }
        stubBudgetWindows(1L);

        // Usage: four AI calls, two succeeding and two failing, with character attribution
        when(aiCallLogRepository.findByProjectIdAndCreatedAtGreaterThanEqual(eq(1L), any(LocalDateTime.class)))
                .thenReturn(List.of(
                        call(5L, "action_gen", "success", 100, 50),
                        call(5L, "action_gen", "failed", 30, 0),
                        call(9L, "dialog", "success", 60, 40),
                        call(null, "world_frame", "success", 200, 100)));

        var out = aggregator.aggregate(1L, 1440);

        // 1. Engine progress
        var engineBlock = (java.util.Map<String, Object>) out.get("engine");
        assertEquals(86400L, engineBlock.get("gameSecond"));
        assertEquals(24L, engineBlock.get("gameHour"));
        assertEquals(true, engineBlock.get("active"));
        assertEquals("max", engineBlock.get("aiIntensity"));
        assertEquals("ultimate", engineBlock.get("runMode"));
        assertEquals(8, engineBlock.get("budgetPerTick"));
        assertEquals(4, engineBlock.get("aiCallTotal"));
        assertEquals(3, engineBlock.get("aiCallSuccess"));
        assertEquals(1, engineBlock.get("aiCallFailed"));
        // 2. Group-chat activity
        var chatBlock = (java.util.Map<String, Object>) out.get("chat");
        assertEquals(2, chatBlock.get("runningEpisodes"));
        assertEquals(1, chatBlock.get("groupConversations"));
        assertEquals(3, chatBlock.get("groupMessages"));
        List<java.util.Map<String, Object>> speakers = (List<java.util.Map<String, Object>>) chatBlock.get("speakers");
        assertEquals(2, speakers.size());
        assertEquals("沈砚秋", speakers.get(0).get("npcName"));
        assertEquals(2L, speakers.get(0).get("count"));
        assertEquals("npc:9", speakers.get(1).get("npcRef"));
        // 3. Budget
        var budgetBlock = (java.util.Map<String, Object>) out.get("budget");
        var tick = (java.util.Map<String, Object>) budgetBlock.get("tick");
        assertEquals(5, tick.get("total"));
        assertEquals(true, tick.get("hasWindow"));
        var episode = (java.util.Map<String, Object>) budgetBlock.get("episode");
        assertEquals(true, episode.get("hasWindow"));
        assertEquals(20, episode.get("remaining"));
        assertEquals(12, episode.get("used"));
        // 4. Usage attribution
        var usageBlock = (java.util.Map<String, Object>) out.get("usage");
        assertEquals(4, usageBlock.get("totalCalls"));
        assertEquals(390L, usageBlock.get("totalTokenIn"));
        List<java.util.Map<String, Object>> byNpc = (List<java.util.Map<String, Object>>) usageBlock.get("byNpc");
        assertEquals(2, byNpc.size());
        assertTrue(byNpc.get(0).get("calls").equals(2) || byNpc.get(0).get("calls").equals(1));
        // Note on the time window
        var window = (java.util.Map<String, Object>) out.get("window");
        assertEquals(1440, window.get("gameMinutes"));
        assertEquals(60L, window.get("realMinutes"), "1440 游戏分 / rate=24 = 60 真实分");
    }

    private com.holzyn.actor.shared.dto.dialogue.ConversationTurnView msg(long id, Long characterId, LocalDateTime at) {
        return new com.holzyn.actor.shared.dto.dialogue.ConversationTurnView(id, 1L, characterId, "group", "text",
                "发言" + id, null, "done", at);
    }

    private ActorAiCallLog call(Long characterId, String scene, String status, int inTok, int outTok) {
        ActorAiCallLog c = new ActorAiCallLog();
        c.setId(characterId == null ? 999L : characterId * 10);
        c.setProjectId(1L);
        c.setCharacterId(characterId);
        c.setScene(scene);
        c.setStatus(status);
        c.setTokenIn(inTok);
        c.setTokenOut(outTok);
        return c;
    }
}
