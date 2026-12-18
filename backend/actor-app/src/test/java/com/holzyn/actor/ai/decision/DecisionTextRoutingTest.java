package com.holzyn.actor.ai.decision;

import com.holzyn.actor.ai.decision.gate.DecisionGate;
import com.holzyn.actor.ai.decision.gate.DecisionGateProperties;
import com.holzyn.actor.ai.decision.local.DecisionLocalStore;
import com.holzyn.actor.ai.decision.text.TextDecisionClient;
import com.holzyn.actor.shared.dto.ai.AiProviderConfig;
import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.shared.port.ai.AiTracePort;
import com.holzyn.actor.shared.port.TraceContextPort;
import com.holzyn.actor.shared.port.platform.AiProviderPort;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DecisionTextRoutingTest {

    @Test
    void automaticallyUsesTextRouteWhenNoDecisionEndpointOrDecisionModelExists() {
        DecisionProperties properties = new DecisionProperties();
        properties.setEnabled(false);
        properties.setBaseUrl("");
        DecisionLocalStore localStore = mock(DecisionLocalStore.class);
        when(localStore.readSelection()).thenReturn(new DecisionLocalStore.Selection());
        DecisionAvailability availability = mock(DecisionAvailability.class);
        when(availability.configuredModel()).thenReturn(null);
        when(availability.hasDefaultTextModel()).thenReturn(true);
        IdentityPort identity = mock(IdentityPort.class);
        when(identity.currentUserId()).thenReturn(1L);
        TextDecisionClient textClient = mock(TextDecisionClient.class);
        when(textClient.evaluate(eq(1L), eq(10L), eq(2L), eq("crowd_decision"), any()))
                .thenReturn(booleanResponse());
        DecisionCallClient client = new DecisionCallClient(mock(AiTracePort.class), mock(TraceContextPort.class));
        ReflectionTestUtils.setField(client, "properties", properties);
        ReflectionTestUtils.setField(client, "localStore", localStore);
        ReflectionTestUtils.setField(client, "currentUserProvider", identity);
        client.setAvailability(availability);
        client.setTextDecisionClient(textClient);

        assertTrue(client.usesTextModel());
        assertEquals("text", client.mode());
        assertTrue(client.isEnabled());
        assertNotNull(client.evaluateOnce(1L, 10L, 2L, "crowd_decision", states()));
        verify(textClient).evaluate(eq(1L), eq(10L), eq(2L), eq("crowd_decision"), any());
    }

    @Test
    void explicitTextSelectionWinsOverConfiguredDecisionModel() {
        DecisionProperties properties = new DecisionProperties();
        properties.setEnabled(false);
        properties.setBaseUrl("");
        DecisionLocalStore localStore = mock(DecisionLocalStore.class);
        DecisionLocalStore.Selection selection = new DecisionLocalStore.Selection();
        selection.setMode("text");
        selection.setUpdatedAt("now");
        when(localStore.readSelection()).thenReturn(selection);
        DecisionAvailability availability = mock(DecisionAvailability.class);
        when(availability.configuredModel()).thenReturn(
                new AiProviderConfig(9L, "https://decision.example/v1", "key", "local-eval", false));
        when(availability.hasDefaultTextModel()).thenReturn(true);
        DecisionCallClient client = new DecisionCallClient(mock(AiTracePort.class), mock(TraceContextPort.class));
        ReflectionTestUtils.setField(client, "properties", properties);
        ReflectionTestUtils.setField(client, "localStore", localStore);
        client.setAvailability(availability);

        assertEquals("text", client.mode());
        assertTrue(client.usesTextModel());
        assertTrue(client.isEnabled());
    }

    @Test
    void explicitLocalSelectionKeepsFailClosedInsteadOfSilentlyUsingText() {
        DecisionProperties properties = new DecisionProperties();
        properties.setEnabled(false);
        properties.setBaseUrl("");
        DecisionLocalStore localStore = mock(DecisionLocalStore.class);
        DecisionLocalStore.Selection selection = new DecisionLocalStore.Selection();
        selection.setMode("local");
        selection.setUpdatedAt("now");
        when(localStore.readSelection()).thenReturn(selection);
        DecisionAvailability availability = mock(DecisionAvailability.class);
        when(availability.hasDefaultTextModel()).thenReturn(true);
        TextDecisionClient textClient = mock(TextDecisionClient.class);
        DecisionCallClient client = new DecisionCallClient(mock(AiTracePort.class), mock(TraceContextPort.class));
        ReflectionTestUtils.setField(client, "properties", properties);
        ReflectionTestUtils.setField(client, "localStore", localStore);
        client.setAvailability(availability);
        client.setTextDecisionClient(textClient);

        assertEquals("local", client.mode());
        assertFalse(client.usesTextModel());
        assertFalse(client.isEnabled());
        verify(textClient, never()).evaluate(any(), any(), any(), any(), any());
    }

    @Test
    void textModeSkipsLegacyEscalationAndAdoptsDistribution() {
        DecisionGateProperties gateProperties = new DecisionGateProperties();
        DecisionGateProperties.SceneConfig scene = new DecisionGateProperties.SceneConfig();
        scene.setEnabled(true);
        scene.setSampling("argmax");
        scene.getEscalation().setEnabled(true);
        scene.getEscalation().setTop1Prob(0.9);
        gateProperties.getScenes().put("social_willingness", scene);
        DecisionCallClient decisionClient = mock(DecisionCallClient.class);
        when(decisionClient.isEnabled()).thenReturn(true);
        when(decisionClient.usesTextModel()).thenReturn(true);
        when(decisionClient.evaluateOnce(any(), any(), any(), eq("social_willingness"), any()))
                .thenReturn(booleanResponse());
        IdentityPort identity = mock(IdentityPort.class);
        when(identity.currentUserId()).thenReturn(1L);
        DecisionGate gate = new DecisionGate();
        ReflectionTestUtils.setField(gate, "properties", gateProperties);
        ReflectionTestUtils.setField(gate, "decisionClient", decisionClient);
        ReflectionTestUtils.setField(gate, "currentUserProvider", identity);
        Map<String, DecisionQuestion> questions = new LinkedHashMap<>();
        questions.put("willing", DecisionQuestion.bool("Is she willing?"));
        DecisionState state = DecisionState.json("s1", Map.of("k", "v"), questions);

        DecisionGate.BooleanOutcome outcome = gate.booleanDecision(1L, 2L, "social_willingness", state, "willing");

        assertTrue(outcome.adopted());
        assertEquals(DecisionGate.DISP_ADOPTED, outcome.disposition());
        assertTrue(outcome.value());
    }

    @Test
    void availabilityCachesDefaultTextLookupAndInvalidates() {
        DecisionProperties properties = new DecisionProperties();
        @SuppressWarnings("unchecked")
        ObjectProvider<AiProviderPort> providers = mock(ObjectProvider.class);
        @SuppressWarnings("unchecked")
        ObjectProvider<IdentityPort> identities = mock(ObjectProvider.class);
        AiProviderPort port = mock(AiProviderPort.class);
        IdentityPort identity = mock(IdentityPort.class);
        when(providers.getIfAvailable()).thenReturn(port);
        when(identities.getIfAvailable()).thenReturn(identity);
        when(identity.currentUserId()).thenReturn(1L);
        when(port.textProvider(1L, null, null))
                .thenReturn(new AiProviderConfig(7L, "https://text.example/v1", "key", "text-model", true));
        DecisionAvailability availability = new DecisionAvailability(properties, providers, identities);

        assertTrue(availability.hasDefaultTextModel());
        assertEquals("text-model", availability.defaultTextModel().model());
        availability.invalidate();
        assertTrue(availability.hasDefaultTextModel());
        verify(port, times(2)).textProvider(anyLong(), any(), any());
    }

    private static DecisionState state() {
        Map<String, DecisionQuestion> questions = new LinkedHashMap<>();
        questions.put("willing", DecisionQuestion.bool("Is she willing?"));
        return DecisionState.text("s1", "A quiet afternoon.", questions);
    }

    private static List<DecisionState> states() {
        return List.of(state());
    }

    private static DecisionResponse booleanResponse() {
        Map<String, Double> probs = new LinkedHashMap<>();
        probs.put("false", 0.45);
        probs.put("true", 0.55);
        DecisionAnswer answer = new DecisionAnswer("boolean", probs, null, 0.55, null, null, true);
        Map<String, DecisionAnswer> answers = new LinkedHashMap<>();
        answers.put("willing", answer);
        Map<String, Map<String, DecisionAnswer>> states = new LinkedHashMap<>();
        states.put("s1", answers);
        return new DecisionResponse(new DecisionResponse.Execution(1, 1, 1, 1, 0, 1, "text-model", null, false),
                states, "{}");
    }
}
