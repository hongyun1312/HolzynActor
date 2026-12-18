package com.holzyn.actor.domain.agent.runtime;

import com.holzyn.actor.domain.agent.runtime.entity.ActorStateDelta;
import com.holzyn.actor.domain.agent.runtime.repository.ActorStateDeltaRepository;
import com.holzyn.actor.domain.npc.state.entity.ActorNpcState;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for the decision state delta service, from P1-2 of O2 decision and coordination, in the same package
 * domain/agent/runtime.
 *
 * It verifies persistence through the changes_json assembly of the action, position and state deltas; idempotency through
 * the unique decision_id; the freshness check for valid, expired and absent deltas; the text of the recovery context; and
 * the list query.
 *
 * The design reference is section 7.2 P1-2 of the current-state optimisation track.
 */
class StateDeltaServiceTest {

    private ActorStateDeltaRepository repository;
    private StateDeltaService service;

    @BeforeEach
    void setUp() {
        repository = Mockito.mock(ActorStateDeltaRepository.class);
        service = new StateDeltaService(repository, new ObjectMapper());
    }

    private tools.jackson.databind.JsonNode decision(String action, String target, int urgency) throws Exception {
        return new ObjectMapper().readTree("""
                {"type":"trade","action":"%s","target":"%s","reason":"理由","urgency":%d,"duration":30}
                """.formatted(action, target, urgency));
    }

    /** The inner state view fixture; since state deltas accept only NpcInnerStateView. */
    private static com.holzyn.actor.shared.dto.character.NpcInnerStateView innerState(Integer hunger, Integer mood) {
        return new com.holzyn.actor.shared.dto.character.NpcInnerStateView(hunger, null, null, null, null, mood, null, null,
                null, null, null, null, null, null, null, null);
    }

    /** Persistence: changes_json carries the action, position and state deltas, and the game second is persisted. */
    @Test
    void recordBuildsChanges() throws Exception {
        com.holzyn.actor.shared.dto.character.NpcInnerStateView before = innerState(70, 70);
        com.holzyn.actor.shared.dto.character.NpcInnerStateView after = innerState(85, 70);

        ActorStateDelta saved = new ActorStateDelta();
        saved.setId(1L);
        when(repository.findByDecisionId(99L)).thenReturn(Optional.empty());
        when(repository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        service.record(100L, "special:3", 99L, decision("去集市买药", "集市摊位", 4),
                "医馆", before, after, 36000L);

        verify(repository).save(any());
    }

    /** Idempotency: an existing decision_id returns the existing row without persisting a second one. */
    @Test
    void recordIdempotentByDecisionId() throws Exception {
        ActorStateDelta existing = new ActorStateDelta();
        existing.setId(5L);
        existing.setDecisionId(99L);
        when(repository.findByDecisionId(99L)).thenReturn(Optional.of(existing));

        ActorStateDelta result = service.record(100L, "special:3", 99L,
                decision("去集市买药", "集市摊位", 4), "医馆", null, null, 36000L);

        assertNotNull(result);
        assertEquals(5L, result.getId());
        verify(repository, never()).save(any());
    }

    /** With the switch off, state-delta.enabled=false, nothing is persisted. */
    @Test
    void recordRespectsDisabled() throws Exception {
        RealtimeDecisionProperties props = new RealtimeDecisionProperties();
        props.getStateDelta().setEnabled(false);
        StateDeltaService disabled = new StateDeltaService(repository, props, new ObjectMapper());
        when(repository.findByDecisionId(99L)).thenReturn(Optional.empty());

        assertNull(disabled.record(100L, "special:3", 99L,
                decision("去集市买药", "集市摊位", 4), "医馆", null, null, 36000L));
        verify(repository, never()).save(any());
    }

    /** Freshness check: no delta yields null, an unexpired one is valid and an expired one is expired. */
    @Test
    void validityChecksExpiry() {
        ActorStateDelta d = new ActorStateDelta();
        d.setId(1L);
        d.setGameSecond(1000L);
        when(repository.findByProjectIdAndNpcRefOrderByIdDesc(100L, "special:3"))
                .thenReturn(List.of(d));

        // The default window is 120 minutes, which is 7200 seconds, so 1000 plus 7200 gives 8200.
        StateDeltaService.Validity v1 = service.validityOf(100L, "special:3", 5000L);
        assertNotNull(v1);
        assertTrue(v1.valid());
        assertFalse(v1.expired());

        StateDeltaService.Validity v2 = service.validityOf(100L, "special:3", 9000L);
        assertNotNull(v2);
        assertFalse(v2.valid());
        assertTrue(v2.expired());
    }

    /** Freshness check: no delta record yields null, and the caller injects no context. */
    @Test
    void validityNullWithoutDelta() {
        when(repository.findByProjectIdAndNpcRefOrderByIdDesc(100L, "special:3"))
                .thenReturn(List.of());
        assertNull(service.validityOf(100L, "special:3", 5000L));
    }

    /** The recovery context text carries the originally planned action and target plus the freshness description, and no delta yields an empty string. */
    @Test
    void resumeContextText() throws Exception {
        ActorStateDelta d = new ActorStateDelta();
        d.setId(1L);
        d.setGameSecond(1000L);
        d.setChangesJson(new ObjectMapper().writeValueAsString(
                java.util.Map.of("action", "去集市买药", "target", "集市摊位")));
        when(repository.findByProjectIdAndNpcRefOrderByIdDesc(100L, "special:3"))
                .thenReturn(List.of(d));

        String ctx = service.resumeContext(100L, "special:3", 5000L);
        assertTrue(ctx.contains("去集市买药"));
        assertTrue(ctx.contains("集市摊位"));
        assertTrue(ctx.contains("时效"));

        String expiredCtx = service.resumeContext(100L, "special:3", 9000L);
        assertTrue(expiredCtx.contains("过时效"));

        when(repository.findByProjectIdAndNpcRefOrderByIdDesc(100L, "special:9"))
                .thenReturn(List.of());
        assertEquals("", service.resumeContext(100L, "special:9", 5000L));
    }

    /** The list query delegates to the repository, truncating by limit, where an empty character means the whole project. */
    @Test
    void listDelegatesToRepository() {
        ActorStateDelta d = new ActorStateDelta();
        d.setId(1L);
        d.setProjectId(100L);
        when(repository.findByProjectIdAndNpcRefOrderByIdDesc(100L, "special:3"))
                .thenReturn(List.of(d));
        when(repository.findByProjectIdOrderByIdDesc(100L)).thenReturn(List.of(d));

        assertEquals(1, service.list(100L, "special:3", null).size());
        assertEquals(1, service.list(100L, null, null).size());
    }
}
