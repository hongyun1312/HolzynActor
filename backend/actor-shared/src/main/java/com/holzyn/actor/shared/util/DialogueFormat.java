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

package com.holzyn.actor.shared.util;

import com.holzyn.actor.shared.i18n.LocalizedText;
import com.holzyn.actor.shared.view.ContentLanguage;

import java.util.ArrayList;
import java.util.List;

/**
 * Line-level contract for character replies, shared by every dialogue surface.
 *
 * One line carries one kind of content: a whole line in parentheses is an action, a whole line
 * in square brackets is an inner thought, and every other line is speech. The contract is plain
 * text on purpose: the reply streams token by token, so a format that has to be closed before it
 * can be read would cost the typewriter effect that the dialogue surfaces rely on.
 *
 * The parser is deliberately forgiving. Models sometimes keep the action inside a sentence
 * ("「有呀。」（往墙根让了让）我十点前得走"), so an inline bracket pair is cut into its own
 * segment; an unclosed bracket is kept as the current segment rather than dropped, which is what
 * a half-arrived stream looks like. Nothing is ever thrown away: unrecognised text stays speech.
 *
 * The bracket shapes follow the world's output language: a Chinese world spells an aside as
 * （……） and a thought as 【……】, an English world as (……) and [……]. Both shapes are accepted on
 * the way in, so a world that switched language still round-trips the rows it already stored.
 */
public final class DialogueFormat {

    /** Kinds of content a single reply line can carry. */
    public enum Kind {
        ACTION,
        SPEECH,
        THOUGHT
    }

    /** One parsed piece of a reply. */
    public record Segment(Kind kind, String text) {
    }

    /**
     * Longest inline bracket pair still read as an action. Longer pairs stay in the speech line:
     * a 40-plus-character aside with sentence marks is a parenthetical remark, not a stage movement.
     */
    public static final int MAX_INLINE_MARKER_CHARS = 40;

    private static final char OPEN_ROUND_FULL = '（';
    private static final char CLOSE_ROUND_FULL = '）';
    private static final char OPEN_ROUND_ASCII = '(';
    private static final char CLOSE_ROUND_ASCII = ')';
    private static final char OPEN_SQUARE_FULL = '【';
    private static final char CLOSE_SQUARE_FULL = '】';
    private static final char OPEN_SQUARE_ASCII = '[';
    private static final char CLOSE_SQUARE_ASCII = ']';

    private DialogueFormat() {
    }

    /**
     * The format block injected into dialogue prompts, appended at the end of the turn message.
     *
     * Placed last on purpose: the shared contract and the guard rail already sit above the
     * history, and a format rule after them carries the most weight without joining the
     * byte-identical prefix that the provider caches.
     */
    public static String rules() {
        return rules(ContentLanguage.DEFAULT);
    }

    /**
     * The format block with the bracket shapes of a language.
     *
     * <p>The example brackets are what the model copies, so they have to match the world: telling
     * an English world to wrap asides in full-width （） produces lines that no English reader
     * recognises as an aside, and the save path then keeps them that way.</p>
     *
     * @param language world output language; null means Chinese
     *
     * @return the format block
     */
    public static String rules(ContentLanguage language) {
        boolean english = LocalizedText.isEnglish(LocalizedText.resolve(language));
        String round = english ? "(" : "（";
        String roundClose = english ? ")" : "）";
        String square = english ? "[" : "【";
        String squareClose = english ? "]" : "】";
        return "[Format]\n"
                + "Write the reply as lines, one kind of content per line:\n"
                + "- Action (at most one line, optional): the whole line in parentheses, e.g. "
                + round + "sets the bowl down" + roundClose + "."
                + " Only your own body and what you are holding - no narration, no scene description, nobody else's movement.\n"
                + "- Speech (one to three lines): the words you say, plain text, no brackets at all.\n"
                + "- Inner thought (at most one line, optional): the whole line in square brackets, e.g. "
                + square + "what he is really after" + squareClose + "."
                + " Only what you do not say out loud.\n"
                + "Order: action (if any), then speech, then inner thought (if any). Never mix two kinds on one line;"
                + " omit either optional line unless it earns its place. At most one action line, one speech block"
                + " and one inner thought per reply: never alternate action and speech, and never stack two action lines.";
    }

    /** Splits a reply into segments. Blank input yields an empty list, never a null. */
    public static List<Segment> parse(String raw) {
        List<Segment> out = new ArrayList<>();
        if (raw == null || raw.isBlank()) {
            return out;
        }
        String text = raw.replace("\r\n", "\n").replace('\r', '\n');
        for (String line : text.split("\n")) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            Kind whole = wrappedKind(trimmed);
            if (whole != null) {
                String inner = trimmed.substring(1, trimmed.length() - 1).trim();
                if (!inner.isEmpty()) {
                    out.add(new Segment(whole, inner));
                }
                continue;
            }
            splitInline(trimmed, out);
        }
        return out;
    }

    /**
     * Re-emits a reply with one kind per line. Already-normalised text comes back unchanged,
     * so callers may normalise on save and normalise again on read without drift.
     */
    public static String normalize(String raw) {
        return normalize(raw, ContentLanguage.DEFAULT);
    }

    /**
     * Re-emits a reply with one kind per line, in the bracket shapes of a language.
     *
     * @param raw model reply, in any bracket shape
     *
     * @param language world output language; null means Chinese
     *
     * @return canonical text
     */
    public static String normalize(String raw, ContentLanguage language) {
        List<Segment> segments = parse(raw);
        StringBuilder sb = new StringBuilder();
        for (Segment segment : segments) {
            if (sb.length() > 0) {
                sb.append('\n');
            }
            sb.append(render(segment, language));
        }
        return sb.toString();
    }

    /** Speech only: what memory, summaries, world write-back and repeat checks must see. */
    public static String speechOnly(String raw) {
        StringBuilder sb = new StringBuilder();
        for (Segment segment : parse(raw)) {
            if (segment.kind() != Kind.SPEECH) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append('\n');
            }
            sb.append(segment.text());
        }
        return sb.toString().trim();
    }

    /**
     * Builds the canonical text from separated fields, used where the model answers in JSON
     * (the group reply contract) so storage still ends up with one shape for every surface.
     */
    public static String compose(String action, String speech, String thought) {
        return compose(action, speech, thought, ContentLanguage.DEFAULT);
    }

    /**
     * Builds the canonical text from separated fields, in the bracket shapes of a language.
     *
     * @param action stage movement, may be null
     *
     * @param speech spoken lines, may be null
     *
     * @param thought inner thought, may be null
     *
     * @param language world output language; null means Chinese
     *
     * @return canonical text
     */
    public static String compose(String action, String speech, String thought, ContentLanguage language) {
        List<String> lines = new ArrayList<>(3);
        String actionText = stripWrapping(action, Kind.ACTION);
        if (!actionText.isBlank()) {
            lines.add(render(new Segment(Kind.ACTION, actionText), language));
        }
        String speechText = normalize(speech, language);
        if (!speechText.isBlank()) {
            lines.add(speechText);
        }
        String thoughtText = stripWrapping(thought, Kind.THOUGHT);
        if (!thoughtText.isBlank()) {
            lines.add(render(new Segment(Kind.THOUGHT, thoughtText), language));
        }
        return String.join("\n", lines);
    }

    private static String render(Segment segment, ContentLanguage language) {
        boolean english = LocalizedText.isEnglish(LocalizedText.resolve(language));
        return switch (segment.kind()) {
            case ACTION -> (english ? OPEN_ROUND_ASCII : OPEN_ROUND_FULL) + segment.text()
                    + (english ? CLOSE_ROUND_ASCII : CLOSE_ROUND_FULL);
            case THOUGHT -> (english ? OPEN_SQUARE_ASCII : OPEN_SQUARE_FULL) + segment.text()
                    + (english ? CLOSE_SQUARE_ASCII : CLOSE_SQUARE_FULL);
            case SPEECH -> segment.text();
        };
    }

    /** Kind of a line that is exactly one bracketed unit, or null when it is not. */
    private static Kind wrappedKind(String line) {
        char open = line.charAt(0);
        char close = closingOf(open);
        if (close == 0 || line.length() < 2 || line.charAt(line.length() - 1) != close) {
            return null;
        }
        String inner = line.substring(1, line.length() - 1);
        // "（a）（b）" also ends with a close, but the first close is not the last character.
        return inner.indexOf(close) >= 0 ? null : kindOf(open);
    }

    /** Cuts inline bracket pairs out of a line, keeping the text before and after as speech. */
    private static void splitInline(String line, List<Segment> out) {
        int index = 0;
        int start = 0;
        while (index < line.length()) {
            char open = line.charAt(index);
            char close = closingOf(open);
            if (close == 0) {
                index++;
                continue;
            }
            int end = line.indexOf(close, index + 1);
            if (end < 0) {
                addSpeech(line.substring(start, index), out);
                String tail = line.substring(index + 1).trim();
                if (!tail.isEmpty()) {
                    out.add(new Segment(kindOf(open), tail));
                }
                return;
            }
            if (end - index - 1 > MAX_INLINE_MARKER_CHARS) {
                index = end + 1;
                continue;
            }
            addSpeech(line.substring(start, index), out);
            String inner = line.substring(index + 1, end).trim();
            if (!inner.isEmpty()) {
                out.add(new Segment(kindOf(open), inner));
            }
            index = end + 1;
            start = index;
        }
        addSpeech(line.substring(start), out);
    }

    private static void addSpeech(String text, List<Segment> out) {
        String trimmed = text == null ? "" : text.trim();
        if (!trimmed.isEmpty()) {
            out.add(new Segment(Kind.SPEECH, trimmed));
        }
    }

    /** Drops one pair of wrapping brackets of the given kind, if the model added them already. */
    private static String stripWrapping(String text, Kind kind) {
        if (text == null) {
            return "";
        }
        String trimmed = text.trim();
        if (kind == Kind.ACTION) {
            trimmed = unwrap(trimmed, OPEN_ROUND_FULL, CLOSE_ROUND_FULL);
            trimmed = unwrap(trimmed, OPEN_ROUND_ASCII, CLOSE_ROUND_ASCII);
        } else if (kind == Kind.THOUGHT) {
            trimmed = unwrap(trimmed, OPEN_SQUARE_FULL, CLOSE_SQUARE_FULL);
            trimmed = unwrap(trimmed, OPEN_SQUARE_ASCII, CLOSE_SQUARE_ASCII);
        }
        return trimmed;
    }

    private static String unwrap(String text, char open, char close) {
        if (text.length() < 2 || text.charAt(0) != open || text.charAt(text.length() - 1) != close) {
            return text;
        }
        String inner = text.substring(1, text.length() - 1);
        return inner.indexOf(close) >= 0 ? text : inner.trim();
    }

    private static char closingOf(char open) {
        return switch (open) {
            case OPEN_ROUND_FULL -> CLOSE_ROUND_FULL;
            case OPEN_ROUND_ASCII -> CLOSE_ROUND_ASCII;
            case OPEN_SQUARE_FULL -> CLOSE_SQUARE_FULL;
            case OPEN_SQUARE_ASCII -> CLOSE_SQUARE_ASCII;
            default -> 0;
        };
    }

    private static Kind kindOf(char open) {
        return switch (open) {
            case OPEN_SQUARE_FULL, OPEN_SQUARE_ASCII -> Kind.THOUGHT;
            default -> Kind.ACTION;
        };
    }
}
