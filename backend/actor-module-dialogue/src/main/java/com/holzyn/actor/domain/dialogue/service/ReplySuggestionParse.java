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

package com.holzyn.actor.domain.dialogue.service;

import com.holzyn.actor.domain.dialogue.vo.ReplySuggestionVO;
import lombok.extern.slf4j.Slf4j;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Parser and filter for generated player reply candidates.
 *
 * <p>The model is asked for three options, one per direction, but prompt compliance is never
 * assumed. This class normalises the text, drops anything that cannot be spoken by the player
 * (thought markers, speaker prefixes, third-person narration, over-long lines) and guarantees at
 * most one option carries an action line.
 *
 * <p>An over-long option is dropped rather than truncated: a line that has to be squinted at is
 * worse than one option fewer. Fewer than two usable options means the whole batch failed, so the
 * caller stores nothing and stays silent.
 *
 * <p>The class is stateless and holds no Spring dependency, so the filter rules are unit-testable
 * without a context.
 */
@Slf4j
public final class ReplySuggestionParse {

    /** Hard cap for one option; longer lines are dropped, never clipped. */
    public static final int MAX_OPTION_CHARS = 60;

    /** Direction codes; the index is also the fallback order. */
    public static final String TONE_ADVANCE = "advance";
    public static final String TONE_PROBE = "probe";
    public static final String TONE_RETREAT = "retreat";
    public static final List<String> TONES = List.of(TONE_ADVANCE, TONE_PROBE, TONE_RETREAT);

    /** How many options one batch may carry. */
    public static final int MAX_OPTIONS = 3;

    /** Below this count the batch is treated as unusable. */
    public static final int MIN_OPTIONS = 2;

    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** Prefixes that turn a line into narration about the player instead of words by the player. */
    private static final List<String> NARRATION_PREFIXES = List.of(
            "他说", "她说", "他问", "她问", "他答", "她答", "他想", "她想", "玩家说", "玩家问");

    /** Characters that mark a colon-bearing line as speech rather than a "Name:" prefix. */
    private static final List<String> SPEECH_MARKERS = List.of(
            "我", "你", "他", "她", "它", "说", "想", "问", "答", "道", "这", "那", "就", "不", "要");

    private static final List<String[]> QUOTE_PAIRS = List.of(
            new String[]{"\"", "\""}, new String[]{"'", "'"},
            new String[]{"“", "”"}, new String[]{"「", "」"}, new String[]{"『", "』"});

    private ReplySuggestionParse() {
    }

    /**
     * Parse, filter and normalise one model answer.
     *
     * @param raw               raw model output (JSON is expected; plain lines are tolerated)
     *
     * @param recentPlayerLines lines the player already said, used to drop repeats
     *
     * @return usable options in tone order, or an empty list when fewer than two survive
     */
    public static List<ReplySuggestionVO.Option> parse(String raw, Collection<String> recentPlayerLines) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        String body = stripFence(raw);
        List<ToneText> candidates = readJson(body);
        if (candidates.isEmpty()) {
            candidates = readLines(body);
        }
        return filter(candidates, recentPlayerLines);
    }

    /**
     * Serialise options for storage.
     *
     * @param options filtered options
     *
     * @return JSON array, or an empty string when there is nothing to store
     */
    public static String toJson(List<ReplySuggestionVO.Option> options) {
        if (options == null || options.isEmpty()) {
            return "";
        }
        try {
            ObjectNode root = MAPPER.createObjectNode();
            ArrayNode arr = root.putArray("options");
            for (ReplySuggestionVO.Option o : options) {
                ObjectNode n = arr.addObject();
                n.put("tone", o.tone());
                n.put("text", o.text());
            }
            return MAPPER.writeValueAsString(root);
        } catch (Exception e) {
            log.warn("[候选回复] 序列化失败: {}", e.getMessage());
            return "";
        }
    }

    /**
     * Read a stored batch back.
     *
     * @param json stored JSON (either {@code {"options":[...]}} or a bare array)
     *
     * @return options as stored, or an empty list
     */
    public static List<ReplySuggestionVO.Option> fromJson(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        List<ReplySuggestionVO.Option> out = new ArrayList<>();
        try {
            JsonNode root = MAPPER.readTree(json);
            JsonNode arr = root != null && root.isArray() ? root : root == null ? null : root.get("options");
            if (arr == null || !arr.isArray()) {
                return List.of();
            }
            for (JsonNode n : arr) {
                String text = n.path("text").asText("");
                if (!text.isBlank()) {
                    out.add(new ReplySuggestionVO.Option(n.path("tone").asText(""), text));
                }
            }
        } catch (Exception e) {
            log.warn("[候选回复] 读取已存批次失败: {}", e.getMessage());
            return List.of();
        }
        return out;
    }

    // ==================== 解析 ====================

    /** Strip a Markdown code fence so a fenced JSON answer still parses. */
    private static String stripFence(String raw) {
        String s = raw.trim();
        if (!s.startsWith("```")) {
            return s;
        }
        int firstLine = s.indexOf('\n');
        int lastFence = s.lastIndexOf("```");
        if (firstLine < 0 || lastFence <= firstLine) {
            return s;
        }
        return s.substring(firstLine + 1, lastFence).trim();
    }

    /** Parse the JSON shape; returns an empty list when the text is not JSON. */
    private static List<ToneText> readJson(String body) {
        List<ToneText> out = new ArrayList<>();
        try {
            JsonNode root = MAPPER.readTree(body);
            JsonNode arr = root == null ? null : root.isArray() ? root : root.get("options");
            if (arr == null || !arr.isArray()) {
                return out;
            }
            for (JsonNode n : arr) {
                if (n.isTextual()) {
                    out.add(new ToneText("", n.asText("")));
                } else if (n.isObject()) {
                    out.add(new ToneText(n.path("tone").asText(""), n.path("text").asText("")));
                }
            }
        } catch (Exception e) {
            // Not JSON at all: the caller falls back to plain lines.
            return out;
        }
        return out;
    }

    /** Fallback: one option per non-empty line (models sometimes answer the list without JSON). */
    private static List<ToneText> readLines(String body) {
        List<ToneText> out = new ArrayList<>();
        for (String line : body.split("\\R")) {
            String t = line.trim();
            if (!t.isEmpty() && !t.startsWith("{") && !t.startsWith("[")) {
                out.add(new ToneText("", t));
            }
        }
        return out;
    }

    // ==================== 过滤 ====================

    /** Apply every rule and return the surviving options in tone order. */
    private static List<ReplySuggestionVO.Option> filter(List<ToneText> candidates,
                                                         Collection<String> recentPlayerLines) {
        Set<String> playerKeys = new HashSet<>();
        if (recentPlayerLines != null) {
            for (String line : recentPlayerLines) {
                playerKeys.add(keyOf(line));
            }
        }
        Set<String> seen = new HashSet<>();
        Set<String> usedTones = new LinkedHashSet<>();
        List<ReplySuggestionVO.Option> out = new ArrayList<>();
        boolean actionUsed = false;
        for (ToneText c : candidates) {
            if (out.size() >= MAX_OPTIONS) {
                break;
            }
            String text = normalise(c.text());
            if (text.isEmpty()) {
                continue;
            }
            List<String> lines = splitLines(text);
            if (lines.isEmpty()) {
                continue;
            }
            boolean actionLine = isActionLine(lines.get(0));
            String speech;
            boolean hasAction = false;
            if (lines.size() == 1) {
                // An action-only option is not something the player can say, so it is useless.
                if (actionLine) {
                    continue;
                }
                speech = lines.get(0);
            } else if (lines.size() == 2 && actionLine && !isActionLine(lines.get(1))) {
                speech = lines.get(1);
                hasAction = true;
            } else {
                // Three lines or two speech lines: the model drifted into prose.
                continue;
            }
            if (speech.length() > MAX_OPTION_CHARS || lines.get(0).length() > MAX_OPTION_CHARS) {
                continue;
            }
            if (containsThoughtMarker(text) || looksLikeNarration(speech) || hasSpeakerPrefix(speech)) {
                continue;
            }
            String key = keyOf(speech);
            if (key.isEmpty() || seen.contains(key) || playerKeys.contains(key)) {
                continue;
            }
            if (hasAction && actionUsed) {
                // Only one option per batch may carry a movement; the rest keep the spoken line.
                text = speech;
                hasAction = false;
            }
            seen.add(key);
            if (hasAction) {
                actionUsed = true;
            }
            String tone = toneFor(c.tone(), usedTones);
            usedTones.add(tone);
            out.add(new ReplySuggestionVO.Option(tone, text));
        }
        return out.size() >= MIN_OPTIONS ? out : List.of();
    }

    /** Trim, drop list markers and unwrap one layer of quotes. */
    private static String normalise(String text) {
        if (text == null) {
            return "";
        }
        String s = text.trim();
        s = s.replaceAll("^\\s*(?:[-*•]|\\d+[.)])\\s+", "");
        s = s.replaceAll("^\\*\\*|\\*\\*$", "");
        for (String[] pair : QUOTE_PAIRS) {
            if (s.length() > pair[0].length() + pair[1].length()
                    && s.startsWith(pair[0]) && s.endsWith(pair[1])) {
                s = s.substring(pair[0].length(), s.length() - pair[1].length()).trim();
                break;
            }
        }
        return s.trim();
    }

    /** Split into trimmed, non-empty lines. */
    private static List<String> splitLines(String text) {
        List<String> out = new ArrayList<>();
        for (String line : text.split("\\R")) {
            String t = line.trim();
            if (!t.isEmpty()) {
                out.add(t);
            }
        }
        return out;
    }

    /** Whole-line action marker: full-width or half-width parentheses around the line. */
    private static boolean isActionLine(String line) {
        String t = line.trim();
        return t.length() >= 2
                && ((t.startsWith("（") && t.endsWith("）")) || (t.startsWith("(") && t.endsWith(")")));
    }

    /** Thought markers belong to the character's inner voice, never to a spoken option. */
    private static boolean containsThoughtMarker(String text) {
        return text.contains("【") || text.contains("】");
    }

    /** Reject third-person narration such as "他说: ..." */
    private static boolean looksLikeNarration(String text) {
        for (String p : NARRATION_PREFIXES) {
            if (text.startsWith(p)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Reject a speaker prefix like "阿岚：..." — the client renders the line as the player's own.
     *
     * <p>Only a short, name-like head counts. A spoken line can legitimately carry a colon
     * ("我想说：不必了。"), so a head containing a pronoun or a speech verb is kept as speech.
     */
    private static boolean hasSpeakerPrefix(String text) {
        int colon = indexOfColon(text);
        if (colon <= 0) {
            return false;
        }
        String head = text.substring(0, colon).trim();
        if (head.isEmpty() || head.length() > 4) {
            return false;
        }
        if (head.contains(" ") || head.contains("，") || head.contains("。")) {
            return false;
        }
        for (String marker : SPEECH_MARKERS) {
            if (head.contains(marker)) {
                return false;
            }
        }
        return true;
    }

    /** First colon position (half or full width), or -1. */
    private static int indexOfColon(String text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '：' || c == ':') {
                return i;
            }
        }
        return -1;
    }

    /** Normalisation used only for duplicate detection: punctuation, spaces, case and action lines removed. */
    private static String keyOf(String text) {
        if (text == null) {
            return "";
        }
        String s = text.replaceAll("（[^）]*）|\\([^)]*\\)", " ").toLowerCase();
        return s.replaceAll("[\\p{Punct}\\s，。！？、；：“”‘’（）【】「」]", "").trim();
    }

    /** Keep the model's tone when usable, otherwise take the first unused one by order. */
    private static String toneFor(String rawTone, Set<String> used) {
        String t = rawTone == null ? "" : rawTone.trim().toLowerCase();
        if (TONES.contains(t) && !used.contains(t)) {
            return t;
        }
        for (String candidate : TONES) {
            if (!used.contains(candidate)) {
                return candidate;
            }
        }
        return TONE_ADVANCE;
    }

    /** One raw option before filtering. */
    private record ToneText(String tone, String text) {
    }
}
