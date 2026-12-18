package com.holzyn.actor.domain.agent.learning;

import com.holzyn.actor.domain.debug.service.AiCallContext;
import com.holzyn.actor.domain.debug.service.AiCallTrace;
import com.holzyn.actor.domain.npc.profile.entity.ActorCharacter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for the learning component skeleton, which is the C2 interface plus an empty implementation, in the same
 * package domain/agent/learning.
 *
 * It verifies that all five methods of the C2 skeleton can be called without throwing, since the implementation is
 * empty and only records a trace; the real implementation was left to stage D (D1 F6 dynamic relationships and D2 F7
 * reflection).
 *
 * P0-2 leftover fix 1 of corrected the scheduleConsolidation guard: gameHour=null, which is the placeholder
 * call from the AgentRuntime decision chain, must return early and no longer trigger a reflection attempt for every
 * character, while a periodic call with a real gameHour opens and closes a separate reflection budget window around the
 * work, which is fix 2.
 */
class LearningServiceSkeletonTest {

    private LearningService service;

    @BeforeEach
    void setUp() {
        service = new LearningServiceSkeleton();
    }

    /** C2 skeleton: reflection, relationships, preference, ecology and periodic consolidation are all callable; the empty implementation throws nothing and stage D fills it in. */
    @Test
    void skeletonMethodsAreCallableWithoutException() {
        List<AiCallTrace> traces = new ArrayList<>();
        AiCallContext.setSink(traces::add);
        // the recordStep of the skeleton goes through AgentCallContext and TraceContextPort, and an unbound port is
        // a no-op; the sink capture only works once the real adapter is bound.
        com.holzyn.actor.domain.agent.context.AgentCallContext.bind(
                com.holzyn.actor.testsupport.ViewFixtures.traceContext());
        try {
            assertDoesNotThrow(() -> service.reflect("special:1", 100L));
            assertDoesNotThrow(() -> service.updateRelation(100L, "special:1", "special:2", 5, "共同行动"));
            assertDoesNotThrow(() -> service.updatePreference("special:1", "move", 1));
            assertDoesNotThrow(() -> service.snapshotEcosystem(100L, 100L));
            assertDoesNotThrow(() -> service.scheduleConsolidation(100L, 100L));
            // Every skeleton method records a trace through AgentCallContext.recordStep, which gives decision-chain
            // visibility (F19).
            assertEquals(5, traces.size(), "五个骨架调用各记一条 learning trace");
        } finally {
            AiCallContext.setSink(null);
            com.holzyn.actor.domain.agent.context.AgentCallContext.bind(null);
        }
    }

    /**
 * P0-2 leftover fix 1 of the placeholder call from the decision chain, gameHour=null, must return
     * early, with no character repository lookup, no budget window and no reflection triggered. This guards directly
     * against the defect where every round of the decision chain triggered a reflection attempt for every character and
     * the reflection budget was starved by the tick; the older guard, which only checked projectId==null, could not stop
     * the placeholder call.
     */
    @Test
    void scheduleConsolidationSkipsWhenGameHourNull() {
        LearningServiceSkeleton skeleton = new LearningServiceSkeleton();
        ReflectionService reflection = Mockito.mock(ReflectionService.class);
        com.holzyn.actor.shared.port.CharacterQueryPort characterQueryPort =
                Mockito.mock(com.holzyn.actor.shared.port.CharacterQueryPort.class);
        ReflectionTestUtils.setField(skeleton, "reflectionService", reflection);
        ReflectionTestUtils.setField(skeleton, "characterQueryPort", characterQueryPort);

        skeleton.scheduleConsolidation(100L, null);

        verify(characterQueryPort, never()).profilesOfProject(anyLong());
        verify(reflection, never()).openCycleBudget(anyLong());
        verify(reflection, never()).reflect(anyLong(), anyString(), Mockito.isNull());
    }

    /**
 * P0-2 leftover fixes 1 and 2 of a periodic call with a real gameHour must open and close a separate
     * reflection budget window around the work, with the floating budget computed by ReflectionService, and reflect on
     * each special NPC inside the loop.
     */
    @Test
    void scheduleConsolidationWithGameHourOpensAndClosesCycleBudget() {
        LearningServiceSkeleton skeleton = new LearningServiceSkeleton();
        ReflectionService reflection = Mockito.mock(ReflectionService.class);
        com.holzyn.actor.shared.port.CharacterQueryPort characterQueryPort =
                Mockito.mock(com.holzyn.actor.shared.port.CharacterQueryPort.class);
        com.holzyn.actor.shared.dto.character.CharacterProfileView special =
                com.holzyn.actor.testsupport.ViewFixtures.npc(1L, "特殊角色");
        com.holzyn.actor.shared.dto.character.CharacterProfileView common =
                com.holzyn.actor.testsupport.ViewFixtures.commonNpc(2L, "普通居民");
        when(characterQueryPort.profilesOfProject(100L)).thenReturn(List.of(special, common));
        when(reflection.reflect(100L, "npc:1", 50L)).thenReturn(true);
        ReflectionTestUtils.setField(skeleton, "reflectionService", reflection);
        ReflectionTestUtils.setField(skeleton, "characterQueryPort", characterQueryPort);

        skeleton.scheduleConsolidation(100L, 50L);

        verify(reflection).openCycleBudget(100L);
        verify(reflection).closeCycleBudget(100L);
        verify(reflection).reflect(100L, "npc:1", 50L);
        verify(reflection, never()).reflect(100L, "npc:2", 50L); // Ordinary characters are skipped.
    }
}

