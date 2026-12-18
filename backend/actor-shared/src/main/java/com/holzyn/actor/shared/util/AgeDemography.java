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

import com.holzyn.actor.shared.dto.worldgen.RelationSlotView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Age structure of a generated population, plus the small kin layer a core cast may hold.
 *
 * Why a plan instead of leaving the ages to the model: an unconstrained age field collapses to the
 * same archetypes every time (shopkeeper 45, headman 60, physician 40), so a cast of twelve arrives
 * with nine middle aged people. That reads as an ageing village. The plan decides the ages first and
 * leaves only the content to the model.
 *
 * Why the plan no longer carries households: households used to be forced here (one head per house,
 * the young split into children, apprentices and adult kin), and a cast of eight came out as two
 * families in every world. A core cast is now a set of unrelated people, each with their own home.
 * The kin a character actually needs is designed by the relation web and filled in by ordinary
 * residents afterwards, not by packing the cast into houses.
 *
 * Kin pairs: the only blood ties allowed inside a cast are at most one sibling pair (one brother and
 * one sister) and at most one collateral pair (cousins, or kin by marriage), each at a low probability
 * and never sharing a home. Both pairs are drawn from the young cohort, so an older relative is an
 * attached slot rather than a core character.
 *
 * Determinism: the plan is a pure function of the world id, the population kind and the batch index.
 * Re-running a generation for the same world yields the same slots and the same pairs, so a retried
 * batch does not silently drift to another age mix, and no table has to remember what was planned.
 */
public final class AgeDemography {

    /** Lowest age ever generated. Minors are excluded: they need guardians the runtime does not model. */
    public static final int MIN_AGE = 18;

    /** Highest age a generated person may reach in game years. */
    public static final int MAX_AGE = 70;

    /** Default core cast size when the caller names none (matches the workflow variable default). */
    public static final int DEFAULT_CAST_SIZE = 6;

    /** Upper bound of a single cast, matching the worldgen roster limit. */
    public static final int MAX_CAST_SIZE = 20;

    /** Hard ceiling of any single plan, so a malformed count cannot allocate for ever. */
    public static final int MAX_GENERATED = 64;

    /** Share of a core cast aged 18-25. */
    public static final double CAST_YOUNG_SHARE = 0.75;

    /** Share of a core cast aged 26-35. */
    public static final double CAST_PRIME_SHARE = 0.15;

    /** Share of a core cast aged 36-65: the offices that need standing. */
    public static final double CAST_ESTABLISHED_SHARE = 0.10;

    /** Smallest cast that must keep one person in the 36-65 band, so an office can be held. */
    public static final int MIN_CAST_WITH_OFFICE = 3;

    /** Share of ordinary residents aged 18-28 (the design band is 35-45%, this is its middle). */
    public static final double RESIDENT_YOUNG_SHARE = 0.40;

    /** Minimum age gap between a parent and a child. */
    public static final int PARENT_AGE_GAP = 14;

    /** Maximum age gap between spouses. */
    public static final int SPOUSE_AGE_GAP = 12;

    /** Largest age gap allowed between two siblings, so they read as one generation. */
    public static final int SIBLING_AGE_GAP = 8;

    /** Largest age gap allowed between two collateral kin (cousins, kin by marriage). */
    public static final int COLLATERAL_AGE_GAP = 25;

    /** Largest gap across a parent-child edge, so a parent is never old enough to be a grandparent. */
    public static final int PARENT_MAX_GAP = 40;

    /** Youngest an attached parent is placed when the anchor is an adult: old enough to have raised them. */
    public static final int PARENT_MIN_AGE = 46;

    /** Oldest an attached child is placed: a dependent, not a second adult of the same standing. */
    public static final int CHILD_MAX_AGE = 30;

    /** Largest gap across a teaching edge. */
    public static final int MENTOR_MAX_GAP = 45;

    /** Youngest an attached teacher is placed. */
    public static final int MENTOR_MIN_AGE = 28;

    /** Oldest an attached teacher is placed; past this the relation is a memory, not a teacher. */
    public static final int MENTOR_MAX_AGE = 60;

    /** Largest age gap for friends, the loosest "same generation" code. */
    public static final int FRIEND_AGE_GAP = 15;

    /** Largest age gap for rivals, which tolerate a wider generation than friends. */
    public static final int RIVAL_AGE_GAP = 20;

    /** Chance of a sibling pair in a cast, in percent. */
    public static final int SIBLING_PAIR_CHANCE = 25;

    /** Chance of a collateral pair in a cast, in percent. */
    public static final int COLLATERAL_PAIR_CHANCE = 15;

    /** Smallest cast that may hold a kin pair: two people with a third one left to live apart. */
    public static final int MIN_PAIR_CAST_SIZE = 4;

    /** Cohort of one person in the plan. Bands differ per {@link Mode}, names do not. */
    public enum Cohort {
        /** 18-25 in a cast, 18-28 among residents: the people the player meets most. */
        YOUNG,
        /** 26-35: journeymen, young householders, sons taking over the shop. */
        PRIME,
        /** 36-65: the offices that need standing (shopkeeper, headman, creditor, teacher). */
        ESTABLISHED,
        /** 56-70 among residents: the old who no longer carry a household. */
        ELDER
    }

    /** Population kind: a core cast is expected to feel young, ordinary residents are a village sample. */
    public enum Mode {
        CAST(18, 25, 26, 35, 36, 65, 66, 70),
        RESIDENT(18, 28, 29, 39, 40, 55, 56, 70);

        private final int youngMin;
        private final int youngMax;
        private final int primeMin;
        private final int primeMax;
        private final int establishedMin;
        private final int establishedMax;
        private final int elderMin;
        private final int elderMax;

        Mode(int youngMin, int youngMax, int primeMin, int primeMax, int establishedMin, int establishedMax,
             int elderMin, int elderMax) {
            this.youngMin = youngMin;
            this.youngMax = youngMax;
            this.primeMin = primeMin;
            this.primeMax = primeMax;
            this.establishedMin = establishedMin;
            this.establishedMax = establishedMax;
            this.elderMin = elderMin;
            this.elderMax = elderMax;
        }

        /** Inclusive age band of one cohort. */
        public Span span(Cohort cohort) {
            return switch (cohort) {
                case YOUNG -> new Span(youngMin, youngMax);
                case PRIME -> new Span(primeMin, primeMax);
                case ESTABLISHED -> new Span(establishedMin, establishedMax);
                case ELDER -> new Span(elderMin, elderMax);
            };
        }
    }

    /** Inclusive age band. */
    public record Span(int min, int max) {

        /** Whether an age falls inside the band. */
        public boolean contains(int age) {
            return age >= min && age <= max;
        }

        /** Whether no age can satisfy the band. */
        public boolean isEmpty() {
            return min > max;
        }

        /** Human readable band, e.g. {@code 18-25}. */
        public String label() {
            return min + "-" + max;
        }
    }

    /**
     * One planned person.
     *
     * The sex is planned but not printed in the cast prompt: the model writes the gender word in the
     * world language, so printing a Chinese or English token here would leak one language into the
     * other. It is kept because the sibling pair must be one brother and one sister, and because the
     * resident plan still hands sexes to the resident prompt.
     */
    public record Slot(int index, int age, boolean male, Cohort cohort) {

        /** Band of this slot. */
        public Span band(Mode mode) {
            return mode.span(cohort);
        }

        /** Sex as the label the resident prompt uses. */
        public String genderLabel() {
            return male ? "男" : "女";
        }
    }

    /** Kind of kin pair a cast may hold. */
    public enum PairKind {
        /** One brother and one sister, one generation apart at most {@value #SIBLING_AGE_GAP} years. */
        SIBLING,
        /** Cousins or kin by marriage: no parent, child or sibling bond. */
        COLLATERAL
    }

    /**
     * One planned kin pair, addressed by slot position.
     *
     * Positions are 0 based slot indexes; the prompt turns them into the 1 based line numbers the model
     * answers. A pair is a plan for the prompt, not a row in a table: the relation web later states the
     * tie in its own output, and the cast guard only checks that the two entries match the plan.
     */
    public record CastPair(PairKind kind, int first, int second) {

        /** Largest age gap this kind allows between the two. */
        public int maxAgeGap() {
            return kind == PairKind.SIBLING ? SIBLING_AGE_GAP : COLLATERAL_AGE_GAP;
        }

        /** Whether a slot position belongs to this pair. */
        public boolean covers(int index) {
            return index == first || index == second;
        }
    }

    /**
     * Kin pairs of one plan.
     *
     * Empty is the common case: most worlds get no blood tie inside the cast at all, which is what the
     * dispersion rule asks for.
     */
    public record PairPlan(List<CastPair> pairs) {

        /** No kin pair at all. */
        public static final PairPlan NONE = new PairPlan(List.of());

        public PairPlan {
            pairs = pairs == null ? List.of() : List.copyOf(pairs);
        }

        /** Number of pairs. */
        public int size() {
            return pairs.size();
        }

        /** Whether the plan holds no pair. */
        public boolean isEmpty() {
            return pairs.isEmpty();
        }

        /** The pair of one kind, or null when this plan has none. */
        public CastPair of(PairKind kind) {
            for (CastPair pair : pairs) {
                if (pair.kind() == kind) {
                    return pair;
                }
            }
            return null;
        }
    }

    /**
     * A whole plan: cohort slots in prompt order plus the kin pairs those slots may hold.
     *
     * The two-argument constructor keeps callers that only need slots (a resident batch, a test
     * fixture) from spelling out an empty pair plan.
     */
    public record Plan(Mode mode, List<Slot> slots, PairPlan pairs) {

        public Plan {
            slots = slots == null ? List.of() : List.copyOf(slots);
            pairs = pairs == null ? PairPlan.NONE : pairs;
        }

        public Plan(Mode mode, List<Slot> slots) {
            this(mode, slots, PairPlan.NONE);
        }

        /** Number of planned people. */
        public int size() {
            return slots.size();
        }

        /** Planned ages in generation order. */
        public List<Integer> ages() {
            List<Integer> out = new ArrayList<>(slots.size());
            for (Slot slot : slots) {
                out.add(slot.age());
            }
            return out;
        }

        /** Band of the slot at a position; an out-of-range index yields an empty band. */
        public Span band(int index) {
            if (index < 0 || index >= slots.size()) {
                return new Span(0, 0);
            }
            return slots.get(index).band(mode);
        }

        /** How many people fall in one cohort. */
        public int countOf(Cohort cohort) {
            int n = 0;
            for (Slot slot : slots) {
                if (slot.cohort() == cohort) {
                    n++;
                }
            }
            return n;
        }

        /** Share of one cohort, for logs and assertions. */
        public double shareOf(Cohort cohort) {
            return slots.isEmpty() ? 0d : (double) countOf(cohort) / slots.size();
        }

        /** One line cohort summary, e.g. {@code 18-25: 6/8 (75%) | 26-35: 1/8 (13%)}. */
        public String summary() {
            if (slots.isEmpty()) {
                return "no slots";
            }
            StringBuilder sb = new StringBuilder();
            for (Cohort cohort : Cohort.values()) {
                int n = countOf(cohort);
                if (n == 0 && (cohort == Cohort.ELDER || cohort == Cohort.PRIME)) {
                    continue;
                }
                if (!sb.isEmpty()) {
                    sb.append(" | ");
                }
                sb.append(mode.span(cohort).label()).append(": ").append(n).append('/').append(slots.size())
                        .append(" (").append(Math.round(100d * n / slots.size())).append("%)");
            }
            return sb.toString();
        }
    }

    /** Outcome of aligning generated ages to a plan. */
    public record Correction(List<Integer> ages, int changed) {

        /** Whether anything was rewritten. */
        public boolean touched() {
            return changed > 0;
        }
    }

    private AgeDemography() {
    }

    // ==================== 计划 ====================

    /**
     * Plan a core cast.
     *
     * The shares are 75/15/10 by design. The young cohort takes its share first and the two office
     * cohorts follow, with one guard: a cast of three or more always keeps one person old enough to
     * hold an office, because a settlement with no keeper of the records reads as a group of friends.
     */
    public static Plan planCast(long projectId, String castCount) {
        return planCast(projectId, parseCastSize(castCount));
    }

    /** Plan a core cast of a known size. */
    public static Plan planCast(long projectId, int castCount) {
        return plan(Mode.CAST, projectId, castCount, 0);
    }

    /**
     * Plan one batch of ordinary residents.
     *
     * The young band is 18-28 here and the young share is the resident target; the batch index enters
     * the seed so two batches of one world do not repeat the same mix.
     */
    public static Plan planResidents(long projectId, int count, int batchIndex) {
        return plan(Mode.RESIDENT, projectId, count, Math.max(1, batchIndex));
    }

    /**
     * Parses a cast size from task input.
     *
     * Returns {@value #DEFAULT_CAST_SIZE} when the text carries no number and clamps to
     * 1..{@value #MAX_CAST_SIZE}.
     */
    public static int parseCastSize(String text) {
        if (text == null || text.isBlank()) {
            return DEFAULT_CAST_SIZE;
        }
        String digits = text.replaceAll("[^0-9]", "");
        if (digits.isBlank()) {
            return DEFAULT_CAST_SIZE;
        }
        try {
            return Math.max(1, Math.min(MAX_CAST_SIZE, Integer.parseInt(
                    digits.substring(0, Math.min(2, digits.length())))));
        } catch (NumberFormatException e) {
            return DEFAULT_CAST_SIZE;
        }
    }

    private static Plan plan(Mode mode, long projectId, int count, int batchIndex) {
        int n = Math.max(1, Math.min(MAX_GENERATED, count));
        int youngCount;
        int prime;
        int established;
        int elder = 0;
        if (mode == Mode.CAST) {
            youngCount = (int) Math.round(n * CAST_YOUNG_SHARE);
            prime = (int) Math.round(n * CAST_PRIME_SHARE);
            established = (int) Math.round(n * CAST_ESTABLISHED_SHARE);
            // Three rounded shares never add up to the cast; the young cohort absorbs the difference
            // because it is the flexible majority.
            youngCount += n - (youngCount + prime + established);
            if (established <= 0 && n >= MIN_CAST_WITH_OFFICE) {
                // The offices are what make a settlement run, so a cast of three or more keeps one slot
                // there; only a cast that small takes it back from the young.
                established = 1;
                youngCount--;
            }
        } else {
            youngCount = Math.max(1, (int) Math.round(n * RESIDENT_YOUNG_SHARE));
            int rest = n - youngCount;
            elder = rest >= 3 ? Math.max(1, (int) Math.round(rest * 0.20)) : 0;
            established = (int) Math.round(rest * 0.45);
            prime = rest - elder - established;
            if (prime < 0) {
                established += prime;
                prime = 0;
            }
            established = Math.max(0, established);
        }
        List<Slot> slots = new ArrayList<>(n);
        appendSlots(slots, mode, Cohort.YOUNG, youngCount, projectId);
        appendSlots(slots, mode, Cohort.PRIME, prime, projectId);
        appendSlots(slots, mode, Cohort.ESTABLISHED, established, projectId);
        appendSlots(slots, mode, Cohort.ELDER, elder, projectId);
        slots = assignSexes(slots, projectId, batchIndex);
        PairPlan pairs = mode == Mode.CAST ? planPairs(projectId, slots) : PairPlan.NONE;
        return new Plan(mode, slots, pairs);
    }

    private static void appendSlots(List<Slot> out, Mode mode, Cohort cohort, int count, long projectId) {
        Span span = mode.span(cohort);
        for (int i = 0; i < count; i++) {
            String purpose = cohort.name().toLowerCase(Locale.ROOT);
            out.add(new Slot(out.size(), sampleAge(span, projectId, purpose, i), false, cohort));
        }
    }

    /**
     * Alternates the sexes across the finished slot list, with a per-world starting point.
     *
     * The cast prompt does not print the planned sex; it is only needed so a sibling pair can always be
     * drawn as one brother and one sister.
     */
    private static List<Slot> assignSexes(List<Slot> slots, long projectId, int batchIndex) {
        int offset = Math.floorMod((projectId + ":sex:" + batchIndex).hashCode(), 2);
        List<Slot> out = new ArrayList<>(slots.size());
        for (int i = 0; i < slots.size(); i++) {
            Slot slot = slots.get(i);
            out.add(new Slot(i, slot.age(), ((i + offset) & 1) == 0, slot.cohort()));
        }
        return out;
    }

    // ==================== 亲缘对 ====================

    /**
     * Decides which kin pairs, if any, this cast may hold.
     *
     * The roll and the pick are both hash based, so one world always gets the same answer. A pair is
     * only planned when two young slots qualify, which is why a cast smaller than
     * {@value #MIN_PAIR_CAST_SIZE} never gets one.
     */
    private static PairPlan planPairs(long projectId, List<Slot> slots) {
        if (slots.size() < MIN_PAIR_CAST_SIZE) {
            return PairPlan.NONE;
        }
        List<CastPair> pairs = new ArrayList<>(2);
        if (rolled(projectId, PairKind.SIBLING, SIBLING_PAIR_CHANCE)) {
            CastPair pair = pickPair(projectId, slots, PairKind.SIBLING, true, List.of());
            if (pair != null) {
                pairs.add(pair);
            }
        }
        if (rolled(projectId, PairKind.COLLATERAL, COLLATERAL_PAIR_CHANCE)) {
            CastPair pair = pickPair(projectId, slots, PairKind.COLLATERAL, false, pairs);
            if (pair != null) {
                pairs.add(pair);
            }
        }
        return pairs.isEmpty() ? PairPlan.NONE : new PairPlan(pairs);
    }

    private static boolean rolled(long projectId, PairKind kind, int chancePercent) {
        return Math.floorMod((projectId + ":pair-roll:" + kind.name()).hashCode(), 100) < chancePercent;
    }

    /**
     * Picks one pair of young slots that fits the kind, skipping the slots an earlier pair already took.
     *
     * Candidates are collected in slot order and one is chosen by hash, so different worlds pick
     * different lines instead of always the first two.
     */
    private static CastPair pickPair(long projectId, List<Slot> slots, PairKind kind, boolean requireBothSexes,
                                     List<CastPair> taken) {
        List<int[]> candidates = new ArrayList<>();
        for (int i = 0; i < slots.size(); i++) {
            Slot first = slots.get(i);
            if (first.cohort() != Cohort.YOUNG || covers(taken, i)) {
                continue;
            }
            for (int j = i + 1; j < slots.size(); j++) {
                Slot second = slots.get(j);
                if (second.cohort() != Cohort.YOUNG || covers(taken, j)) {
                    continue;
                }
                if (Math.abs(first.age() - second.age()) > (kind == PairKind.SIBLING
                        ? SIBLING_AGE_GAP : COLLATERAL_AGE_GAP)) {
                    continue;
                }
                if (requireBothSexes && first.male() == second.male()) {
                    continue;
                }
                candidates.add(new int[]{i, j});
            }
        }
        if (candidates.isEmpty()) {
            return null;
        }
        int[] chosen = candidates.get(Math.floorMod((projectId + ":pair-pick:" + kind.name()).hashCode(),
                candidates.size()));
        return new CastPair(kind, chosen[0], chosen[1]);
    }

    private static boolean covers(List<CastPair> pairs, int index) {
        for (CastPair pair : pairs) {
            if (pair.covers(index)) {
                return true;
            }
        }
        return false;
    }

    // ==================== 附件角色 ====================

    /**
     * Age band an attached person may take under one relation code.
     *
     * The rule comes from the catalog: a parent is at least {@value #PARENT_AGE_GAP} years older and
     * at most {@value #PARENT_MAX_GAP} older, a child is at least as much younger, siblings stay
     * within {@value #SIBLING_AGE_GAP} years, and so on. Where a relation has a natural age, the
     * preferred band narrows the rule: the parent of a grown character is not 34, a teacher past
     * {@value #MENTOR_MAX_AGE} is a memory rather than a teacher.
     *
     * An empty band means the relation cannot exist at that age, for example a child of a 20 year old
     * character. The caller drops such a slot instead of inventing an impossible person.
     */
    public static Span attachedBand(String code, int anchorAge) {
        int anchor = Math.max(MIN_AGE, Math.min(MAX_AGE, anchorAge));
        String known = RelationCodes.normalize(code);
        if (known == null) {
            return new Span(0, -1);
        }
        Span rule = switch (known) {
            case RelationCodes.PARENT ->
                    new Span(anchor + PARENT_AGE_GAP, Math.min(anchor + PARENT_MAX_GAP, MAX_AGE));
            case RelationCodes.CHILD -> new Span(MIN_AGE, anchor - PARENT_AGE_GAP);
            case RelationCodes.SIBLING -> new Span(anchor - SIBLING_AGE_GAP, anchor + SIBLING_AGE_GAP);
            case RelationCodes.SPOUSE -> new Span(anchor - SPOUSE_AGE_GAP, anchor + SPOUSE_AGE_GAP);
            case RelationCodes.MENTOR ->
                    new Span(anchor + 8, Math.min(anchor + MENTOR_MAX_GAP, MAX_AGE));
            case RelationCodes.DISCIPLE -> new Span(MIN_AGE, anchor - 8);
            case RelationCodes.FRIEND -> new Span(anchor - FRIEND_AGE_GAP, anchor + FRIEND_AGE_GAP);
            case RelationCodes.RIVAL -> new Span(anchor - RIVAL_AGE_GAP, anchor + RIVAL_AGE_GAP);
            default -> new Span(anchor - COLLATERAL_AGE_GAP, anchor + COLLATERAL_AGE_GAP);
        };
        Span clamped = clampBand(rule);
        Span preferred = switch (known) {
            case RelationCodes.PARENT -> new Span(PARENT_MIN_AGE, MAX_AGE);
            case RelationCodes.CHILD, RelationCodes.DISCIPLE -> new Span(MIN_AGE, CHILD_MAX_AGE);
            case RelationCodes.MENTOR -> new Span(MENTOR_MIN_AGE, MENTOR_MAX_AGE);
            default -> clamped;
        };
        Span narrowed = intersectBands(clamped, preferred);
        return narrowed.isEmpty() ? clamped : narrowed;
    }

    /**
     * Derives the age of an attached person.
     *
     * The model never writes this number: only the code and the anchor's age decide it, which is what
     * stops a 20 year old teacher of a 50 year old master from reaching the database. The result is a
     * pure function of the three arguments, so a retried batch lands on the same person, and -1 means
     * the relation is impossible at that anchor age.
     */
    public static int attachedAge(int anchorAge, String code, int slotIndex) {
        Span band = attachedBand(code, anchorAge);
        if (band.isEmpty()) {
            return -1;
        }
        return sampleAge(band, anchorAge, "attached:" + RelationCodes.normalize(code),
                Math.max(0, slotIndex));
    }

    /** Age of the first attached person of a code, for callers that hold at most one. */
    public static int attachedAge(int anchorAge, String code) {
        return attachedAge(anchorAge, code, 0);
    }

    private static Span clampBand(Span band) {
        if (band.isEmpty()) {
            return band;
        }
        return new Span(Math.max(MIN_AGE, band.min()), Math.min(MAX_AGE, band.max()));
    }

    private static Span intersectBands(Span first, Span second) {
        if (first.isEmpty() || second.isEmpty()) {
            return new Span(0, -1);
        }
        return new Span(Math.max(first.min(), second.min()), Math.min(first.max(), second.max()));
    }

    /**
     * Samples one age inside a band without clustering.
     *
     * The index is mixed through a 64 bit multiplicative mixer before the modulo. Hashing the raw
     * {@code "world:purpose:index"} key instead made consecutive indexes land on consecutive ages (a
     * string hashCode that only differs in the last digit moves by one), so a cast of six came out as
     * 19, 20, 21, 22, 23, 24 and read as one cohort of neighbours born in a row.
     */
    private static int sampleAge(Span span, long projectId, String purpose, int index) {
        int width = Math.max(1, span.max() - span.min() + 1);
        long h = projectId * 0x9E3779B97F4A7C15L
                + purpose.hashCode() * 0xBF58476D1CE4E5B9L
                + index * 0x94D049BB133111EBL;
        h ^= h >>> 29;
        h *= 0xBF58476D1CE4E5B9L;
        h ^= h >>> 32;
        return span.min() + (int) Math.floorMod(h, width);
    }

    // ==================== 对齐 ====================

    /** Whether one generated age already sits in the band planned for its position. */
    public static boolean inBand(int index, Integer age, Plan plan) {
        if (age == null || plan == null || index < 0 || index >= plan.size()) {
            return false;
        }
        return plan.band(index).contains(age);
    }

    /**
     * Share of generated ages that already sit in their planned band.
     *
     * Used to decide between a cheap local rewrite and one more model attempt: a cast that ignored the
     * plan entirely is cheaper to re-ask than to rewrite, because rewriting would invert every role.
     * An empty plan or an empty list returns 1, since there is nothing to judge.
     */
    public static double bandRatio(List<Integer> ages, Plan plan) {
        if (ages == null || ages.isEmpty() || plan == null || plan.size() == 0) {
            return 1d;
        }
        int n = Math.min(ages.size(), plan.size());
        int inside = 0;
        for (int i = 0; i < n; i++) {
            if (inBand(i, ages.get(i), plan)) {
                inside++;
            }
        }
        return (double) inside / n;
    }

    /**
     * Rewrites the ages that fall outside their planned band.
     *
     * Only the deviating entries move, and they move to the planned age of their own slot, so a model
     * that already wrote a good cast keeps almost all of it: the band is the contract, the exact number
     * is the model's. A shorter list is aligned as a prefix, because a batch cut off at the output
     * ceiling still answers the plan from the top. A longer list is returned untouched: the extra
     * entries belong to no slot and the caller decides whether to retry.
     */
    public static Correction align(List<Integer> ages, Plan plan) {
        if (ages == null || plan == null || ages.size() > plan.size()) {
            return new Correction(ages == null ? List.of() : List.copyOf(ages), 0);
        }
        List<Integer> out = new ArrayList<>(ages.size());
        int changed = 0;
        for (int i = 0; i < ages.size(); i++) {
            Integer age = ages.get(i);
            if (inBand(i, age, plan)) {
                out.add(age);
            } else {
                out.add(plan.slots().get(i).age());
                changed++;
            }
        }
        return new Correction(List.copyOf(out), changed);
    }

    /**
     * Cohort distribution of a set of ages, for logs and acceptance records.
     *
     * Renders one line such as {@code cast: 18-25 8/12 (67%) | 36-65 1/12 (8%)}; null ages are skipped.
     */
    public static String distribution(String label, List<Integer> ages, Mode mode) {
        List<Integer> clean = new ArrayList<>();
        if (ages != null) {
            for (Integer age : ages) {
                if (age != null && age > 0) {
                    clean.add(age);
                }
            }
        }
        StringBuilder sb = new StringBuilder(label).append(": ");
        if (clean.isEmpty()) {
            return sb.append("no ages").toString();
        }
        for (Cohort cohort : Cohort.values()) {
            Span span = mode.span(cohort);
            int n = 0;
            for (Integer age : clean) {
                if (span.contains(age)) {
                    n++;
                }
            }
            if (n == 0) {
                continue;
            }
            sb.append(span.label()).append(' ').append(n).append('/').append(clean.size())
                    .append(" (").append(Math.round(100d * n / clean.size())).append("%) | ");
        }
        sb.setLength(sb.length() - 3);
        return sb.toString();
    }

    // ==================== 提示词 ====================

    /**
     * Prompt block that hands a planned cast to the roster model.
     *
     * Written in English because every roster template is English; the values the model writes are
     * still in the world language. The order is part of the contract: entry {@code i} of
     * {@code characters[]} answers line {@code i} here, which is what makes the later rewrite safe and
     * lets the kin pair block name two lines by number.
     */
    public static String promptBlockForCast(Plan plan) {
        if (plan == null || plan.size() == 0) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        sb.append("[Cohort plan] The ages below are already decided. Use each age exactly as written, and keep")
                .append(" the cast in this order: entry 1 of characters[] answers line 1.\n");
        sb.append("Shape: ").append(plan.summary()).append(".\n");
        sb.append("- 18-25: the people the player meets most. Give them a trade in progress (apprentice, hired")
                .append(" hand, heir, new arrival), not a finished career.\n");
        if (plan.countOf(Cohort.PRIME) > 0) {
            sb.append("- 26-35: the ones just taking over (a journeyman, a shopkeeper a year into the trade,")
                    .append(" a householder who is still young).\n");
        }
        sb.append("- 36-65: the offices that need standing: the long-standing shopkeeper, the keeper of the")
                .append(" records, the creditor, the teacher, the guild officer. At least one of them holds such")
                .append(" an office.\n");
        sb.append("Cast lines (one line per person, every one of them with their own home):\n");
        for (Slot slot : plan.slots()) {
            sb.append("  ").append(slot.index() + 1).append(". ").append(slot.age()).append(" years old");
            if (slot.cohort() == Cohort.ESTABLISHED) {
                sb.append(" (holds an office that needs standing)");
            }
            sb.append('\n');
        }
        sb.append("Rules that follow from this plan: nobody is younger than ").append(MIN_AGE)
                .append("; each line is a separate person, not a member of another line's household; write")
                .append(" role as the place this person holds in the world and the trade. The deep profile")
                .append(" later must not contradict these ages.");
        return sb.toString();
    }

    /**
     * Prompt block that hands the kin pairs of a cast to the roster model.
     *
     * Separate from the cohort plan because it is a separate workflow variable and because the empty
     * case is a rule of its own: with no pair, no two core characters may be related at all.
     */
    public static String promptBlockForPairs(Plan plan) {
        PairPlan pairs = plan == null ? PairPlan.NONE : plan.pairs();
        StringBuilder sb = new StringBuilder("[Kin pairs] ");
        if (pairs.isEmpty()) {
            sb.append("None: no two core characters are related by blood. Every one of them carries a different")
                    .append(" family name, and no role may describe a parent, child, sibling or cousin bond")
                    .append(" between two of them. Their parents, children and old friends are ordinary people")
                    .append(" the world fills in afterwards, not members of this cast.");
            return sb.toString();
        }
        sb.append("Blood ties inside this cast are limited to the pairs below. Every other pair of characters")
                .append(" must stay unrelated: different family name, no parent, child, sibling or cousin bond.\n");
        for (CastPair pair : pairs.pairs()) {
            sb.append("- line ").append(pair.first() + 1).append(" and line ").append(pair.second() + 1);
            if (pair.kind() == PairKind.SIBLING) {
                sb.append(" are a sibling pair: exactly one is the brother and the other the sister, so give")
                        .append(" them two different genders. They belong to one generation and their ages")
                        .append(" differ by at most ").append(SIBLING_AGE_GAP).append(" years. They share one")
                        .append(" family name, and each of them still keeps their own home, trade and")
                        .append(" affiliation.");
            } else {
                sb.append(" are distant kin (cousins, or kin by marriage): they may share a family name, their")
                        .append(" ages stay within ").append(COLLATERAL_AGE_GAP).append(" years of each other,")
                        .append(" and there is no parent, child or sibling bond between them. Each keeps their")
                        .append(" own home.");
            }
            sb.append('\n');
        }
        sb.append("No other two characters share a family name.");
        return sb.toString();
    }

    /**
     * Prompt block that hands one planned resident batch to the generator.
     *
     * Household groups are gone here too: a batch is a list of neighbours, not one family. Each person
     * still gets a planned age, which is what keeps a rescued batch from coming back all middle aged.
     */
    public static String promptBlockForResidents(Plan plan) {
        if (plan == null || plan.size() == 0) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        sb.append("[Cohort plan of this batch] The ages below are already decided; use each age exactly as")
                .append(" written, and keep the batch in this order.\n");
        sb.append("Shape: ").append(plan.summary()).append(".\n");
        sb.append("Batch lines (one line per person):\n");
        for (Slot slot : plan.slots()) {
            sb.append("  ").append(slot.index() + 1).append(". ").append(slot.genderLabel()).append(", ")
                    .append(slot.age()).append(" years old\n");
        }
        sb.append("Rules: nobody is younger than ").append(MIN_AGE).append("; the batch is not one household,")
                .append(" so do not write them as one family: each resident keeps their own home, trade and")
                .append(" affiliation. The lineage block may only name the people of this batch and the")
                .append(" residents already present. Do not make the batch uniform in age: follow the plan.");
        return sb.toString();
    }

    /**
     * Prompt block that turns the open relation slots into the batch to generate.
     *
     * A slot already knows what the world calls the missing person, the band their age must fall in,
     * and where they live and work; the model only supplies the person. The band is printed even
     * though it is enforced again afterwards: the reply reads coherently when the model knows which
     * age it is writing for, and the clamp is what keeps the slot honest when it ignores the band.
     */
    public static String promptBlockForFill(List<RelationSlotView> slots) {
        if (slots == null || slots.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        sb.append("[Open slots] The people below are missing from the world, and they are this batch: one line")
                .append(" per slot, in this order, one person per line.\n");
        int index = 1;
        for (RelationSlotView slot : slots) {
            sb.append("  ").append(index++).append(". ").append(describeSlot(slot)).append('\n');
        }
        sb.append("Rules: every line is one person with their own home, trade and affiliation (share a")
                .append(" dwelling only when the line says so); the named character is the only member of the")
                .append(" cast this person is related to, so never write another core character as their")
                .append(" parent, child, spouse or sibling, neither in the detail nor in the lineage block;")
                .append(" write the detail so the bond is visible from that person's side, not only as a label;")
                .append(" the age must fall inside the band, because the server checks it; a slot left out")
                .append(" leaves that character without that person.");
        return sb.toString();
    }

    /** One slot as a prompt line: who needs whom, the band, and the hints that place the person. */
    private static String describeSlot(RelationSlotView slot) {
        StringBuilder line = new StringBuilder();
        line.append(slot.anchorName() == null ? "the anchor" : slot.anchorName());
        if (slot.anchorAge() != null) {
            line.append(" (").append(slot.anchorAge());
            if (slot.anchorGender() != null && !slot.anchorGender().isBlank()) {
                line.append(", ").append(slot.anchorGender());
            }
            line.append(')');
        }
        line.append(" needs ");
        line.append(slot.displayRole() == null || slot.displayRole().isBlank()
                ? slot.relationCode() : slot.displayRole());
        line.append(" - ").append(slot.relationCode());
        Span band = new Span(slot.ageMin() == null ? MIN_AGE : slot.ageMin(),
                slot.ageMax() == null ? MAX_AGE : slot.ageMax());
        if (!band.isEmpty()) {
            line.append(", age ").append(band.label());
        }
        appendHint(line, "gender", slot.hintGender());
        appendHint(line, "trade", slot.hintOccupation());
        appendHint(line, "affiliation", slot.hintAffiliation());
        appendHint(line, "place", slot.hintLocation());
        if (slot.cohabit()) {
            line.append(", shares the anchor's dwelling");
        }
        if (slot.note() != null && !slot.note().isBlank()) {
            line.append(". ").append(slot.note());
        }
        return line.toString();
    }

    /** Appends one optional hint, skipping the blanks so a line never reads "trade , affiliation". */
    private static void appendHint(StringBuilder line, String label, String value) {
        if (value != null && !value.isBlank()) {
            line.append(", ").append(label).append(' ').append(value);
        }
    }

}
