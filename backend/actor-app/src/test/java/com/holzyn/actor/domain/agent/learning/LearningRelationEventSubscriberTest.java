package com.holzyn.actor.domain.agent.learning;

import com.holzyn.actor.domain.agent.event.WorldEventBus;
import com.holzyn.actor.domain.world.entity.ActorEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import com.holzyn.actor.shared.port.agent.SpaceDecisionPort;

/**
 * Unit tests for the subscriber that turns events into relationship affinity (D1 F6, domain/agent/learning).
 *
 * It verifies that the participating characters adjust each other's affinity in both directions, that action,
 * evolution and relation events are skipped to avoid double counting and self-triggering, the importance threshold
 * filter, and the character reference resolution.
 */
class LearningRelationEventSubscriberTest {

    private WorldEventBus worldEventBus;
    private SpaceDecisionPort spaceDecisionPort;
    private LearningRelationEventSubscriber subscriber;

    @BeforeEach
    void setUp() {
        worldEventBus = Mockito.mock(WorldEventBus.class);
        spaceDecisionPort = Mockito.mock(SpaceDecisionPort.class);
        subscriber = new LearningRelationEventSubscriber(worldEventBus);
        ReflectionTestUtils.setField(subscriber, "relationsEnabled", true);
        ReflectionTestUtils.setField(subscriber, "eventDelta", 1);
        ReflectionTestUtils.setField(subscriber, "eventImportanceThreshold", 2);
        // The relation delta of a pair is judged by the space decision port, which owns the magnitude and direction;
        // the subscriber only enumerates the pairs.
        ReflectionTestUtils.setField(subscriber, "spaceDecisionPort", spaceDecisionPort);
        com.holzyn.actor.testsupport.PortStubs.fill(subscriber);
    }

    private ActorEvent event(String kind, String characterIds, Integer importance) {
        ActorEvent e = new ActorEvent();
        e.setId(1L);
        e.setProjectId(100L);
        e.setKind(kind);
        e.setCharacterIds(characterIds);
        e.setImportance(importance);
        e.setTitle("城东庙会");
        return e;
    }

    /** An event with at least two participants hands every pair to the relation judge; three characters give three pairs. */
    @Test
    void onEventAppliesPairDeltasBothDirections() {
        subscriber.onEvent(event("world", "special:1,special:2,special:3", 3).toView());
        verify(spaceDecisionPort).evaluateRelationDeltaAsync(100L, "special:1", "special:2", "城东庙会", "", 1, null);
        verify(spaceDecisionPort).evaluateRelationDeltaAsync(100L, "special:1", "special:3", "城东庙会", "", 1, null);
        verify(spaceDecisionPort).evaluateRelationDeltaAsync(100L, "special:2", "special:3", "城东庙会", "", 1, null);
        verify(spaceDecisionPort, Mockito.times(3)).evaluateRelationDeltaAsync(any(), anyString(), anyString(),
                anyString(), anyString(), anyInt(), any());
    }

    /** Skips action events, because AgentActionService already hooks them and counting again would double the effect, and relation events, because they are the output of F6 itself, which would self-trigger. */
    @Test
    void onEventSkipsActionAndRelationKinds() {
        subscriber.onEvent(event("action", "special:1,special:2", 3).toView());
        subscriber.onEvent(event("relation", "special:1,special:2", 3).toView());
        verify(spaceDecisionPort, never()).evaluateRelationDeltaAsync(any(), anyString(), anyString(),
                anyString(), anyString(), anyInt(), any());
    }

    /** Importance below the threshold adjusts no affinity, so low-importance trivia does not disturb a relationship. */
    @Test
    void onEventSkipsLowImportance() {
        subscriber.onEvent(event("world", "special:1,special:2", 1).toView());
        verify(spaceDecisionPort, never()).evaluateRelationDeltaAsync(any(), anyString(), anyString(),
                anyString(), anyString(), anyInt(), any());
    }

    /** A single participant or none produces no pair. */
    @Test
    void onEventSkipsSingleParticipant() {
        subscriber.onEvent(event("world", "special:1", 3).toView());
        verify(spaceDecisionPort, never()).evaluateRelationDeltaAsync(any(), anyString(), anyString(),
                anyString(), anyString(), anyInt(), any());
    }

    /** Character reference resolution as pure static logic: a comma-separated list with whitespace trimmed. */
    @Test
    void parseRefsSplitsAndTrims() {
        assertEquals(List.of("special:1", "crowd:2"), LearningRelationEventSubscriber.parseRefs("special:1, crowd:2"));
        assertEquals(List.of(), LearningRelationEventSubscriber.parseRefs(null));
        assertEquals(List.of(), LearningRelationEventSubscriber.parseRefs(""));
        assertEquals(List.of(), LearningRelationEventSubscriber.parseRefs(" , "));
    }
}
