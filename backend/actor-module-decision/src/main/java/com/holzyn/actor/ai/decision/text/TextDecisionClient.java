/*
 * Copyright (c) 2026 HONGYUN
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package com.holzyn.actor.ai.decision.text;

import com.holzyn.actor.ai.decision.DecisionAnswer;
import com.holzyn.actor.ai.decision.DecisionBatchSplitter;
import com.holzyn.actor.ai.decision.DecisionProperties;
import com.holzyn.actor.ai.decision.DecisionQuestion;
import com.holzyn.actor.ai.decision.DecisionResponse;
import com.holzyn.actor.ai.decision.DecisionState;
import com.holzyn.actor.shared.dto.ai.AiChatRequest;
import com.holzyn.actor.shared.dto.ai.AiChatResult;
import com.holzyn.actor.shared.dto.ai.AiProviderConfig;
import com.holzyn.actor.shared.dto.ai.AiUsageRecord;
import com.holzyn.actor.shared.dto.platform.PromptVars;
import com.holzyn.actor.shared.port.AiGateway;
import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.shared.port.PromptCatalog;
import com.holzyn.actor.shared.port.TraceContextPort;
import com.holzyn.actor.shared.port.UsageMeter;
import com.holzyn.actor.shared.port.platform.AiProviderPort;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * Text-model decision judge. It sends every decision state through the configured default text
 * provider and model, then normalizes the returned candidate scores into the existing
 * {@link DecisionResponse} contract.
 *
 * <p>The caller resolves the user and supplies the enriched state. This class owns batching,
 * prompt rendering, strict score validation, the text-only concurrency gate and usage accounting.
 * It never retries a decision and never falls back to another model.</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class TextDecisionClient {

    /** Prompt code and AI trace scene for the text decision route. */
    public static final String SCENE = "decision_text_judge";

    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** Conservative prompt-token estimate derived from characters for the text judge tokenizer. */
    private static final double ESTIMATED_CHARS_PER_TOKEN = 1.8;

    private final AiGateway chatGateway;
    private final AiProviderPort providerPort;
    private final PromptCatalog promptCatalog;
    private final DecisionProperties properties;
    private final IdentityPort currentUserProvider;
    private final UsageMeter usageMeter;
    private final TraceContextPort traceContextPort;

    private volatile Semaphore concurrencyGate;

    /**
     * Evaluate states in batches. Returns null on any provider, timeout, contract or parse failure;
     * callers treat null as a failed decision and use their existing fallback.
     */
    public DecisionResponse evaluate(Long userId, Long projectId, Long characterId, String scene,
                                     List<DecisionState> states) {
        if (states == null || states.isEmpty() || properties == null) {
            return null;
        }
        Long uid = userId == null ? currentUserProvider.currentUserId() : userId;
        if (uid == null) {
            log.warn("[Decision.Text] no user id, fail-closed: scene={}", scene);
            return null;
        }
        Semaphore gate = gate();
        boolean acquired;
        try {
            acquired = gate.tryAcquire(queueWaitMs(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.warn("[Decision.Text] concurrency wait interrupted: scene={}", scene);
            return null;
        }
        if (!acquired) {
            log.warn("[Decision.Text] concurrency gate full, fail-closed: scene={} permits={}",
                    scene, gatePermits());
            return null;
        }
        try {
            return inCallContext(characterId, () -> evaluateTraced(uid, projectId, characterId, scene, states));
        } finally {
            gate.release();
        }
    }

    private DecisionResponse evaluateTraced(Long userId, Long projectId, Long characterId,
                                            String scene, List<DecisionState> states) {
        try {
            AiProviderConfig provider = providerPort.textProvider(userId, projectId, null);
            if (provider == null || provider.id() == null || provider.model() == null
                    || provider.model().isBlank()) {
                log.warn("[Decision.Text] default text model unavailable: scene={}", scene);
                return null;
            }
            String sceneForPrompt = scene == null ? "" : scene;
            String system = promptCatalog.systemMessage(userId, projectId, SCENE, PromptVars.empty());
            String userBase = promptCatalog.render(userId, projectId, SCENE,
                    PromptVars.of("scene", sceneForPrompt, "input_json", ""));
            List<List<DecisionState>> batches = splitForPrompt(
                    DecisionBatchSplitter.split(states, properties), system, userBase);
            List<DecisionResponse> parts = new ArrayList<>();
            StringBuilder raw = new StringBuilder();
            for (List<DecisionState> batch : batches) {
                DecisionResponse part = judgeBatch(userId, projectId, characterId, scene, batch, provider, system);
                if (part == null) {
                    return null;
                }
                if (raw.length() > 0) {
                    raw.append('\n');
                }
                raw.append(part.raw() == null ? "" : part.raw());
                parts.add(part);
            }
            return parts.size() == 1 ? parts.get(0) : DecisionResponse.merged(parts, raw.toString());
        } catch (Exception e) {
            log.warn("[Decision.Text] call failed, fail-closed: scene={} reason={}", scene, e.getMessage());
            return null;
        }
    }

    private DecisionResponse judgeBatch(Long userId, Long projectId, Long characterId, String scene,
                                        List<DecisionState> batch, AiProviderConfig provider, String system) {
        String payload = payload(batch);
        String sceneForPrompt = scene == null ? "" : scene;
        String user = promptCatalog.render(userId, projectId, SCENE,
                PromptVars.of("scene", sceneForPrompt, "input_json", payload));
        AiChatRequest request = new AiChatRequest(provider.model(),
                List.of(new AiChatRequest.ChatMessage("system", system),
                        new AiChatRequest.ChatMessage("user", user)),
                promptCatalog.temperatureOf(SCENE), promptCatalog.maxOutputTokensOf(SCENE), true);
        long started = System.currentTimeMillis();
        AiChatResult result;
        try {
            result = chatGateway.chatCompletionJson(userId, projectId, provider.id(), request);
        } catch (Exception e) {
            log.warn("[Decision.Text] gateway call failed, fail-closed: scene={} reason={}",
                    scene, e.getMessage());
            return null;
        }
        long durationMs = System.currentTimeMillis() - started;
        recordUsage(userId, projectId, characterId, scene, provider.id(), result, durationMs);
        if (result == null || result.content() == null || result.content().isBlank()) {
            log.warn("[Decision.Text] empty response, fail-closed: scene={}", scene);
            return null;
        }
        DecisionResponse response = parse(result.content(), batch);
        if (response == null) {
            log.warn("[Decision.Text] invalid score response, fail-closed: scene={} model={} chars={}",
                    scene, result.model(), result.content().length());
            return null;
        }
        log.info("[Decision.Text] scene={} model={} states={} questions={} promptTokens={} "
                        + "completionTokens={} cacheHit={} cacheMiss={} durationMs={}",
                scene, result.model(), batch.size(), response.execution().questions(),
                result.promptTokens(), result.completionTokens(), result.cacheHitTokens(),
                result.cacheMissTokens(), durationMs);
        return response;
    }

    /**
     * Split an already contract-valid batch further so its estimated prompt plus the output budget
     * stays inside the default text model context. A single oversized state is still sent alone.
     */
    private List<List<DecisionState>> splitForPrompt(List<List<DecisionState>> batches,
                                                     String system, String userBase) {
        int budget = maxEstimatedPromptTokens();
        if (budget <= 0) {
            return batches;
        }
        List<List<DecisionState>> out = new ArrayList<>();
        for (List<DecisionState> batch : batches) {
            if (batch.size() == 1 || estimatedTokens(system, userBase, batch) <= budget) {
                out.add(batch);
                continue;
            }
            List<DecisionState> current = new ArrayList<>();
            for (DecisionState state : batch) {
                if (!current.isEmpty()) {
                    List<DecisionState> candidate = new ArrayList<>(current);
                    candidate.add(state);
                    if (estimatedTokens(system, userBase, candidate) > budget) {
                        out.add(List.copyOf(current));
                        current = new ArrayList<>();
                    }
                }
                current.add(state);
            }
            if (!current.isEmpty()) {
                out.add(List.copyOf(current));
            }
        }
        return out;
    }

    private static int estimatedTokens(String system, String userBase, List<DecisionState> batch) {
        long chars = (long) (system == null ? 0 : system.length())
                + (userBase == null ? 0 : userBase.length())
                + payload(batch).length();
        return (int) Math.min(Integer.MAX_VALUE, Math.ceil(chars / ESTIMATED_CHARS_PER_TOKEN));
    }

    private int maxEstimatedPromptTokens() {
        DecisionProperties.Text text = properties == null ? null : properties.getText();
        return text == null ? 0 : text.getMaxEstimatedPromptTokens();
    }

    /**
     * Build the dynamic part of the prompt in a stable field and candidate order.
     */
    static String payload(List<DecisionState> states) {
        ObjectNode root = MAPPER.createObjectNode();
        ArrayNode statesNode = root.putArray("states");
        for (DecisionState state : states) {
            ObjectNode stateNode = statesNode.addObject();
            stateNode.put("state_id", state.id());
            if (state.state() instanceof String text) {
                stateNode.put("situation", text);
            } else {
                stateNode.set("situation", MAPPER.valueToTree(state.state()));
            }
            ArrayNode questions = stateNode.putArray("questions");
            for (Map.Entry<String, DecisionQuestion> entry : state.questions().entrySet()) {
                DecisionQuestion question = entry.getValue();
                ObjectNode q = questions.addObject();
                q.put("qid", entry.getKey());
                q.put("type", question.type());
                q.put("instructions", question.instructions());
                switch (question.type()) {
                    case DecisionQuestion.TYPE_CHOICE -> {
                        ObjectNode candidates = q.putObject("candidates");
                        question.criteria().forEach(candidates::put);
                    }
                    case DecisionQuestion.TYPE_BOOLEAN -> {
                        ObjectNode candidates = q.putObject("candidates");
                        if (question.criteria() != null) {
                            candidates.put("false", question.criteria().get("false"));
                            candidates.put("true", question.criteria().get("true"));
                        } else {
                            candidates.put("false", "false");
                            candidates.put("true", "true");
                        }
                    }
                    case DecisionQuestion.TYPE_SCORE -> {
                        ArrayNode levels = q.putArray("levels");
                        question.scoreCriteria().forEach(levels::add);
                    }
                    default -> {
                        // DecisionQuestion rejects unknown types at construction.
                    }
                }
            }
        }
        return MAPPER.writeValueAsString(root);
    }

    /**
     * Parse and validate the score envelope, normalize every complete answer, and return the
     * existing response shape. Invalid or missing answers stay absent so the gate marks them failed.
     */
    static DecisionResponse parse(String content, List<DecisionState> states) {
        if (content == null || content.isBlank() || states == null || states.isEmpty()) {
            return null;
        }
        try {
            JsonNode root = MAPPER.readTree(extractJson(content.trim()));
            JsonNode scores = root == null ? null : root.get("scores");
            if (scores == null || !scores.isObject()) {
                return null;
            }
            Map<String, Map<String, DecisionAnswer>> answers = new LinkedHashMap<>();
            int questions = 0;
            int paths = 0;
            for (DecisionState state : states) {
                JsonNode stateScores = scores.get(state.id());
                if (stateScores == null || !stateScores.isObject()) {
                    continue;
                }
                Map<String, DecisionAnswer> byQid = new LinkedHashMap<>();
                for (Map.Entry<String, DecisionQuestion> entry : state.questions().entrySet()) {
                    String qid = entry.getKey();
                    DecisionQuestion question = entry.getValue();
                    List<String> keys = candidateKeys(question);
                    JsonNode answer = stateScores.get(qid);
                    Map<String, Double> distribution = DecisionQuestion.TYPE_SCORE.equals(question.type())
                            ? normalizeScore(answer, question.scoreCriteria())
                            : normalize(answer, keys);
                    if (distribution == null) {
                        continue;
                    }
                    byQid.put(qid, toAnswer(question.type(), distribution));
                    questions++;
                    paths += distribution.size();
                }
                if (!byQid.isEmpty()) {
                    answers.put(state.id(), byQid);
                }
            }
            if (answers.isEmpty()) {
                return null;
            }
            DecisionResponse.Execution execution = new DecisionResponse.Execution(
                    answers.size(), questions, paths, 1, 0, 1, "text-model", null, false);
            return new DecisionResponse(execution, answers, content);
        } catch (Exception e) {
            return null;
        }
    }

    private static List<String> candidateKeys(DecisionQuestion question) {
        return switch (question.type()) {
            case DecisionQuestion.TYPE_CHOICE -> List.copyOf(question.criteria().keySet());
            case DecisionQuestion.TYPE_BOOLEAN -> List.of("false", "true");
            case DecisionQuestion.TYPE_SCORE -> {
                List<String> keys = new ArrayList<>(question.scoreCriteria().size());
                for (int i = 0; i < question.scoreCriteria().size(); i++) {
                    keys.add(String.valueOf(i));
                }
                yield keys;
            }
            default -> List.of();
        };
    }

    private static Map<String, Double> normalize(JsonNode scores, List<String> keys) {
        if (scores == null || !scores.isObject() || keys.isEmpty() || scores.size() != keys.size()) {
            return null;
        }
        Map<String, Double> raw = new LinkedHashMap<>();
        double total = 0.0;
        for (String key : keys) {
            JsonNode value = scores.get(key);
            if (value == null || !value.isNumber()) {
                return null;
            }
            double score = value.asDouble();
            if (!Double.isFinite(score) || score < 0.0) {
                return null;
            }
            raw.put(key, score);
            total += score;
        }
        if (!Double.isFinite(total) || total <= 0.0) {
            return null;
        }
        Map<String, Double> out = new LinkedHashMap<>();
        for (Map.Entry<String, Double> entry : raw.entrySet()) {
            out.put(entry.getKey(), entry.getValue() / total);
        }
        return out;
    }

    /**
     * Score levels normally use string indices "0".."N-1". Some text models echo a level's leading
     * label instead; accept that spelling only when every key maps unambiguously to one level.
     */
    private static Map<String, Double> normalizeScore(JsonNode scores, List<String> levels) {
        if (scores == null || !scores.isObject() || levels == null || levels.isEmpty()
                || scores.size() != levels.size()) {
            return null;
        }
        int count = levels.size();
        double[] raw = new double[count];
        boolean[] seen = new boolean[count];
        for (var entry : scores.properties()) {
            int index = scoreIndex(entry.getKey(), levels);
            JsonNode value = entry.getValue();
            if (index < 0 || seen[index] || value == null || !value.isNumber()) {
                return null;
            }
            double score = value.asDouble();
            if (!Double.isFinite(score) || score < 0.0) {
                return null;
            }
            raw[index] = score;
            seen[index] = true;
        }
        double total = 0.0;
        for (int i = 0; i < count; i++) {
            if (!seen[i]) {
                return null;
            }
            total += raw[i];
        }
        if (!Double.isFinite(total) || total <= 0.0) {
            return null;
        }
        Map<String, Double> out = new LinkedHashMap<>();
        for (int i = 0; i < count; i++) {
            out.put(String.valueOf(i), raw[i] / total);
        }
        return out;
    }

    private static int scoreIndex(String key, List<String> levels) {
        if (key == null) {
            return -1;
        }
        String trimmed = key.trim();
        for (int i = 0; i < levels.size(); i++) {
            if (key.equals(String.valueOf(i))) {
                return i;
            }
        }
        for (int i = 0; i < levels.size(); i++) {
            String criterion = levels.get(i);
            if (criterion != null && criterion.trim().equalsIgnoreCase(trimmed)) {
                return i;
            }
        }
        int found = -1;
        for (int i = 0; i < levels.size(); i++) {
            String alias = leadingLabel(levels.get(i));
            if (alias != null && alias.equalsIgnoreCase(trimmed)) {
                if (found >= 0 && found != i) {
                    return -1;
                }
                found = i;
            }
        }
        return found;
    }

    private static String leadingLabel(String criterion) {
        String text = criterion == null ? "" : criterion.trim();
        if (text.isEmpty()) {
            return null;
        }
        int end = text.length();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (Character.isWhitespace(c) || c == '(' || c == '（' || c == ':' || c == '：'
                    || c == '—' || c == '、' || c == ',') {
                end = i;
                break;
            }
        }
        String alias = text.substring(0, end).trim();
        return alias.isEmpty() || alias.length() > 32 ? null : alias;
    }

    private static DecisionAnswer toAnswer(String type, Map<String, Double> probabilities) {
        if (DecisionQuestion.TYPE_BOOLEAN.equals(type)) {
            Double pTrue = probabilities.get("true");
            return new DecisionAnswer(type, probabilities, null, pTrue, null, null,
                    pTrue != null && pTrue >= 0.5);
        }
        if (DecisionQuestion.TYPE_SCORE.equals(type)) {
            double expected = 0.0;
            Integer level = null;
            double best = -1.0;
            for (Map.Entry<String, Double> entry : probabilities.entrySet()) {
                int index = Integer.parseInt(entry.getKey());
                expected += index * entry.getValue();
                if (entry.getValue() > best) {
                    best = entry.getValue();
                    level = index;
                }
            }
            return new DecisionAnswer(type, probabilities, null, null, expected, level, expected);
        }
        String top = null;
        double best = -1.0;
        for (Map.Entry<String, Double> entry : probabilities.entrySet()) {
            if (entry.getValue() > best) {
                best = entry.getValue();
                top = entry.getKey();
            }
        }
        return new DecisionAnswer(type, probabilities, top, null, null, null, top);
    }

    private void recordUsage(Long userId, Long projectId, Long characterId, String scene,
                             Long providerId, AiChatResult result, long durationMs) {
        if (result == null) {
            return;
        }
        try {
            usageMeter.record(new AiUsageRecord(userId, projectId, characterId,
                    result.providerId() == null ? providerId : result.providerId(), result.model(),
                    scene == null ? SCENE : scene, result.promptTokens(), result.completionTokens(),
                    result.cacheHitTokens(), result.cacheMissTokens(), (int) Math.min(Integer.MAX_VALUE, durationMs)));
        } catch (Exception e) {
            log.warn("[Decision.Text] usage accounting failed: scene={} reason={}", scene, e.getMessage());
        }
    }

    private <T> T inCallContext(Long characterId, Supplier<T> action) {
        if (traceContextPort == null) {
            return action.get();
        }
        Object[] out = new Object[1];
        traceContextPort.traceScope(SCENE, characterId, () -> out[0] = action.get());
        @SuppressWarnings("unchecked")
        T result = (T) out[0];
        return result;
    }

    private Semaphore gate() {
        Semaphore gate = concurrencyGate;
        if (gate == null) {
            synchronized (this) {
                if (concurrencyGate == null) {
                    concurrencyGate = new Semaphore(gatePermits(), true);
                }
                gate = concurrencyGate;
            }
        }
        return gate;
    }

    private int gatePermits() {
        DecisionProperties.Text text = properties == null ? null : properties.getText();
        return text == null ? 1 : Math.max(1, text.getMaxConcurrent());
    }

    private long queueWaitMs() {
        DecisionProperties.Text text = properties == null ? null : properties.getText();
        return text == null ? 0L : Math.max(0L, text.getQueueWaitMs());
    }

    private static String extractJson(String text) {
        String body = text;
        if (body.startsWith("```")) {
            int newline = body.indexOf('\n');
            if (newline > 0) {
                body = body.substring(newline + 1);
            }
            if (body.endsWith("```")) {
                body = body.substring(0, body.length() - 3);
            }
            body = body.trim();
        }
        int start = body.indexOf('{');
        int end = body.lastIndexOf('}');
        return start >= 0 && end > start ? body.substring(start, end + 1) : body;
    }
}
