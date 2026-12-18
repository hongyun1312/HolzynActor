package com.holzyn.actor.domain.debug.service;

import com.holzyn.actor.shared.dto.memory.MemoryEvidenceView;
import com.holzyn.actor.shared.dto.character.NpcDiagnosticView;
import com.holzyn.actor.shared.dto.character.NpcGoalDiagnosticView;
import com.holzyn.actor.shared.port.memory.MemoryInspectionPort;
import com.holzyn.actor.shared.port.character.NpcDiagnosticsPort;
import com.holzyn.actor.domain.debug.entity.ActorAiCallLog;
import com.holzyn.actor.domain.debug.repository.ActorAiCallLogRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * DebugDriftMetricsService（D5 F19 决策链路可视化 · 漂移度量视图[]）单元测试（与实现同包，
 * domain/debug/service）。
 * <p>职责：验证——目标一致率（actor_character_goal 状态分布 + done/全部）、矛盾率（kind=reflection
 * 含矛盾关键词条数占比，中文/英文关键词命中）、Token 成本（窗口内调用次数/token/耗时聚合 +
 * 按日趋势 + 按角色排行 + 项目/角色过滤）、 记忆治理健康度（memoryHealth 块委托
 * MemoryHealthService.health，角色维度 special:{id} 透传）。</p>
 * <p>说明：不依赖数据库（Mockito mock 仓库）；token 查询走 findByCreatedAtGreaterThanEqual 后
 * 内存按项目/角色过滤。</p>
 */
class DebugDriftMetricsServiceTest {

    private NpcDiagnosticsPort npcDiagnosticsPort;
    private MemoryInspectionPort memoryInspectionPort;
    private ActorAiCallLogRepository aiCallLogRepository;
    private DebugDriftMetricsService service;

    @BeforeEach
    void setUp() {
        npcDiagnosticsPort = Mockito.mock(NpcDiagnosticsPort.class);
        memoryInspectionPort = Mockito.mock(MemoryInspectionPort.class);
        aiCallLogRepository = Mockito.mock(ActorAiCallLogRepository.class);
        service = new DebugDriftMetricsService(aiCallLogRepository, npcDiagnosticsPort,
                memoryInspectionPort, new ObjectMapper());
        // 记忆治理健康度默认空（既有用例不断言该块）
        when(memoryInspectionPort.healthJson(anyLong(), nullable(Long.class)))
                .thenReturn("{\"archive\":{\"total\":0,\"byReason\":{},\"bySourceTable\":{},\"restored\":0}}");
    }

    /** 构造目标诊断行 */
    private static NpcGoalDiagnosticView goal(Long id, String status) {
        return new NpcGoalDiagnosticView(id, "目标" + id, null, status, null, null, null);
    }

    /** 构造反思记忆投影 */
    private static MemoryEvidenceView reflection(Long id, String content) {
        return new MemoryEvidenceView(id, "reflection", content, 3, null, null, null);
    }

    /** 构造 AI 调用行 */
    private static ActorAiCallLog call(Long id, Long projectId, Long characterId, int tokenIn, int tokenOut,
                                       int durationMs, LocalDateTime createdAt) {
        ActorAiCallLog c = new ActorAiCallLog();
        c.setId(id);
        c.setProjectId(projectId);
        c.setCharacterId(characterId);
        c.setTokenIn(tokenIn);
        c.setTokenOut(tokenOut);
        c.setDurationMs(durationMs);
        c.setStatus("success");
        c.setScene("action");
        c.setCreatedAt(createdAt);
        return c;
    }

    /**
     * 目标一致率：状态分布统计正确（active/done/abandoned），一致率 = done/全部。
     */
    @Test
    void goalMetricsCountsStatusAndConsistency() {
        when(npcDiagnosticsPort.goals(1L, null))
                .thenReturn(List.of(goal(1L, "done"), goal(2L, "active"), goal(3L, "done"), goal(4L, "abandoned")));

        Map<String, Object> r = service.driftMetrics(1L, null, 30);
        @SuppressWarnings("unchecked")
        Map<String, Object> goals = (Map<String, Object>) r.get("goals");
        assertEquals(4, goals.get("total"));
        assertEquals(1, goals.get("active"));
        assertEquals(2, goals.get("done"));
        assertEquals(1, goals.get("abandoned"));
        assertEquals(0.5d, goals.get("consistencyRate"));
    }

    /**
     * 目标一致率：角色维度走 agentRef 查询；无目标时一致率 0 不除零。
     */
    @Test
    void goalMetricsCharacterScopeAndEmptySafe() {
        when(npcDiagnosticsPort.goals(1L, 2L)).thenReturn(List.of());
        Map<String, Object> r = service.driftMetrics(1L, 2L, 30);
        @SuppressWarnings("unchecked")
        Map<String, Object> goals = (Map<String, Object>) r.get("goals");
        assertEquals(0, goals.get("total"));
        assertEquals(0d, goals.get("consistencyRate"));
    }

    /**
     * 矛盾率：命中矛盾关键词的反思条数占比（中文 + 英文小写）。
     */
    @Test
    void reflectionMetricsDetectsContradictionKeywords() {
        when(memoryInspectionPort.memoriesOfType(1L, null, "reflection"))
                .thenReturn(List.of(
                        reflection(1L, "发现过去目标与当前行动存在矛盾，需要重新审视"),
                        reflection(2L, "决定专注于酿酒技艺"),
                        reflection(3L, "此前的判断与现状不一致，已修正"),
                        reflection(4L, "The action contradicts my earlier belief")
                ));
        Map<String, Object> r = service.driftMetrics(1L, null, 30);
        @SuppressWarnings("unchecked")
        Map<String, Object> ref = (Map<String, Object>) r.get("reflection");
        assertEquals(4, ref.get("total"));
        assertEquals(3, ref.get("contradictionCount"));
        assertEquals(0.75d, ref.get("contradictionRate"));
    }

    /**
     * Token 成本：窗口内聚合正确（次数/token/耗时），按日与按角色分组。
     */
    @Test
    void tokenMetricsAggregatesByDayAndCharacter() {
        LocalDateTime t0 = LocalDateTime.of(2026, 8, 26, 10, 0, 0);
        LocalDateTime t1 = LocalDateTime.of(2026, 8, 27, 11, 0, 0);
        when(aiCallLogRepository.findByCreatedAtGreaterThanEqual(Mockito.any(LocalDateTime.class)))
                .thenReturn(List.of(
                        call(1L, 1L, 2L, 100, 50, 1000, t0),
                        call(2L, 1L, 2L, 200, 60, 1500, t0),
                        call(3L, 1L, 3L, 300, 70, 2000, t1)
                ));
        when(npcDiagnosticsPort.characterOf(2L)).thenReturn(character(2L, "林晓"));
        when(npcDiagnosticsPort.characterOf(3L)).thenReturn(character(3L, "阿栗"));

        Map<String, Object> r = service.driftMetrics(1L, null, 30);
        @SuppressWarnings("unchecked")
        Map<String, Object> token = (Map<String, Object>) r.get("token");
        assertEquals(3, token.get("calls"));
        assertEquals(600, token.get("tokenIn"));
        assertEquals(180, token.get("tokenOut"));
        assertEquals(780, token.get("totalToken"));
        assertEquals(4500, token.get("durationMs"));

        // 按日：两天各 1 组
        List<?> byDay = (List<?>) token.get("byDay");
        assertEquals(2, byDay.size());
        assertEquals("2026-08-26", ((Map<?, ?>) byDay.get(0)).get("date"));
        assertEquals(2, ((Map<?, ?>) byDay.get(0)).get("calls"));
        assertEquals(300, ((Map<?, ?>) byDay.get(0)).get("tokenIn"));
        assertEquals("2026-08-27", ((Map<?, ?>) byDay.get(1)).get("date"));

        // 按角色排行：token 总量倒序（阿栗 370 > 林晓 410? 不对：阿栗 300+70=370，林晓 300+110=410）
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> byCharacter = (List<Map<String, Object>>) token.get("byCharacter");
        assertEquals(2, byCharacter.size());
        assertEquals("林晓", byCharacter.get(0).get("characterName"));
        assertEquals("阿栗", byCharacter.get(1).get("characterName"));
        assertEquals(410, (Integer) byCharacter.get(0).get("tokenIn") + (Integer) byCharacter.get(0).get("tokenOut"));
    }

    /**
     * Token 成本：角色过滤只统计该角色（projectId+characterId 均过滤）。
     */
    @Test
    void tokenMetricsFiltersByCharacter() {
        LocalDateTime t0 = LocalDateTime.of(2026, 8, 26, 10, 0, 0);
        when(aiCallLogRepository.findByCreatedAtGreaterThanEqual(Mockito.any(LocalDateTime.class)))
                .thenReturn(List.of(
                        call(1L, 1L, 2L, 100, 50, 1000, t0),
                        call(2L, 1L, 3L, 300, 70, 2000, t0),
                        call(3L, 2L, 2L, 50, 20, 500, t0)
                ));
        Map<String, Object> r = service.driftMetrics(1L, 2L, 30);
        @SuppressWarnings("unchecked")
        Map<String, Object> token = (Map<String, Object>) r.get("token");
        assertEquals(1, token.get("calls"), "仅统计 project=1 且 character=2 的调用");
        assertEquals(100, token.get("tokenIn"));
        assertEquals(50, token.get("tokenOut"));
    }

    /**
     * 无角色归属（character_id=null）的调用归「无角色/普通NPC」，排行不丢。
     */
    @Test
    void tokenMetricsIncludesNullCharacterBucket() {
        LocalDateTime t0 = LocalDateTime.of(2026, 8, 26, 10, 0, 0);
        when(aiCallLogRepository.findByCreatedAtGreaterThanEqual(Mockito.any(LocalDateTime.class)))
                .thenReturn(List.of(call(1L, 1L, null, 100, 50, 1000, t0)));
        Map<String, Object> r = service.driftMetrics(1L, null, 30);
        @SuppressWarnings("unchecked")
        Map<String, Object> token = (Map<String, Object>) r.get("token");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> byCharacter = (List<Map<String, Object>>) token.get("byCharacter");
        assertEquals(1, byCharacter.size());
        assertTrue(String.valueOf(byCharacter.get(0).get("characterName")).contains("无角色"));
    }

    private static NpcDiagnosticView character(Long id, String name) {
        return new NpcDiagnosticView(id, 1L, name, "special", null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null, null, null, null, null, null, 0);
    }

    // ==================== 记忆治理健康度（§11.3） ====================

    /**
     * 漂移度量含 memoryHealth 块：项目维度委托 P143 的 healthJson(projectId, null)。
     */
    @Test
    void driftMetricsIncludesMemoryHealthBlock() {
        when(memoryInspectionPort.healthJson(1L, null))
                .thenReturn("{\"archive\":{\"total\":5,\"byReason\":{\"manual\":5},"
                        + "\"bySourceTable\":{},\"restored\":1}}");
        Map<String, Object> r = service.driftMetrics(1L, null, 30);
        verify(memoryInspectionPort).healthJson(1L, null);
        @SuppressWarnings("unchecked")
        Map<String, Object> mh = (Map<String, Object>) r.get("memoryHealth");
        assertEquals(5, ((Map<?, ?>) mh.get("archive")).get("total"));
        assertEquals(1, ((Map<?, ?>) mh.get("archive")).get("restored"));
    }

    /**
     * 漂移度量角色维度：healthJson 收到的是角色 ID（契约层把 ID → 角色引用 的换算收进提供方）。
     */
    @Test
    void driftMetricsMemoryHealthPassesCharacterId() {
        when(memoryInspectionPort.healthJson(1L, 2L))
                .thenReturn("{\"archive\":{\"total\":1,\"byReason\":{},\"bySourceTable\":{},\"restored\":0}}");
        when(npcDiagnosticsPort.goals(1L, 2L)).thenReturn(List.of());
        Map<String, Object> r = service.driftMetrics(1L, 2L, 30);
        verify(memoryInspectionPort).healthJson(1L, 2L);
        assertTrue(r.containsKey("memoryHealth"));
    }

    /**
     * 漂移度量无项目选择：memoryHealth 走空占位（不调用服务，不报错）。
     */
    @Test
    void driftMetricsNullProjectUsesEmptyMemoryHealth() {
        when(npcDiagnosticsPort.goals(null, null)).thenReturn(List.of());
        when(memoryInspectionPort.memoriesOfType(null, null, "reflection")).thenReturn(List.of());
        Map<String, Object> r = service.driftMetrics(null, null, 30);
        @SuppressWarnings("unchecked")
        Map<String, Object> mh = (Map<String, Object>) r.get("memoryHealth");
        assertEquals(0, ((Map<?, ?>) mh.get("archive")).get("total"));
        assertEquals(0, ((Map<?, ?>) mh.get("versionChain")).get("totalVersionChainCount"));
        assertEquals(0L, ((Map<?, ?>) mh.get("tier")).get("l3CoreBlocks"));
    }
}
