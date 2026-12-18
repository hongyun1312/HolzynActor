package com.holzyn.actor.ai.decision.text;

import com.holzyn.actor.ai.decision.DecisionAnswer;
import com.holzyn.actor.ai.decision.DecisionProperties;
import com.holzyn.actor.ai.decision.DecisionQuestion;
import com.holzyn.actor.ai.decision.DecisionResponse;
import com.holzyn.actor.ai.decision.DecisionState;
import com.holzyn.actor.shared.dto.ai.AiChatRequest;
import com.holzyn.actor.shared.dto.ai.AiChatResult;
import com.holzyn.actor.shared.dto.ai.AiProviderConfig;
import com.holzyn.actor.shared.dto.ai.AiUsageRecord;
import com.holzyn.actor.shared.port.AiGateway;
import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.shared.port.PromptCatalog;
import com.holzyn.actor.shared.port.TraceContextPort;
import com.holzyn.actor.shared.port.UsageMeter;
import com.holzyn.actor.shared.port.platform.AiProviderPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TextDecisionClientTest {

    private AiGateway gateway;
    private AiProviderPort providerPort;
    private PromptCatalog catalog;
    private UsageMeter usageMeter;
    private TraceContextPort traceContextPort;
    private DecisionProperties properties;
    private TextDecisionClient client;

    @BeforeEach
    void setUp() {
        gateway = mock(AiGateway.class);
        providerPort = mock(AiProviderPort.class);
        catalog = mock(PromptCatalog.class);
        usageMeter = mock(UsageMeter.class);
        traceContextPort = mock(TraceContextPort.class);
        IdentityPort identity = mock(IdentityPort.class);
        when(identity.currentUserId()).thenReturn(1L);
        when(catalog.systemMessage(any(), any(), eq(TextDecisionClient.SCENE), any())).thenReturn("system");
        when(catalog.render(any(), any(), eq(TextDecisionClient.SCENE), any())).thenReturn("judge prompt");
        when(catalog.temperatureOf(TextDecisionClient.SCENE)).thenReturn(0.3);
        when(catalog.maxOutputTokensOf(TextDecisionClient.SCENE)).thenReturn(3072);
        when(providerPort.textProvider(1L, 10L, null))
                .thenReturn(new AiProviderConfig(7L, "https://text.example/v1", "key", "text-model", true));
        doAnswer(inv -> {
            Runnable action = inv.getArgument(2);
            action.run();
            return null;
        }).when(traceContextPort).traceScope(any(), any(), any());
        properties = new DecisionProperties();
        client = new TextDecisionClient(gateway, providerPort, catalog, properties, identity, usageMeter, traceContextPort);
    }

    @Test
    void normalizesChoiceBooleanAndScoreAndRecordsUsage() {
        when(gateway.chatCompletionJson(eq(1L), eq(10L), eq(7L), any(AiChatRequest.class)))
                .thenReturn(new AiChatResult("""
                        {"scores":{"s1":{
                          "action":{"rest":1,"chat":3},
                          "willing":{"false":1,"true":3},
                          "mood":{"0":1,"1":3}}}}
                        """, "text-model", 100, 50, 150, 30, 70, 7L));

        DecisionResponse response = client.evaluate(1L, 10L, 22L, "crowd_decision", states());

        assertNotNull(response);
        DecisionAnswer action = response.answerOf("s1", "action");
        assertEquals(0.25, action.probabilityOf("rest"), 1e-9);
        assertEquals(0.75, action.probabilityOf("chat"), 1e-9);
        assertTrue(action.normalized());
        DecisionAnswer willing = response.answerOf("s1", "willing");
        assertEquals(0.75, willing.pTrue(), 1e-9);
        assertTrue(willing.normalized());
        DecisionAnswer mood = response.answerOf("s1", "mood");
        assertEquals(0.75, mood.score(), 1e-9);
        assertEquals(1, mood.level());
        assertEquals("text-model", response.execution().device());

        ArgumentCaptor<AiChatRequest> request = ArgumentCaptor.forClass(AiChatRequest.class);
        verify(gateway).chatCompletionJson(eq(1L), eq(10L), eq(7L), request.capture());
        assertEquals("text-model", request.getValue().model());
        assertTrue(request.getValue().jsonMode());
        assertEquals("system", request.getValue().messages().get(0).content());
        assertEquals("judge prompt", request.getValue().messages().get(1).content());
        verify(providerPort).textProvider(1L, 10L, null);
        verify(traceContextPort).traceScope(eq(TextDecisionClient.SCENE), eq(22L), any());

        ArgumentCaptor<AiUsageRecord> usage = ArgumentCaptor.forClass(AiUsageRecord.class);
        verify(usageMeter).record(usage.capture());
        assertEquals("crowd_decision", usage.getValue().scene());
        assertEquals(100, usage.getValue().tokenIn());
        assertEquals(50, usage.getValue().tokenOut());
        assertEquals(30, usage.getValue().cacheHitTokens());
        assertEquals(70, usage.getValue().cacheMissTokens());
    }

    @Test
    void invalidAnswerIsDroppedWithoutRetryAndValidSiblingsSurvive() {
        when(gateway.chatCompletionJson(eq(1L), eq(10L), eq(7L), any(AiChatRequest.class)))
                .thenReturn(new AiChatResult("""
                        {"scores":{"s1":{"action":{"rest":1},"willing":{"false":1,"true":0},"mood":{"0":1,"1":1,"2":2}}}}
                        """, "text-model", 100, 50, 150, null, null, 7L));

        DecisionResponse response = client.evaluate(1L, 10L, 22L, "crowd_decision", states());
        assertNotNull(response);
        assertNull(response.answerOf("s1", "action"));
        assertNotNull(response.answerOf("s1", "willing"));
        verify(gateway).chatCompletionJson(eq(1L), eq(10L), eq(7L), any(AiChatRequest.class));
    }

    @Test
    void missingOrNegativeCandidateRejected() {
        assertNull(TextDecisionClient.parse(
                "{\"scores\":{\"s1\":{\"action\":{\"chat\":3}}}}\n", choiceOnlyStates()));
        assertNull(TextDecisionClient.parse(
                "{\"scores\":{\"s1\":{\"action\":{\"rest\":-1,\"chat\":3}}}}\n", choiceOnlyStates()));
        assertNull(TextDecisionClient.parse(
                "{\"scores\":{\"s1\":{\"action\":{\"rest\":0,\"chat\":0}}}}\n", choiceOnlyStates()));
        assertNull(TextDecisionClient.parse(
                "{\"scores\":{\"s1\":{\"action\":{\"rest\":1,\"chat\":3,\"extra\":2}}}}\n", choiceOnlyStates()));
    }

    @Test
    void promptPayloadPreservesStateQuestionAndCandidateOrder() {
        String payload = TextDecisionClient.payload(states());

        assertTrue(payload.indexOf("\"state_id\":\"s1\"") > 0);
        assertTrue(payload.indexOf("\"qid\":\"action\"") < payload.indexOf("\"qid\":\"willing\""));
        assertTrue(payload.indexOf("\"rest\"") < payload.indexOf("\"chat\""));
        assertTrue(payload.contains("\"levels\":[\"low\",\"high\"]"));
        assertFalse(payload.contains("null"));
    }

    @Test
    void acceptsScoreLevelLabelsOnlyWhenUnambiguous() {
        DecisionResponse labels = TextDecisionClient.parse(
                "{\"scores\":{\"s1\":{\"mood\":{\"low\":1,\"high\":3}}}}", states());
        assertNotNull(labels);
        DecisionAnswer mood = labels.answerOf("s1", "mood");
        assertEquals(0.25, mood.probabilityOf("0"), 1e-9);
        assertEquals(0.75, mood.probabilityOf("1"), 1e-9);
        assertEquals(0.75, mood.score(), 1e-9);
        assertEquals(1, mood.level());

        Map<String, DecisionQuestion> ambiguousQuestions = new LinkedHashMap<>();
        ambiguousQuestions.put("mood", DecisionQuestion.score("Mood level?",
                List.of("high (first)", "high (second)")));
        List<DecisionState> ambiguous = List.of(
                DecisionState.text("s1", "A quiet afternoon.", ambiguousQuestions));
        assertNull(TextDecisionClient.parse(
                "{\"scores\":{\"s1\":{\"mood\":{\"high\":1,\"high (second)\":3}}}}", ambiguous));
        assertNull(TextDecisionClient.parse(
                "{\"scores\":{\"s1\":{\"mood\":{\"low\":1,\"high\":3}}}}", ambiguous));
    }

    @Test
    void splitsOversizedPromptIntoSmallerBatchesAndMergesAnswers() {
        properties.getText().setMaxEstimatedPromptTokens(300);
        int count = 6;
        AtomicInteger calls = new AtomicInteger();
        when(gateway.chatCompletionJson(eq(1L), eq(10L), eq(7L), any(AiChatRequest.class)))
                .thenAnswer(inv -> {
                    calls.incrementAndGet();
                    return new AiChatResult(allChoiceScores(count), "text-model", 100, 50, 150, 30, 70, 7L);
                });

        DecisionResponse response = client.evaluate(1L, 10L, 22L, "micro_decision", largeStates(count));

        assertNotNull(response);
        assertTrue(calls.get() >= 3, "prompt budget must force several smaller requests");
        assertEquals(count, response.answers().size());
        for (int i = 0; i < count; i++) {
            assertNotNull(response.answerOf("s" + i, "action"));
        }
        ArgumentCaptor<AiChatRequest> requests = ArgumentCaptor.forClass(AiChatRequest.class);
        verify(gateway, times(calls.get())).chatCompletionJson(eq(1L), eq(10L), eq(7L), requests.capture());
        assertEquals(count, response.execution().questions());
    }

    private static String allChoiceScores(int count) {
        StringBuilder json = new StringBuilder("{\"scores\":{");
        for (int i = 0; i < count; i++) {
            if (i > 0) {
                json.append(',');
            }
            json.append("\"s").append(i).append("\":{\"action\":{\"rest\":1,\"chat\":3}}");
        }
        return json.append("}}").toString();
    }

    private static List<DecisionState> largeStates(int count) {
        List<DecisionState> list = new java.util.ArrayList<>();
        for (int i = 0; i < count; i++) {
            Map<String, String> candidates = new LinkedHashMap<>();
            candidates.put("rest", "rest for a while");
            candidates.put("chat", "talk to someone");
            Map<String, DecisionQuestion> questions = new LinkedHashMap<>();
            questions.put("action", DecisionQuestion.choice("What happens next?", candidates));
            list.add(DecisionState.text("s" + i, "x".repeat(400), questions));
        }
        return list;
    }

    private static List<DecisionState> states() {
        Map<String, DecisionQuestion> questions = new LinkedHashMap<>();
        Map<String, String> candidates = new LinkedHashMap<>();
        candidates.put("rest", "rest for a while");
        candidates.put("chat", "talk to someone");
        questions.put("action", DecisionQuestion.choice("What happens next?", candidates));
        questions.put("willing", DecisionQuestion.bool("Is she willing?", "no", "yes"));
        questions.put("mood", DecisionQuestion.score("Mood level?", List.of("low", "high")));
        return List.of(DecisionState.text("s1", "A quiet afternoon.", questions));
    }

    private static List<DecisionState> choiceOnlyStates() {
        Map<String, String> candidates = new LinkedHashMap<>();
        candidates.put("rest", "rest for a while");
        candidates.put("chat", "talk to someone");
        Map<String, DecisionQuestion> questions = new LinkedHashMap<>();
        questions.put("action", DecisionQuestion.choice("What happens next?", candidates));
        return List.of(DecisionState.text("s1", "A quiet afternoon.", questions));
    }
}
