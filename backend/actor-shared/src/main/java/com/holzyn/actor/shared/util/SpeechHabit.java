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

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Speech habits shared by every dialogue surface: keep the voice, drop the tic.
 *
 * A character card names far more language features than any single reply can carry, and a model
 * handed all of them at once performs every one of them on every turn: the dialect word, the
 * particle, the catchphrase, the same prop. It also tends to number its turns (the first time,
 * the second time) once the count has started, because its own history teaches it to continue.
 *
 * This class holds the counter-measures as plain text plus small deterministic checks: the rules
 * block injected after the history, the "you have already used these words" block built only when
 * a repeat is actually detected, and the predicates used to keep bad samples out of few-shot.
 */
public final class SpeechHabit {

    /** How many recent self lines the repeat scan looks at. */
    public static final int SCAN_LINES = 3;

    /** Shortest repeated fragment worth naming: below this every reply shares something. */
    public static final int FRAGMENT_MIN_CHARS = 5;

    /** Longest fragment quoted back: a full sentence would be copied instead of avoided. */
    public static final int FRAGMENT_MAX_CHARS = 12;

    /** Fragments named in one block. */
    public static final int MAX_FRAGMENTS = 3;

    /** Shortest common opening worth naming. */
    public static final int OPENER_MIN_CHARS = 3;

    /** Longest opening quoted back. */
    public static final int OPENER_MAX_CHARS = 6;

    /** A round label ("the first time", "the third round") or an explicit count of rounds. */
    private static final Pattern ROUND_ORDINAL =
            Pattern.compile("第[一二三四五六七八九十百零〇两0-9]+[回次遍轮番遭下]");

    /** A spoken tally: "one, two, three". */
    private static final Pattern COUNT_CHAIN =
            Pattern.compile("[一二三四五六七八九十]+\\s*[、,，]\\s*[一二三四五六七八九十]+");

    /** Talking about counting instead of saying something. */
    private static final Pattern COUNT_TALK =
            Pattern.compile("数到几|数不清|报数目|数了数|数着|算上这一回|数到第");

    private SpeechHabit() {
    }

    /**
     * The constraints injected into a dialogue task, after the history.
     *
     * Every limit is a quota rather than a ban: the profile keeps its accent and its catchphrase,
     * they are simply not allowed to run on every line. The numbering rule is a ban, because a
     * numbered turn is not something a person says.
     */
    public static String dialogueRules() {
        return "[Speech habits] Keep the voice, not the tic:\n"
                + "1. Never number your turns or tally what happens: no \"the first time / the second time\","
                + " no counting acts aloud, no line that reports a count. A number is fine only as a fact of"
                + " the world (a price, an hour, a weight).\n"
                + "2. At most one dialect word, colloquialism or particle per reply, never the same one twice"
                + " running; the accent lives in the words you choose and the way you address people, not in"
                + " every sentence.\n"
                + "3. A catchphrase is a spice, not a signature: once in a scene at most, never twice in a row.\n"
                + "4. Do not reuse a sentence, half a sentence or the same props and gestures you have already"
                + " used in this conversation; every turn brings one new fact, detail or change of state.\n"
                + "5. Do not escalate: do not get longer, louder or more intense each turn just because the"
                + " conversation goes on.";
    }

    /**
     * True when the text numbers its rounds or counts acts aloud.
     *
     * Used to keep samples with a started count out of few-shot: one numbered example is enough to
     * teach the next conversation to number itself.
     */
    public static boolean numbersRounds(String text) {
        if (text == null || text.isBlank()) {
            return false;
        }
        return ROUND_ORDINAL.matcher(text).find()
                || COUNT_CHAIN.matcher(text).find()
                || COUNT_TALK.matcher(text).find();
    }

    /**
     * A block naming the words the character has just reused, or an empty string when there is
     * nothing to name.
     *
     * Silence is the common case: across two fresh replies no fragment of five characters is
     * repeated, so the block costs nothing. Only when the model has started recycling its own
     * sentences does the block appear, and it names at most three short fragments.
     */
    public static String alreadySaid(List<String> recentSelfLines) {
        List<String> lines = lastLines(recentSelfLines);
        if (lines.size() < 2) {
            return "";
        }
        List<String> fragments = repeatedFragments(lines);
        if (fragments.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder("[Do not reuse] You have already used these words in this conversation:");
        for (String fragment : fragments) {
            sb.append("\n- ").append(fragment);
        }
        sb.append("\nOpen the next turn differently and build it around something else: no same sentence")
                .append(" shape, no same prop, no same gesture.");
        return sb.toString();
    }

    /**
     * True when the text shares a long stretch with one of the earlier samples.
     *
     * Few-shot groups sit next to each other, so two near-identical examples read as "this is the
     * way to say it" and the reply converges on them.
     */
    public static boolean repeatsEarlier(String text, List<String> earlier) {
        if (text == null || text.isBlank() || earlier == null || earlier.isEmpty()) {
            return false;
        }
        for (String other : earlier) {
            if (other == null || other.isBlank()) {
                continue;
            }
            if (longestCommon(text, other) >= FRAGMENT_MAX_CHARS) {
                return true;
            }
        }
        return false;
    }

    /** Last few non-blank lines, oldest first. */
    private static List<String> lastLines(List<String> raw) {
        List<String> out = new ArrayList<>();
        if (raw == null) {
            return out;
        }
        for (String line : raw) {
            if (line != null && !line.isBlank()) {
                out.add(line.trim());
            }
        }
        if (out.size() > SCAN_LINES) {
            return new ArrayList<>(out.subList(out.size() - SCAN_LINES, out.size()));
        }
        return out;
    }

    /**
     * Fragments shared by at least two lines, longest first, without one containing another.
     *
     * Substrings are taken from whole lines rather than n-grams so the fragment reads like
     * something the character actually said: "铜钱袋压在大腿底下" is quotable, "钱袋压在大" is not.
     */
    private static List<String> repeatedFragments(List<String> lines) {
        List<String> found = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            for (int j = i + 1; j < lines.size(); j++) {
                collectShared(lines.get(i), lines.get(j), found);
            }
        }
        found.sort((a, b) -> Integer.compare(b.length(), a.length()));
        List<String> kept = new ArrayList<>();
        for (String candidate : found) {
            if (kept.size() >= MAX_FRAGMENTS) {
                break;
            }
            boolean contained = false;
            for (String chosen : kept) {
                if (chosen.contains(candidate)) {
                    contained = true;
                    break;
                }
            }
            if (!contained) {
                kept.add(candidate);
            }
        }
        return kept;
    }

    /** Longest shared substrings between two lines, at most one per start position. */
    private static void collectShared(String a, String b, List<String> out) {
        int limit = Math.min(FRAGMENT_MAX_CHARS, Math.min(a.length(), b.length()));
        for (int start = 0; start < a.length(); start++) {
            if (a.length() - start < FRAGMENT_MIN_CHARS) {
                break;
            }
            for (int length = Math.min(limit, a.length() - start); length >= FRAGMENT_MIN_CHARS; length--) {
                String candidate = a.substring(start, start + length);
                if (countLetters(candidate) < FRAGMENT_MIN_CHARS - 1) {
                    continue;
                }
                if (b.contains(candidate)) {
                    if (!out.contains(candidate)) {
                        out.add(candidate);
                    }
                    break;
                }
            }
        }
        // A shared opening is a repeat too, even when the bodies differ.
        int opener = commonPrefix(a, b);
        if (opener >= OPENER_MIN_CHARS) {
            String candidate = a.substring(0, Math.min(opener, OPENER_MAX_CHARS));
            if (countLetters(candidate) >= OPENER_MIN_CHARS && !out.contains(candidate)) {
                out.add(candidate);
            }
        }
    }

    /** Characters that carry meaning, so a run of punctuation is never quoted back. */
    private static int countLetters(String text) {
        int count = 0;
        for (int i = 0; i < text.length(); i++) {
            if (Character.isLetterOrDigit(text.charAt(i))) {
                count++;
            }
        }
        return count;
    }

    /** Length of the shared prefix. */
    private static int commonPrefix(String a, String b) {
        int n = Math.min(a.length(), b.length());
        int i = 0;
        while (i < n && a.charAt(i) == b.charAt(i)) {
            i++;
        }
        return i;
    }

    /** Longest common substring length; small inputs, so the quadratic table is fine. */
    private static int longestCommon(String a, String b) {
        int best = 0;
        int[] previous = new int[b.length() + 1];
        for (int i = 1; i <= a.length(); i++) {
            int[] current = new int[b.length() + 1];
            for (int j = 1; j <= b.length(); j++) {
                if (a.charAt(i - 1) == b.charAt(j - 1)) {
                    current[j] = previous[j - 1] + 1;
                    if (current[j] > best) {
                        best = current[j];
                    }
                }
            }
            previous = current;
        }
        return best;
    }
}
