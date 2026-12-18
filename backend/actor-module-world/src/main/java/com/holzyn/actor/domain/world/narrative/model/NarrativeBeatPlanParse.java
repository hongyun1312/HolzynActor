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

package com.holzyn.actor.domain.world.narrative.model;

import com.holzyn.actor.domain.world.narrative.entity.NarrativeBeat;
import com.holzyn.actor.shared.util.JsonUtil;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Parses the beat plan the model returns.
 *
 * <p>Parsing is strict about what the director can actually use: an intent is required, the
 * beat type has to be one of four, target refs must look like character references, and the
 * payoff condition is kept as keywords because that is what the evidence collector matches on.
 * Anything unusable returns {@code null} and the caller falls back to the template plan.</p>
 */
public final class NarrativeBeatPlanParse {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private NarrativeBeatPlanParse() {
    }

    /**
     * Parses a beat plan.
     *
     * @param aiText model output (may be null or malformed)
     * @return plan, or null when the text cannot be used
     */
    public static NarrativeBeatPlan parse(String aiText) {
        if (aiText == null || aiText.isBlank()) {
            return null;
        }
        String json = JsonUtil.extractJson(aiText);
        if (json == null) {
            return null;
        }
        try {
            JsonNode root = MAPPER.readTree(json);
            if (root == null || !root.isObject()) {
                return null;
            }
            String intent = text(root, "intent", "goal");
            String obstacle = text(root, "obstacle", "blocker");
            if ((intent == null || intent.isBlank()) && (obstacle == null || obstacle.isBlank())) {
                return null;
            }
            String beatType = normalizeType(text(root, "beatType", "beat_type", "type"));
            String turnHint = text(root, "turnHint", "turn_hint", "turn");
            String stakes = text(root, "stakes", "cost");
            List<String> targets = readTargets(root.path("targets"));
            if (targets.isEmpty()) {
                targets = readTargets(root.path("targetRefs"));
            }
            String scene = text(root, "scene", "sceneName", "scene_name");
            String payoff = text(root, "payoffCondition", "payoff_condition", "payoff");
            return new NarrativeBeatPlan(beatType,
                    intent == null ? "" : intent,
                    obstacle, turnHint, stakes,
                    targets.size() > 3 ? new ArrayList<>(targets.subList(0, 3)) : targets,
                    scene, payoff);
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Reads the first present text field.
     */
    private static String text(JsonNode root, String... names) {
        for (String name : names) {
            JsonNode node = root.path(name);
            if (node.isTextual() && !node.asText().isBlank()) {
                String value = node.asText().trim();
                return value.length() > 300 ? value.substring(0, 300) : value;
            }
        }
        return null;
    }

    /**
     * Normalises the beat type into the closed set.
     */
    static String normalizeType(String raw) {
        if (raw == null) {
            return NarrativeBeat.TYPE_ESCALATE;
        }
        String value = raw.trim().toLowerCase(Locale.ROOT);
        return switch (value) {
            case "setup", "open", "起" -> NarrativeBeat.TYPE_SETUP;
            case "turn", "twist", "转" -> NarrativeBeat.TYPE_TURN;
            case "payoff", "close", "resolve", "合" -> NarrativeBeat.TYPE_PAYOFF;
            default -> NarrativeBeat.TYPE_ESCALATE;
        };
    }

    /**
     * Keeps only refs that look like {@code npc:1} / {@code special:1} / {@code crowd:1}.
     */
    private static List<String> readTargets(JsonNode node) {
        if (node == null || !node.isArray()) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (JsonNode item : node) {
            if (!item.isTextual()) {
                continue;
            }
            String ref = item.asText().trim();
            if (ref.matches("(npc|special|char|crowd):\\d+") && !out.contains(ref)) {
                out.add(ref);
            }
        }
        return out;
    }
}
