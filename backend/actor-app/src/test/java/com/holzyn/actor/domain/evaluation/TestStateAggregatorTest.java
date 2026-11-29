package com.holzyn.actor.domain.evaluation;

import com.holzyn.actor.domain.agent.runtime.BudgetGuard;
import com.holzyn.actor.domain.debug.entity.ActorAiCallLog;
import com.holzyn.actor.domain.debug.repository.ActorAiCallLogRepository;
import com.holzyn.actor.shared.dto.NpcDiagnosticView;
import com.holzyn.actor.shared.port.NpcDiagnosticsPort;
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
 * TestStateAggregator 单元测试（O2.5 ② 状态聚合：引擎推进/群聊活跃/预算/用量归因四块）。
 */
class TestStateAggregatorTest {

    private com.holzyn.actor.shared.port.WorldRuntimePort worldClockService;
    private com.holzyn.actor.shared.port.DecisionActivationPort activationService;
    private com.holzyn.actor.shared.port.AiIntensityPort aiIntensityPort;
    private com.holzyn.actor.shared.port.AgentRuntimeAdminPort agentRuntimeAdminPort;
    private BudgetGuard budgetGuard;
    private com.holzyn.actor.shared.port.AutonomousChatPort autonomousChatPort;
    private ActorAiCallLogRepository aiCallLogRepository;
    private com.holzyn.actor.shared.port.ConversationPort conversationPort;
    private NpcDiagnosticsPort npcDiagnosticsPort;
    private TestStateAggregator aggregator;

    @BeforeEach
    void setUp() {
        worldClockService = Mockito.mock(com.holzyn.actor.shared.port.WorldRuntimePort.class);
        activationService = Mockito.mock(com.holzyn.actor.shared.port.DecisionActivationPort.class);
        aiIntensityPort = Mockito.mock(com.holzyn.actor.shared.port.AiIntensityPort.class);
        agentRuntimeAdminPort = Mockito.mock(com.holzyn.actor.shared.port.AgentRuntimeAdminPort.class);
        // 预算窗口仍用真实 BudgetGuard 算出来，再以 P138 的 JSON 形状喂给聚合器
        budgetGuard = new BudgetGuard();
        autonomousChatPort = Mockito.mock(com.holzyn.actor.shared.port.AutonomousChatPort.class);
        aiCallLogRepository = Mockito.mock(ActorAiCallLogRepository.class);
        conversationPort = Mockito.mock(com.holzyn.actor.shared.port.ConversationPort.class);
        npcDiagnosticsPort = Mockito.mock(NpcDiagnosticsPort.class);
        EvaluationProperties properties = new EvaluationProperties();
        ReflectionTestUtils.setField(properties, "defaultWindowGameMinutes", 1440);
        aggregator = new TestStateAggregator(worldClockService, activationService, aiIntensityPort,
                agentRuntimeAdminPort, autonomousChatPort, aiCallLogRepository, new ObjectMapper(),
                conversationPort, npcDiagnosticsPort, properties);
    }

    /**
     * 把真实 BudgetGuard 的窗口状态翻成 P138 的 JSON（保持断言口径不变）。
     *
     * @param projectId 项目 ID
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

    /** 造一个角色诊断行（项目 1，断言只需要名字） */
    private static NpcDiagnosticView user(Long id, String name) {
        return new NpcDiagnosticView(id, 1L, name, "special", null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null, null, null, null, null, null, 0);
    }

    /** 四块全量聚合：引擎位置/激活态/AI 强度、群聊消息与发言者分布、预算命名空间、用量归因。 */
    @Test
    @SuppressWarnings("unchecked")
    void aggregateFourBlocks() {
        when(worldClockService.clockView(1L)).thenReturn(new com.holzyn.actor.shared.dto.ClockView(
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

        // 群聊：1 个 group 会话 + 3 条消息（沈砚秋×2 / 王二×1）
        com.holzyn.actor.shared.dto.ConversationView conv =
                new com.holzyn.actor.shared.dto.ConversationView(1L, 1L, 1L, "group", null, null, null, null, 0,
                        null, "active", null, null, null, null);
        when(conversationPort.conversationsOfProjectByMode(1L, "group")).thenReturn(List.of(conv));
        com.holzyn.actor.shared.dto.ConversationTurnView m1 = msg(1L, 5L, LocalDateTime.now());
        com.holzyn.actor.shared.dto.ConversationTurnView m2 = msg(2L, 5L, LocalDateTime.now());
        com.holzyn.actor.shared.dto.ConversationTurnView m3 = msg(3L, 9L, LocalDateTime.now());
        when(conversationPort.turnsOfType(eq(List.of(1L)), eq(null))).thenReturn(List.of(m1, m2, m3));
        when(npcDiagnosticsPort.characterOf(5L)).thenReturn(user(5L, "沈砚秋"));
        when(npcDiagnosticsPort.characterOf(9L)).thenReturn(user(9L, "王二"));

        // 预算：引擎 tick 窗口（5）+ 剧集窗口（32 剩 20）
        budgetGuard.beginTick(1L, 5);
        budgetGuard.beginEpisode(1L, 32);
        for (int i = 0; i < 12; i++) {
            budgetGuard.tryConsumeEpisode(1L);
        }
        stubBudgetWindows(1L);

        // 用量：4 条 AI 调用（2 成功 2 失败，含角色归因）
        when(aiCallLogRepository.findByProjectIdAndCreatedAtGreaterThanEqual(eq(1L), any(LocalDateTime.class)))
                .thenReturn(List.of(
                        call(5L, "action_gen", "success", 100, 50),
                        call(5L, "action_gen", "failed", 30, 0),
                        call(9L, "dialog", "success", 60, 40),
                        call(null, "world_frame", "success", 200, 100)));

        var out = aggregator.aggregate(1L, 1440);

        // ① 引擎推进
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
        // ② 群聊活跃
        var chatBlock = (java.util.Map<String, Object>) out.get("chat");
        assertEquals(2, chatBlock.get("runningEpisodes"));
        assertEquals(1, chatBlock.get("groupConversations"));
        assertEquals(3, chatBlock.get("groupMessages"));
        List<java.util.Map<String, Object>> speakers = (List<java.util.Map<String, Object>>) chatBlock.get("speakers");
        assertEquals(2, speakers.size());
        assertEquals("沈砚秋", speakers.get(0).get("npcName"));
        assertEquals(2L, speakers.get(0).get("count"));
        assertEquals("npc:9", speakers.get(1).get("npcRef"));
        // ③ 预算
        var budgetBlock = (java.util.Map<String, Object>) out.get("budget");
        var tick = (java.util.Map<String, Object>) budgetBlock.get("tick");
        assertEquals(5, tick.get("total"));
        assertEquals(true, tick.get("hasWindow"));
        var episode = (java.util.Map<String, Object>) budgetBlock.get("episode");
        assertEquals(true, episode.get("hasWindow"));
        assertEquals(20, episode.get("remaining"));
        assertEquals(12, episode.get("used"));
        // ④ 用量归因
        var usageBlock = (java.util.Map<String, Object>) out.get("usage");
        assertEquals(4, usageBlock.get("totalCalls"));
        assertEquals(390L, usageBlock.get("totalTokenIn"));
        List<java.util.Map<String, Object>> byNpc = (List<java.util.Map<String, Object>>) usageBlock.get("byNpc");
        assertEquals(2, byNpc.size());
        assertTrue(byNpc.get(0).get("calls").equals(2) || byNpc.get(0).get("calls").equals(1));
        // 时间窗说明
        var window = (java.util.Map<String, Object>) out.get("window");
        assertEquals(1440, window.get("gameMinutes"));
        assertEquals(60L, window.get("realMinutes"), "1440 游戏分 / rate=24 = 60 真实分");
    }

    private com.holzyn.actor.shared.dto.ConversationTurnView msg(long id, Long characterId, LocalDateTime at) {
        return new com.holzyn.actor.shared.dto.ConversationTurnView(id, 1L, characterId, "group", "text",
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
