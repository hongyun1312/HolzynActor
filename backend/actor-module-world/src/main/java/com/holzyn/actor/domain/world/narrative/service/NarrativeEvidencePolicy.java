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

package com.holzyn.actor.domain.world.narrative.service;

import com.holzyn.actor.domain.world.narrative.entity.NarrativeBeat;
import com.holzyn.actor.domain.world.narrative.entity.NarrativeThread;
import com.holzyn.actor.shared.dto.world.WorldEventView;
import com.holzyn.actor.shared.util.DialogueFormat;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Deterministic evidence selection for the day story.
 *
 * <p>The beat is the spine. Only events that were attached to that beat, or that clearly overlap
 * its situation, survive; duplicate round representations and private thoughts never enter the
 * prompt.</p>
 */
public final class NarrativeEvidencePolicy {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final int MAX_EVIDENCE = 5;
    private static final Pattern WORD = Pattern.compile("[A-Za-z]{3,}|[\\p{IsHan}]{2,}");
    private static final Set<String> HIGH_KINDS = Set.of(
            "fact", "world", "event", "promise", "contract", "result", "outcome");
    private static final Set<String> HARD_NOISE_KINDS = Set.of(
            "relation", "crowd", "narrative", "narrative_climax");
    private static final Set<String> FAILED_STATUSES = Set.of(
            "failed", "error", "empty", "noop", "skipped", "cancelled", "canceled");
    private static final Set<String> STOP_WORDS = Set.of(
            "一个", "这个", "那个", "什么", "自己", "没有", "今日", "昨天", "明日", "事情", "地方",
            "时候", "已经", "还是", "只是", "不是", "他们", "她们", "我们", "你们", "可以", "因为",
            "所以", "但是", "然后", "如果", "还在", "都在", "这里", "那里", "起来", "出来", "过去",
            "下来", "一起", "一样", "有些", "有人", "没人", "正在", "开始", "the", "and", "for",
            "with", "from", "that", "this", "into", "about", "after", "before", "were", "was");

    private NarrativeEvidencePolicy() {
    }

    /**
     * Selects up to five evidence events, highest value first.
     *
     * @param events day events or events linked to the beat
     * @param beat current beat (may be null)
     * @param thread current thread (may be null)
     * @param limit configured evidence limit
     * @return selected events in presentation order
     */
    public static List<WorldEventView> select(List<WorldEventView> events, NarrativeBeat beat,
                                              NarrativeThread thread, int limit) {
        if (events == null || events.isEmpty()) {
            return List.of();
        }
        int cap = Math.max(1, Math.min(limit > 0 ? limit : MAX_EVIDENCE, MAX_EVIDENCE));
        Set<Long> linkedIds = parseIds(beat == null ? null : beat.getEvidenceEventIds());
        Set<String> keywords = keywordsOf(beat, thread);
        Set<String> targetRefs = csvSet(beat == null ? null : beat.getTargetRefs());
        String sceneName = beat == null ? null : trimToNull(beat.getSceneName());
        Long threadId = beat != null ? beat.getThreadId() : thread == null ? null : thread.getId();

        List<Ranked> ranked = new ArrayList<>();
        for (WorldEventView event : events) {
            if (event == null || event.id() == null || isNoise(event)) {
                continue;
            }
            JsonNode payload = payload(event);
            if (isFailedOrEmpty(event, payload)) {
                continue;
            }
            boolean linked = linkedIds.contains(event.id());
            int relevance = relevance(event, keywords);
            boolean action = "action".equalsIgnoreCase(event.kind());
            if (action && !linked && relevance == 0 && !hasResult(payload)) {
                continue;
            }
            if ("roleplay".equalsIgnoreCase(event.kind()) && !linked && relevance == 0) {
                continue;
            }
            int score = (linked ? 100 : 0)
                    + Math.min(12, relevance) * 2
                    + typeScore(event)
                    + (event.importance() == null ? 0 : event.importance() * 2)
                    + (hasResult(payload) ? 6 : 0);
            if (threadId != null && threadId.equals(longField(payload, "threadId"))) {
                score += 12;
            }
            if (sceneName != null && sceneName.equals(event.locationName())) {
                score += 4;
            }
            if (!targetRefs.isEmpty() && event.characterRefs() != null) {
                int shared = 0;
                for (String ref : event.characterRefs()) {
                    if (targetRefs.contains(ref)) {
                        shared++;
                    }
                }
                score += Math.min(4, shared * 2);
            }
            if (!linked && relevance == 0 && !hasResult(payload)) {
                continue;
            }
            ranked.add(new Ranked(event, score, roundGroupKey(event, payload), hasResult(payload)));
        }
        ranked.sort(Comparator.comparingInt(Ranked::score).reversed()
                .thenComparing((a, b) -> Long.compare(
                        b.event().id() == null ? 0L : b.event().id(),
                        a.event().id() == null ? 0L : a.event().id())));

        List<Ranked> uniqueByGroup = new ArrayList<>();
        Map<String, Ranked> byGroup = new LinkedHashMap<>();
        Set<String> seenText = new LinkedHashSet<>();
        for (Ranked candidate : ranked) {
            String groupKey = candidate.groupKey();
            if (groupKey != null && byGroup.containsKey(groupKey)) {
                continue;
            }
            if (groupKey != null) {
                byGroup.put(groupKey, candidate);
            }
            String textKey = contentKey(candidate.event());
            if (!textKey.isEmpty() && seenText.contains(textKey)) {
                continue;
            }
            if (!textKey.isEmpty()) {
                seenText.add(textKey);
            }
            uniqueByGroup.add(candidate);
        }
        List<Ranked> chosen = new ArrayList<>();
        for (Ranked candidate : uniqueByGroup) {
            if (chosen.size() >= cap) {
                break;
            }
            chosen.add(candidate);
        }
        if (!chosen.isEmpty() && chosen.stream().noneMatch(NarrativeEvidencePolicy::isProgress)) {
            Ranked progress = null;
            for (Ranked candidate : uniqueByGroup) {
                if (isProgress(candidate) && !chosen.contains(candidate)) {
                    progress = candidate;
                    break;
                }
            }
            if (progress != null) {
                chosen.remove(chosen.size() - 1);
                chosen.add(progress);
            }
        }
        List<WorldEventView> out = new ArrayList<>();
        for (Ranked candidate : chosen) {
            out.add(candidate.event());
        }
        return out;
    }

    /**
     * Public text of an event without stage action or private thoughts.
     *
     * @param event event or null
     * @return readable text
     */
    public static String cleanEvidenceText(WorldEventView event) {
        if (event == null) {
            return "";
        }
        String title = event.title() == null ? "" : event.title().trim();
        String content = event.content() == null ? "" : event.content().trim();
        if (isDialogueKind(event) && !content.isEmpty()) {
            String speech = DialogueFormat.speechOnly(content);
            if (!speech.isBlank()) {
                return speech;
            }
            String stripped = content.replaceAll("【[^】]*】|\\[[^\\]]*\\]", "").trim();
            if (!stripped.isBlank()) {
                return stripped;
            }
            return title;
        }
        return content.isBlank() ? title : content;
    }

    /**
     * Parses a comma separated id column.
     *
     * @param csv raw ids
     * @return ids
     */
    public static Set<Long> parseIds(String csv) {
        Set<Long> out = new LinkedHashSet<>();
        if (csv == null || csv.isBlank()) {
            return out;
        }
        for (String part : csv.split(",")) {
            try {
                out.add(Long.parseLong(part.trim()));
            } catch (NumberFormatException ignored) {
                // Malformed ids are ignored; the valid ones still identify evidence.
            }
        }
        return out;
    }

    private static boolean isNoise(WorldEventView event) {
        String kind = event.kind() == null ? "" : event.kind().toLowerCase(Locale.ROOT);
        String source = event.source() == null ? "" : event.source().toLowerCase(Locale.ROOT);
        String sourceKey = event.sourceKey() == null ? "" : event.sourceKey();
        if (HARD_NOISE_KINDS.contains(kind)) {
            return true;
        }
        if ("director".equals(source) || "narrative".equals(source)) {
            return true;
        }
        return sourceKey.startsWith("narrative:");
    }

    private static boolean isDialogueKind(WorldEventView event) {
        String kind = event.kind() == null ? "" : event.kind().toLowerCase(Locale.ROOT);
        return "dialog".equals(kind) || "dialogue".equals(kind) || "roleplay".equals(kind)
                || "autonomous_chat".equals(kind);
    }

    private static boolean isFailedOrEmpty(WorldEventView event, JsonNode payload) {
        if ((event.title() == null || event.title().isBlank())
                && (event.content() == null || event.content().isBlank())) {
            return true;
        }
        if (payload == null) {
            return false;
        }
        if (payload.has("success") && payload.get("success").isBoolean() && !payload.get("success").asBoolean()) {
            return true;
        }
        if (truthy(payload, "failed") || truthy(payload, "empty") || truthy(payload, "skipped")) {
            return true;
        }
        String status = textField(payload, "status", "resultStatus", "outcomeStatus");
        if (status != null && FAILED_STATUSES.contains(status.toLowerCase(Locale.ROOT))) {
            return true;
        }
        JsonNode result = payload.get("result");
        if (result != null && result.isString()) {
            String value = result.asText("").trim().toLowerCase(Locale.ROOT);
            return value.isEmpty() || FAILED_STATUSES.contains(value) || "null".equals(value)
                    || "none".equals(value);
        }
        return false;
    }

    private static boolean hasResult(JsonNode payload) {
        if (payload == null) {
            return false;
        }
        if (truthy(payload, "progress") || truthy(payload, "result") || truthy(payload, "payoff")) {
            return true;
        }
        for (String field : List.of("result", "outcome", "payoff", "progress")) {
            JsonNode node = payload.get(field);
            if (node == null || node.isNull()) {
                continue;
            }
            if (node.isString()) {
                String value = node.asText("").trim();
                if (!value.isEmpty() && !FAILED_STATUSES.contains(value.toLowerCase(Locale.ROOT))
                        && !"none".equalsIgnoreCase(value) && !"null".equalsIgnoreCase(value)) {
                    return true;
                }
            } else if (node.isArray() || node.isObject()) {
                if (!node.isEmpty()) {
                    return true;
                }
            } else if (node.isBoolean() && node.asBoolean()) {
                return true;
            }
        }
        return false;
    }

    private static int typeScore(WorldEventView event) {
        String kind = event.kind() == null ? "" : event.kind().toLowerCase(Locale.ROOT);
        if (HIGH_KINDS.contains(kind)) {
            return 10;
        }
        return switch (kind) {
            case "dialog", "dialogue" -> 6;
            case "world_frame" -> 5;
            case "roleplay", "autonomous_chat" -> 3;
            case "action" -> 1;
            default -> 2;
        };
    }

    private static int relevance(WorldEventView event, Set<String> keywords) {
        if (keywords.isEmpty()) {
            return 0;
        }
        String haystack = (event.title() == null ? "" : event.title()) + " "
                + (event.content() == null ? "" : event.content()) + " "
                + (event.locationName() == null ? "" : event.locationName());
        String lower = haystack.toLowerCase(Locale.ROOT);
        int hits = 0;
        for (String keyword : keywords) {
            if (lower.contains(keyword)) {
                hits++;
            }
        }
        return hits;
    }

    private static Set<String> keywordsOf(NarrativeBeat beat, NarrativeThread thread) {
        StringBuilder raw = new StringBuilder();
        if (thread != null) {
            raw.append(' ').append(thread.getTitle()).append(' ').append(thread.getPremise())
                    .append(' ').append(thread.getStakes());
        }
        if (beat != null) {
            raw.append(' ').append(beat.getIntent()).append(' ').append(beat.getObstacle())
                    .append(' ').append(beat.getTurnHint()).append(' ').append(beat.getStakes())
                    .append(' ').append(beat.getPayoffCondition()).append(' ').append(beat.getSceneName());
        }
        Set<String> out = new LinkedHashSet<>();
        Matcher matcher = WORD.matcher(raw.toString().toLowerCase(Locale.ROOT));
        while (matcher.find()) {
            String token = matcher.group();
            if (token.matches("[a-z]+")) {
                if (!STOP_WORDS.contains(token)) {
                    out.add(token);
                }
                continue;
            }
            if (token.length() <= 8 && !STOP_WORDS.contains(token)) {
                out.add(token);
            }
            int size = Math.min(3, token.length());
            for (int i = 0; i + size <= token.length(); i++) {
                String gram = token.substring(i, i + size);
                if (!STOP_WORDS.contains(gram)) {
                    out.add(gram);
                }
            }
        }
        return out;
    }

    private static String roundGroupKey(WorldEventView event, JsonNode payload) {
        String sourceKey = event.sourceKey();
        if (sourceKey != null) {
            String[] parts = sourceKey.split(":");
            if (parts.length >= 5 && "roleplay".equals(parts[0]) && "round".equals(parts[1])) {
                return "round:" + parts[3] + ":" + parts[4];
            }
            if (parts.length >= 5 && "dialog".equals(parts[0]) && "auto".equals(parts[1])) {
                return "round:" + parts[3] + ":" + parts[4];
            }
            if (parts.length >= 5 && "diffusion".equals(parts[0])) {
                return "diffusion:" + parts[1] + ":" + parts[2] + ":" + parts[3];
            }
        }
        if (payload != null) {
            String conv = textField(payload, "conversationId", "convId", "sessionId");
            String round = textField(payload, "roundIndex", "round", "beat");
            if (conv != null && round != null) {
                return "round:" + conv + ":" + round;
            }
        }
        return null;
    }

    private static String contentKey(WorldEventView event) {
        String text = cleanEvidenceText(event);
        String normalized = text.replaceAll("[\\s\\p{Punct}，。；：！？、「」『』（）〈〉《》—…·]", "")
                .toLowerCase(Locale.ROOT);
        if (normalized.length() > 24) {
            return normalized.substring(0, 24);
        }
        return normalized;
    }

    private static boolean isProgress(Ranked candidate) {
        WorldEventView event = candidate.event();
        String kind = event.kind() == null ? "" : event.kind().toLowerCase(Locale.ROOT);
        if (candidate.hasResult()) {
            return true;
        }
        return HIGH_KINDS.contains(kind) || "dialog".equals(kind) || "dialogue".equals(kind)
                || "world_frame".equals(kind);
    }

    private static JsonNode payload(WorldEventView event) {
        if (event.payloadJson() == null || event.payloadJson().isBlank()) {
            return null;
        }
        try {
            JsonNode node = MAPPER.readTree(event.payloadJson());
            return node != null && node.isObject() ? node : null;
        } catch (Exception e) {
            return null;
        }
    }

    private static boolean truthy(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value != null && value.isBoolean() && value.asBoolean();
    }

    private static String textField(JsonNode node, String... names) {
        if (node == null) {
            return null;
        }
        for (String name : names) {
            JsonNode value = node.get(name);
            if (value != null && (value.isString() || value.isNumber())) {
                String text = value.asText("");
                if (!text.isBlank()) {
                    return text.trim();
                }
            }
        }
        return null;
    }

    private static Long longField(JsonNode node, String name) {
        if (node == null) {
            return null;
        }
        JsonNode value = node.get(name);
        return value != null && value.isNumber() ? value.asLong() : null;
    }

    private static Set<String> csvSet(String csv) {
        Set<String> out = new LinkedHashSet<>();
        if (csv == null || csv.isBlank()) {
            return out;
        }
        for (String part : csv.split(",")) {
            String value = part.trim();
            if (!value.isEmpty()) {
                out.add(value);
            }
        }
        return out;
    }

    private static String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private record Ranked(WorldEventView event, int score, String groupKey, boolean hasResult) {
    }
}
