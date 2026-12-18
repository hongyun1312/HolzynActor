package com.holzyn.actor.domain.debug.service;

import com.holzyn.actor.domain.debug.entity.ActorAiCallLog;
import com.holzyn.actor.domain.debug.repository.ActorAiCallLogRepository;
import com.holzyn.actor.domain.project.entity.ActorProject;
import com.holzyn.actor.domain.project.repository.ActorProjectRepository;
import com.holzyn.actor.domain.world.entity.ActorWorldClock;
import com.holzyn.actor.domain.world.repository.ActorWorldClockRepository;
import com.holzyn.actor.shared.dto.character.AgentProfileDiagnosticView;
import com.holzyn.actor.shared.dto.character.NpcDiagnosticView;
import com.holzyn.actor.shared.port.character.NpcDiagnosticsPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

/**
 * Unit tests of DebugAgentOverviewService, the C4 aggregation behind the AgentRuntime overview, in the same package as
 * the implementation, domain/debug/service.
 *
 * They verify the per-character aggregation of brainProfile along with decision frequency and budget usage, covering
 * decision calls, deduplication along a decision chain, tokens and the latest decision moment, then project filtering,
 * the six-component status aggregation that maps scene and stepType to thinking, roleplay, memory, runtime, action,
 * perception or the unmapped rest, the empty state and the skipping of rows without an owner.
 */
class DebugAgentOverviewServiceTest {

    private NpcDiagnosticsPort npcDiagnosticsPort;
    private ActorAiCallLogRepository aiCallLogRepository;
    private com.holzyn.actor.shared.port.project.ProjectPort projectPort;
    private com.holzyn.actor.shared.port.world.WorldRuntimePort worldClockRepository;
    private com.holzyn.actor.shared.port.agent.AgentRuntimeAdminPort agentRuntimeAdminPort;
    private DebugAgentOverviewService service;

    @BeforeEach
    void setUp() {
        npcDiagnosticsPort = Mockito.mock(NpcDiagnosticsPort.class);
        aiCallLogRepository = Mockito.mock(ActorAiCallLogRepository.class);
        projectPort = Mockito.mock(com.holzyn.actor.shared.port.project.ProjectPort.class);
        worldClockRepository = Mockito.mock(com.holzyn.actor.shared.port.world.WorldRuntimePort.class);
        agentRuntimeAdminPort = Mockito.mock(com.holzyn.actor.shared.port.agent.AgentRuntimeAdminPort.class);
        service = new DebugAgentOverviewService(npcDiagnosticsPort, aiCallLogRepository, projectPort,
                worldClockRepository, agentRuntimeAdminPort, new ObjectMapper(), 5, true, 180000, 30);
    }

    /**
     * Builds a diagnostic row of a special-type character.
     */
    private static NpcDiagnosticView character(Long id, Long projectId, String name) {
        return view(id, projectId, name, "special");
    }

    /**
     * Builds a diagnostic row of an ordinary NPC.
     */
    private static NpcDiagnosticView npc(Long id, Long projectId, String name) {
        // G1a: under the single main table an ordinary character must set type=common explicitly, since the entity
        // defaults to special
        return view(id, projectId, name, "common");
    }

    /**
     * Builds a character diagnostic row, filling only the columns this test asserts and leaving the rest empty.
     */
    private static NpcDiagnosticView view(Long id, Long projectId, String name, String type) {
        return new NpcDiagnosticView(id, projectId, name, type, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null, null, null, null, null, null, 0);
    }

    /**
     * Builds a diagnostic row of a brain profile.
     */
    private static AgentProfileDiagnosticView profile(String agentType, Long agentRefId) {
        return new AgentProfileDiagnosticView(agentRefId, agentType, "full", "auto", "realtime", 1, 0, 0,
                null, null, null);
    }

    /**
     * Builds a diagnostic row of an AI call.
     */
    private static ActorAiCallLog call(Long characterId, String scene, String stepType, String traceId,
                                       int tokenIn, int tokenOut, LocalDateTime at) {
        ActorAiCallLog c = new ActorAiCallLog();
        c.setCharacterId(characterId);
        c.setProjectId(1L);
        c.setScene(scene);
        if (stepType != null) {
            c.setStepType(stepType);
        }
        c.setTraceId(traceId);
        c.setTokenIn(tokenIn);
        c.setTokenOut(tokenOut);
        c.setCreatedAt(at);
        return c;
    }

    /**
     * Default wiring: project 1 with characters 1 and 2, ordinary NPC 3 and three brain configurations.
     */
    private void mockBase() {
        when(projectPort.detailsOf(1L)).thenReturn(List.of(project1()));
        // G1a: after the single table, special-type and common-type characters share one id-to-row index and the
        // ordinary resident table is no longer queried
        when(npcDiagnosticsPort.charactersNotDeleted())
                .thenReturn(List.of(character(1L, 1L, "李雷"), character(2L, 1L, "林安"), npc(3L, 1L, "居民阿明")));
        when(npcDiagnosticsPort.charactersOfProject(1L))
                .thenReturn(List.of(character(1L, 1L, "李雷"), character(2L, 1L, "林安"), npc(3L, 1L, "居民阿明")));
        when(npcDiagnosticsPort.charactersOfProject(1L, "common")).thenReturn(List.of(npc(3L, 1L, "居民阿明")));
        when(npcDiagnosticsPort.agentProfiles())
                .thenReturn(List.of(profile("special", 1L), profile("special", 2L), profile("ordinary", 3L)));
        when(worldClockRepository.clockView(1L)).thenReturn(null);
        when(agentRuntimeAdminPort.engineConfigJson(1L)).thenReturn(null);
    }

    /**
     * Per-character aggregation: the decision call count, deduplication along a decision chain, tokens, the latest
     * decision moment and the pass-through of the brainProfile fields.
     */
    @Test
    void agentRowsAggregateDecisionStats() {
        mockBase();
        LocalDateTime now = LocalDateTime.of(2026, 8, 24, 12, 0);
        // Character 1: three decision AI calls, two of them retries of the same trace_id, plus one dialogue call and one
        // memory call
        when(aiCallLogRepository.findByCreatedAtGreaterThanEqual(Mockito.any()))
                .thenReturn(List.of(
                        call(1L, "action", null, "traceA", 100, 20, now.minusMinutes(30)),
                        call(1L, "action", null, "traceA", 90, 15, now.minusMinutes(29)), // retry of the same chain
                        call(1L, "action", null, "traceB", 80, 10, now.minusMinutes(10)),
                        call(1L, "dialog", null, "traceC", 200, 50, now.minusMinutes(5)),
                        call(1L, "memory", null, "traceD", 50, 10, now.minusMinutes(1))));

        Map<String, Object> out = service.runtimeOverview(null);

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> agents = (List<Map<String, Object>>) out.get("agents");
        assertEquals(3, agents.size(), "3 条脑力配置应全量展示");
        Map<String, Object> liLei = agents.stream()
                .filter(a -> "李雷".equals(a.get("name"))).findFirst().orElseThrow();
        assertEquals("special", liLei.get("agentType"));
        assertEquals("full", liLei.get("brainLevel"));
        assertEquals(5, liLei.get("aiCalls30d"), "角色 1 近窗口全部 AI 调用 5 次");
        assertEquals(3, liLei.get("decisionCalls30d"), "决策 AI 调用（scene=action）3 次");
        assertEquals(2, liLei.get("traces30d"), "决策链路按 trace_id 去重为 2 条");
        assertEquals(520, liLei.get("tokenIn30d"), "Token 用量累计 100+90+80+200+50");
        assertEquals(105, liLei.get("tokenOut30d"));
        assertEquals(now.minusMinutes(10).toString(), liLei.get("lastDecisionAt"),
                "最近决策调用时刻=最近一次 scene=action（now-10m），对话/记忆调用不计入");
    }

    /**
     * Project filtering: once a projectId is passed, only the characters of that project are returned.
     */
    @Test
    void runtimeOverviewFiltersByProject() {
        mockBase();
        // Character 2 belongs to project 2, so filtering on project 1 must not return it
        com.holzyn.actor.shared.dto.project.ProjectDetailView p2 =
                new com.holzyn.actor.shared.dto.project.ProjectDetailView(2L, 1L, "另一项目", null, null, null, null, null);
        when(projectPort.detailsOf(1L)).thenReturn(List.of(project1(), p2));
        when(npcDiagnosticsPort.charactersNotDeleted())
                .thenReturn(List.of(character(1L, 1L, "李雷"), character(2L, 2L, "他乡角色"), npc(3L, 1L, "居民阿明")));
        when(npcDiagnosticsPort.agentProfiles())
                .thenReturn(List.of(profile("special", 1L), profile("special", 2L), profile("ordinary", 3L)));

        when(aiCallLogRepository.findByProjectIdAndCreatedAtGreaterThanEqual(Mockito.eq(1L), Mockito.any()))
                .thenReturn(List.of());
        when(worldClockRepository.clockView(1L)).thenReturn(null);
        when(agentRuntimeAdminPort.engineConfigJson(1L)).thenReturn(null);

        Map<String, Object> out = service.runtimeOverview(1L);

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> agents = (List<Map<String, Object>>) out.get("agents");
        assertEquals(2, agents.size(), "项目 1 仅含李雷 + 居民阿明");
        assertTrue(agents.stream().noneMatch(a -> "他乡角色".equals(a.get("name"))), "项目过滤应排除他项目角色");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> projects = (List<Map<String, Object>>) out.get("projects");
        assertEquals(1, projects.size(), "项目摘要应过滤到项目 1");
    }

    /**
     * Component status aggregation: scene and stepType are attributed correctly across thinking, roleplay, memory,
     * runtime, action, perception and the unmapped rest.
     */
    @Test
    void componentRowsMapBySceneAndStepType() {
        mockBase();
        LocalDateTime now = LocalDateTime.of(2026, 8, 24, 12, 0);
        when(aiCallLogRepository.findByCreatedAtGreaterThanEqual(Mockito.any()))
                .thenReturn(List.of(
                        call(1L, "action", null, "t1", 10, 1, now),           // thinking (decision AI)
                        call(1L, "dialog", null, "t2", 10, 1, now),          // roleplay
                        call(1L, "memory", null, "t3", 10, 1, now),          // memory
                        call(1L, "world_event_polish", null, "t4", 10, 1, now), // runtime
                        call(null, "action", "action", "t5", 0, 0, now),     // action (non-AI step)
                        call(null, "dialog", "perception", "t6", 0, 0, now), // perception (non-AI step)
                        call(null, "agent_decision", "thinking", "t8", 0, 0, now), // thinking (non-AI thinking step)
                        call(null, "agent_decision", "memory", "t9", 0, 0, now),   // memory (non-AI memory step)
                        call(null, "card_gen", null, "t7", 10, 1, now)));    // the unmapped rest

        Map<String, Object> out = service.runtimeOverview(null);

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> comps = (List<Map<String, Object>>) out.get("components");
        assertEquals(9, comps.size(), "六组件 + 2 扩展 + 其他");
        assertTrue(((Integer) comp(comps, "thinking").get("aiCalls30d")) == 1, "thinking=决策 AI 1 次");
        assertTrue(((Integer) comp(comps, "thinking").get("steps30d")) == 1, "thinking=思考环节 1 步");
        assertTrue(((Integer) comp(comps, "roleplay").get("aiCalls30d")) == 1, "roleplay=对话 1 次");
        assertTrue(((Integer) comp(comps, "memory").get("aiCalls30d")) == 1, "memory=记忆 AI 1 次");
        assertTrue(((Integer) comp(comps, "memory").get("steps30d")) == 1, "memory=记忆环节 1 步");
        assertTrue(((Integer) comp(comps, "runtime").get("aiCalls30d")) == 1, "runtime=跨日润色 1 次");
        assertTrue(((Integer) comp(comps, "action").get("steps30d")) == 1, "action=非 AI 行动环节 1 步");
        assertTrue(((Integer) comp(comps, "perception").get("steps30d")) == 1, "perception=感知环节 1 步");
        assertTrue(((Integer) comp(comps, "other").get("aiCalls30d")) == 1, "其他=未映射 card_gen 1 次");
        assertTrue(((Integer) comp(comps, "other").get("steps30d")) == 0, "thinking/memory 环节不再落入其他");
        assertTrue(((Integer) comp(comps, "learning").get("aiCalls30d")) == 0, "learning 无调用");
    }

    /**
     * Empty state: with no AI call the character row is still listed with zero statistics and every component row is 0.
     */
    @Test
    void runtimeOverviewEmptyState() {
        mockBase();
        when(aiCallLogRepository.findByCreatedAtGreaterThanEqual(Mockito.any())).thenReturn(List.of());

        Map<String, Object> out = service.runtimeOverview(null);

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> agents = (List<Map<String, Object>>) out.get("agents");
        assertEquals(3, agents.size(), "无调用仍展示全部脑力配置角色");
        assertTrue(agents.stream().allMatch(a -> ((Integer) a.get("decisionCalls30d")) == 0));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> comps = (List<Map<String, Object>>) out.get("components");
        assertTrue(comps.stream().allMatch(c -> ((Integer) c.get("aiCalls30d")) == 0
                && ((Integer) c.get("steps30d")) == 0));
    }

    /**
     * A missing owner is skipped: a brain configuration whose character is deleted or absent is not listed.
     */
    @Test
    void agentRowsSkipMissingOwners() {
        mockBase();
        // Character 2 is missing from the undeleted list, which stands for a deleted character, so its brain
        // configuration must be skipped
        when(npcDiagnosticsPort.charactersNotDeleted())
                .thenReturn(List.of(character(1L, 1L, "李雷"), npc(3L, 1L, "居民阿明")));
        when(aiCallLogRepository.findByCreatedAtGreaterThanEqual(Mockito.any())).thenReturn(List.of());

        Map<String, Object> out = service.runtimeOverview(null);

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> agents = (List<Map<String, Object>>) out.get("agents");
        assertEquals(2, agents.size(), "已删除角色 2 的脑力配置应跳过（剩李雷 + 普通居民阿明）");
        assertTrue(agents.stream().noneMatch(a -> "林安".equals(a.get("name"))));
    }

    /**
     * Returns the component row.
     */
    private static Map<String, Object> comp(List<Map<String, Object>> comps, String key) {
        return comps.stream().filter(c -> key.equals(c.get("key"))).findFirst().orElseThrow();
    }

    /**
     * Builds the entity of project 1.
     */
    private static com.holzyn.actor.shared.dto.project.ProjectDetailView project1() {
        return new com.holzyn.actor.shared.dto.project.ProjectDetailView(1L, 1L, "罗小黑", null, null, null, null, null);
    }
}
