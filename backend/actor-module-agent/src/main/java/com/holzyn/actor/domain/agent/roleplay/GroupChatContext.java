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

package com.holzyn.actor.domain.agent.roleplay;

import com.holzyn.actor.shared.dto.dialogue.ConversationTurnView;
import com.holzyn.actor.shared.util.DialogueFormat;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * Pure derivation of the model-facing group chat window and budget.
 *
 * <p>Storage and UI keep the complete thread. Only the prompt sees the current scene, bounded by
 * the configured message and character budgets. Private thoughts are never replayed into history.</p>
 */
public final class GroupChatContext {

    public static final int DEFAULT_MAX_TURNS = 60;
    public static final int DEFAULT_MAX_CHARS = 8_000;
    public static final int DEFAULT_GOAL_MAX_CHARS = 800;
    public static final int DEFAULT_MEMORY_MAX_CHARS = 1_500;

    private GroupChatContext() {
    }

    /**
     * Turns since the latest episode-closing system message; all turns when no marker exists.
     *
     * @param turns complete conversation turns
     * @return current scene turns
     */
    public static List<ConversationTurnView> currentEpisode(List<ConversationTurnView> turns) {
        if (turns == null || turns.isEmpty()) {
            return List.of();
        }
        int start = 0;
        for (int i = turns.size() - 1; i >= 0; i--) {
            if (isClosingSystem(turns.get(i))) {
                start = i + 1;
                break;
            }
        }
        return new ArrayList<>(turns.subList(start, turns.size()));
    }

    /**
     * Bounded suffix of the current scene; always keeps the newest turn.
     *
     * @param turns scene turns
     * @param maxTurns message ceiling
     * @param maxChars character ceiling
     * @return bounded turns, oldest first
     */
    public static List<ConversationTurnView> window(List<ConversationTurnView> turns, int maxTurns, int maxChars) {
        if (turns == null || turns.isEmpty()) {
            return List.of();
        }
        int turnCap = maxTurns > 0 ? maxTurns : DEFAULT_MAX_TURNS;
        int charCap = maxChars > 0 ? maxChars : DEFAULT_MAX_CHARS;
        List<ConversationTurnView> chosen = new ArrayList<>();
        int chars = 0;
        for (int i = turns.size() - 1; i >= 0 && chosen.size() < turnCap; i--) {
            ConversationTurnView turn = turns.get(i);
            if (turn == null) {
                continue;
            }
            int cost = costOf(turn);
            if (!chosen.isEmpty() && chars + cost > charCap) {
                break;
            }
            chosen.add(turn);
            chars += cost;
        }
        List<ConversationTurnView> out = new ArrayList<>(chosen.size());
        for (int i = chosen.size() - 1; i >= 0; i--) {
            out.add(chosen.get(i));
        }
        return out;
    }

    /**
     * Shared reply/scheduling window: episode boundary first, then the turn/character budget.
     *
     * @param all complete turns
     * @param maxTurns message ceiling
     * @param maxChars character ceiling
     * @return model-facing turns
     */
    public static List<ConversationTurnView> currentSceneWindow(List<ConversationTurnView> all,
                                                               int maxTurns, int maxChars) {
        return window(currentEpisode(all), maxTurns, maxChars);
    }

    /**
     * Whether a turn is an episode-closing narration rather than a leave notice.
     *
     * @param turn turn
     * @return true for a system narration wrapped in parentheses
     */
    public static boolean isClosingSystem(ConversationTurnView turn) {
        if (turn == null || !"system".equals(turn.role()) || turn.content() == null) {
            return false;
        }
        String text = turn.content().trim();
        return text.startsWith("（") || text.startsWith("(");
    }

    /**
     * Removes private thoughts while keeping public speech and actions.
     *
     * @param content stored reply text
     * @return text safe to place in history
     */
    public static String stripThoughts(String content) {
        if (content == null || content.isBlank()) {
            return "";
        }
        List<DialogueFormat.Segment> segments = DialogueFormat.parse(content);
        if (segments.isEmpty()) {
            return content.trim();
        }
        StringBuilder out = new StringBuilder();
        for (DialogueFormat.Segment segment : segments) {
            if (segment == null || segment.kind() == DialogueFormat.Kind.THOUGHT) {
                continue;
            }
            if (out.length() > 0) {
                out.append('\n');
            }
            if (segment.kind() == DialogueFormat.Kind.ACTION) {
                out.append('(').append(segment.text()).append(')');
            } else {
                out.append(segment.text());
            }
        }
        return out.toString().trim();
    }

    /**
     * Private thought segments carried by one stored reply.
     *
     * @param content stored reply text
     * @return thought texts
     */
    public static List<String> internalThoughts(String content) {
        if (content == null || content.isBlank()) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (DialogueFormat.Segment segment : DialogueFormat.parse(content)) {
            if (segment != null && segment.kind() == DialogueFormat.Kind.THOUGHT
                    && !segment.text().isBlank()) {
                out.add(segment.text().trim());
            }
        }
        return out;
    }

    /**
     * Completed private thoughts of one speaker anywhere in the conversation. The guard spans
     * episode breaks because a closing narration is still inside the same conversation.
     *
     * @param turns complete conversation turns
     * @param characterId speaker id
     * @return that speaker's earlier thoughts, oldest first
     */
    public static List<String> ownThoughtsInConversation(List<ConversationTurnView> turns, Long characterId) {
        if (turns == null || turns.isEmpty() || characterId == null) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (ConversationTurnView turn : turns) {
            if (turn != null && characterId.equals(turn.characterId())
                    && "assistant".equals(turn.role()) && "done".equals(turn.status())) {
                out.addAll(internalThoughts(turn.content()));
            }
        }
        return out;
    }

    /**
     * Stable watermark of the history state used to key the scheduling single-flight.
     *
     * @param turns turns
     * @return watermark string
     */
    public static String historyWatermark(List<ConversationTurnView> turns) {
        if (turns == null || turns.isEmpty()) {
            return "empty";
        }
        ConversationTurnView last = turns.get(turns.size() - 1);
        return turns.size() + ":" + (last == null ? "null" : last.id()) + ":"
                + (last == null ? "null" : last.status()) + ":"
                + (last == null ? 0 : Objects.hash(last.characterId(), last.content()));
    }

    /**
     * Caps the goal section and memory/knowledge block while keeping the goal first.
     *
     * @param context rendered memory context
     * @param goalMaxChars goal budget
     * @param memoryMaxChars total memory budget
     * @return bounded context
     */
    public static String budgetContext(String context, int goalMaxChars, int memoryMaxChars) {
        if (context == null || context.isBlank()) {
            return "";
        }
        int goalCap = goalMaxChars > 0 ? goalMaxChars : DEFAULT_GOAL_MAX_CHARS;
        int memoryCap = memoryMaxChars > 0 ? memoryMaxChars : DEFAULT_MEMORY_MAX_CHARS;
        StringBuilder goal = new StringBuilder();
        StringBuilder rest = new StringBuilder();
        boolean inGoal = false;
        for (String line : context.split("\\R", -1)) {
            String trimmed = line.trim();
            if (trimmed.matches("^【[^】]{1,30}】.*$")) {
                inGoal = trimmed.startsWith("【Current goal】");
            }
            StringBuilder target = inGoal ? goal : rest;
            if (target.length() > 0) {
                target.append('\n');
            }
            target.append(line);
        }
        String goalText = capText(goal.toString().trim(), Math.min(goalCap, memoryCap));
        String restText = capText(rest.toString().trim(), Math.max(0, memoryCap - goalText.length()));
        if (goalText.isEmpty()) {
            return capText(restText, memoryCap);
        }
        if (restText.isEmpty()) {
            return goalText;
        }
        return goalText + "\n" + restText;
    }

    /**
     * Truncates text at a line or sentence boundary near the cap.
     *
     * @param text text
     * @param max max characters
     * @return bounded text
     */
    public static String capText(String text, int max) {
        if (text == null) {
            return "";
        }
        String value = text.trim();
        if (max <= 0 || value.length() <= max) {
            return value;
        }
        int cut = max;
        int newline = value.lastIndexOf('\n', max);
        if (newline > max / 2) {
            cut = newline;
        } else {
            for (int i = max - 1; i > max / 2; i--) {
                char c = value.charAt(i);
                if (c == '。' || c == '；' || c == '！' || c == '？' || c == '.' || c == ';' || c == '!') {
                    cut = i + 1;
                    break;
                }
            }
        }
        return value.substring(0, Math.max(1, cut)).trim();
    }

    /**
     * Whether text contains a phrase, ignoring case.
     *
     * @param text haystack
     * @param phrase needle
     * @return true when found
     */
    public static boolean containsIgnoreCase(String text, String phrase) {
        if (text == null || phrase == null || phrase.isBlank()) {
            return false;
        }
        return text.toLowerCase(Locale.ROOT).contains(phrase.trim().toLowerCase(Locale.ROOT));
    }

    private static int costOf(ConversationTurnView turn) {
        return turn.content() == null ? 0 : turn.content().length() + 24;
    }
}
