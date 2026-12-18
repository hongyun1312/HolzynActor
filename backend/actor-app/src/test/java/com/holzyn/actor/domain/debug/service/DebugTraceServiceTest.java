package com.holzyn.actor.domain.debug.service;

import com.holzyn.actor.shared.dto.character.NpcDiagnosticView;
import com.holzyn.actor.shared.port.character.NpcDiagnosticsPort;
import com.holzyn.actor.domain.debug.entity.ActorAiCallLog;
import com.holzyn.actor.domain.debug.repository.ActorAiCallLogRepository;
import com.holzyn.actor.domain.project.entity.ActorProject;
import com.holzyn.actor.domain.project.repository.ActorProjectRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * Unit tests of DebugTraceService, the D5 F19 decision-chain visualisation and its trace lookup, in the same package as
 * the implementation, domain/debug/service.
 *
 * They verify the aggregation of a chain by trace_id, where one decision is one chain and rows sharing a trace_id are
 * merged with their tokens and durations summed and the worst status kept, then that rows with an empty trace_id each
 * become a separate chain, the detail of a single chain ordered by id and carrying detail_json, the latest N decision
 * traces per character limited to N and ordered by the latest chain time, and the row-level filters on projectId and
 * characterId.
 *
 * Nothing here depends on a database, since the repositories are Mockito mocks and findAll with a spec and a pageable
 * returns the constructed page rows.
 */
class DebugTraceServiceTest {

    private ActorAiCallLogRepository aiCallLogRepository;
    private com.holzyn.actor.shared.port.project.ProjectPort projectPort;
    private NpcDiagnosticsPort npcDiagnosticsPort;
    private DebugTraceService service;

    @BeforeEach
    void setUp() {
        aiCallLogRepository = Mockito.mock(ActorAiCallLogRepository.class);
        projectPort = Mockito.mock(com.holzyn.actor.shared.port.project.ProjectPort.class);
        npcDiagnosticsPort = Mockito.mock(NpcDiagnosticsPort.class);
        service = new DebugTraceService(aiCallLogRepository, projectPort, npcDiagnosticsPort);
    }

    /** Builds a row of one AI call step. */
    private static ActorAiCallLog call(Long id, String traceId, String stepType, int attempt, String status,
                                       int tokenIn, int tokenOut, int durationMs, Long projectId,
                                       Long characterId, String scene, LocalDateTime createdAt) {
        ActorAiCallLog c = new ActorAiCallLog();
        c.setId(id);
        c.setTraceId(traceId);
        c.setStepType(stepType);
        c.setAttempt(attempt);
        c.setStatus(status);
        c.setTokenIn(tokenIn);
        c.setTokenOut(tokenOut);
        c.setDurationMs(durationMs);
        c.setProjectId(projectId);
        c.setCharacterId(characterId);
        c.setScene(scene);
        c.setCreatedAt(createdAt);
        return c;
    }

    /** Stubs the character name lookup. */
    private static NpcDiagnosticView character(Long id, String name) {
        return new NpcDiagnosticView(id, 1L, name, "special", null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null, null, null, null, null, null, 0);
    }

    /**
     * Chain aggregation: rows sharing a trace_id merge into one chain, with the step count, tokens and duration summed
     * and the worst status kept, so degraded outranks success and failed outranks degraded.
     */
    @Test
    void traceListGroupsSameTraceIntoOneChain() {
        LocalDateTime t0 = LocalDateTime.of(2026, 8, 27, 10, 0, 0);
        List<ActorAiCallLog> rows = List.of(
                // Passed in descending id order, matching findAll ordered by id desc
                call(5L, "trace-1", "event", 1, "success", 0, 0, 5, 1L, 2L, "action", t0.plusSeconds(30)),
                call(4L, "trace-1", "action", 1, "success", 0, 0, 10, 1L, 2L, "action", t0.plusSeconds(25)),
                call(3L, "trace-1", "ai_call", 2, "degraded", 30, 10, 300, 1L, 2L, "action", t0.plusSeconds(20)),
                call(2L, "trace-1", "ai_call", 1, "success", 60, 20, 200, 1L, 2L, "action", t0.plusSeconds(10)),
                call(1L, "trace-1", "perception", 1, "success", 0, 0, 3, 1L, 2L, "action", t0)
        );
        when(aiCallLogRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(rows));
        when(projectPort.nameOf(1L)).thenReturn("测试项目");
        when(npcDiagnosticsPort.characterOf(2L)).thenReturn(character(2L, "林晓"));

        Map<String, Object> r = service.traceList(null, null, null, null, null, null, null, 1, 20);
        List<?> items = (List<?>) r.get("items");
        assertEquals(1, items.size(), "同 trace_id 应合并为一条链路");
        @SuppressWarnings("unchecked")
        Map<String, Object> chain = (Map<String, Object>) items.get(0);
        assertEquals("trace-1", chain.get("traceId"));
        assertEquals(5, chain.get("stepCount"));
        assertEquals("degraded", chain.get("status")); // the worst in the group: failed, then degraded, then success
        assertEquals(90, chain.get("tokenIn"));
        assertEquals(30, chain.get("tokenOut"));
        assertEquals(518, chain.get("durationMs"));
        assertEquals("测试项目", chain.get("projectName"));
        assertEquals("林晓", chain.get("characterName"));
        assertEquals("action", chain.get("scene"));
        assertEquals(2L, chain.get("characterId"));

        // Steps come back in ascending id order: perception, thinking, action, event
        List<?> steps = (List<?>) chain.get("steps");
        assertEquals("perception", ((Map<?, ?>) steps.get(0)).get("stepType"));
        assertEquals("event", ((Map<?, ?>) steps.get(4)).get("stepType"));
    }

    /**
     * Rows with an empty trace_id each become their own chain, neither merged nor dropped.
     */
    @Test
    void traceListKeepsNullTraceRowsAsSingles() {
        LocalDateTime t0 = LocalDateTime.of(2026, 8, 27, 11, 0, 0);
        List<ActorAiCallLog> rows = List.of(
                call(3L, null, "ai_call", 1, "success", 10, 5, 100, 1L, null, "dialog", t0.plusSeconds(20)),
                call(2L, null, "ai_call", 1, "success", 20, 6, 90, 1L, null, "dialog", t0.plusSeconds(10)),
                call(1L, "trace-2", "ai_call", 1, "success", 30, 7, 80, 1L, null, "action", t0)
        );
        when(aiCallLogRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(rows));

        Map<String, Object> r = service.traceList(null, null, null, null, null, null, null, 1, 20);
        List<?> items = (List<?>) r.get("items");
        assertEquals(3, items.size(), "null trace 行各自成组 + trace-2 一组");
        // Ordered by the latest chain time: the two single rows first and trace-2 after them
        assertEquals("trace-2", ((Map<?, ?>) items.get(2)).get("traceId"));
        assertNull(((Map<?, ?>) items.get(0)).get("traceId"));
        assertEquals(1, ((Map<?, ?>) items.get(0)).get("stepCount"));
    }

    /**
     * The worst status wins within a chain, so a group containing a failed step reports failed for the whole chain.
     */
    @Test
    void traceListWorstStatusFailedWins() {
        LocalDateTime t0 = LocalDateTime.of(2026, 8, 27, 12, 0, 0);
        List<ActorAiCallLog> rows = List.of(
                call(2L, "trace-3", "ai_call", 2, "failed", 0, 0, 100, 1L, 2L, "action", t0.plusSeconds(10)),
                call(1L, "trace-3", "ai_call", 1, "success", 50, 20, 90, 1L, 2L, "action", t0)
        );
        when(aiCallLogRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(rows));

        Map<String, Object> r = service.traceList(null, null, null, null, null, null, null, 1, 20);
        List<?> items = (List<?>) r.get("items");
        assertEquals("failed", ((Map<?, ?>) items.get(0)).get("status"));
    }

    /**
     * Detail of a single chain: every step under the trace_id in ascending id order, with the AI steps carrying their
     * detail_json.
     */
    @Test
    void traceDetailReturnsStepsAscWithDetailJson() {
        LocalDateTime t0 = LocalDateTime.of(2026, 8, 27, 13, 0, 0);
        ActorAiCallLog p = call(1L, "trace-9", "perception", 1, "success", 0, 0, 3, 1L, 2L, "action", t0);
        ActorAiCallLog a = call(2L, "trace-9", "ai_call", 1, "success", 60, 20, 200, 1L, 2L, "action", t0.plusSeconds(5));
        a.setDetailJson("{\"time\":\"2026-08-27T13:00:05\",\"status\":\"success\"}");
        when(aiCallLogRepository.findByTraceIdOrderByIdAsc("trace-9")).thenReturn(List.of(p, a));

        Map<String, Object> r = service.traceDetail("trace-9");
        assertEquals("trace-9", r.get("traceId"));
        List<?> steps = (List<?>) r.get("steps");
        assertEquals(2, steps.size());
        assertEquals("perception", ((Map<?, ?>) steps.get(0)).get("stepType"));
        assertNull(((Map<?, ?>) steps.get(0)).get("detailJson"), "非 AI 环节无 detail_json");
        assertEquals("ai_call", ((Map<?, ?>) steps.get(1)).get("stepType"));
        assertNotNull(((Map<?, ?>) steps.get(1)).get("detailJson"), "AI 环节应附带 detail_json");
    }

    /**
     * The latest N decision traces of one character: only that character's chains, filtered by characterId in the
     * repository, ordered by the latest chain time in descending order.
     */
    @Test
    void characterTracesReturnsRecentNChains() {
        LocalDateTime t0 = LocalDateTime.of(2026, 8, 27, 14, 0, 0);
        // The repository has already filtered on characterId=2 through the specification, so only the two chains of
        // character 2 come back here
        List<ActorAiCallLog> rows = List.of(
                call(6L, "trace-b", "ai_call", 1, "success", 10, 5, 80, 1L, 2L, "action", t0.plusSeconds(40)),
                call(5L, "trace-a", "event", 1, "success", 0, 0, 5, 1L, 2L, "action", t0.plusSeconds(30)),
                call(4L, "trace-a", "action", 1, "success", 0, 0, 8, 1L, 2L, "action", t0.plusSeconds(20)),
                call(3L, "trace-a", "ai_call", 1, "success", 50, 10, 100, 1L, 2L, "action", t0.plusSeconds(10))
        );
        when(aiCallLogRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(rows));
        when(npcDiagnosticsPort.characterOf(2L)).thenReturn(character(2L, "林晓"));

        Map<String, Object> r = service.characterTraces(2L, 10);
        assertEquals(2L, r.get("characterId"));
        assertEquals("林晓", r.get("characterName"));
        List<?> items = (List<?>) r.get("items");
        assertEquals(2, items.size(), "角色 2 只有两条链路");
        // Ordered by the latest chain time: trace-b, the most recent, comes first
        assertEquals("trace-b", ((Map<?, ?>) items.get(0)).get("traceId"));
        assertEquals("trace-a", ((Map<?, ?>) items.get(1)).get("traceId"));
    }

    /**
     * The limit applies: when a character has more than N chains, only the latest N are returned.
     */
    @Test
    void characterTracesRespectsLimit() {
        LocalDateTime t0 = LocalDateTime.of(2026, 8, 27, 15, 0, 0);
        List<ActorAiCallLog> rows = List.of(
                call(4L, "t-4", "ai_call", 1, "success", 1, 1, 10, 1L, 2L, "action", t0.plusSeconds(30)),
                call(3L, "t-3", "ai_call", 1, "success", 1, 1, 10, 1L, 2L, "action", t0.plusSeconds(20)),
                call(2L, "t-2", "ai_call", 1, "success", 1, 1, 10, 1L, 2L, "action", t0.plusSeconds(10)),
                call(1L, "t-1", "ai_call", 1, "success", 1, 1, 10, 1L, 2L, "action", t0)
        );
        when(aiCallLogRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(rows));

        Map<String, Object> r = service.characterTraces(2L, 2);
        List<?> items = (List<?>) r.get("items");
        assertEquals(2, items.size());
        assertEquals("t-4", ((Map<?, ?>) items.get(0)).get("traceId"));
        assertEquals("t-3", ((Map<?, ?>) items.get(1)).get("traceId"));
    }

    /**
     * Row-level filtering: the characterId filter is passed into the specification, a smoke check that rows come back
     * normally when the predicate is not null.
     */
    @Test
    void traceListSupportsCharacterFilter() {
        LocalDateTime t0 = LocalDateTime.of(2026, 8, 27, 16, 0, 0);
        List<ActorAiCallLog> rows = List.of(
                call(1L, null, "ai_call", 1, "success", 1, 1, 10, 1L, 2L, "dialog", t0)
        );
        when(aiCallLogRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(rows));

        Map<String, Object> r = service.traceList(null, 2L, null, null, null, null, null, 1, 20);
        List<?> items = (List<?>) r.get("items");
        assertEquals(1, items.size());
        assertTrue(((Map<?, ?>) items.get(0)).get("steps") instanceof List);
    }
}
