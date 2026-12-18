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

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Canonical relationship vocabulary shared by every module that reads or writes a relation edge.
 *
 * The codes carry direction and meaning only; the words a player sees are produced from the world
 * language and never live here. That split is what keeps one code working for a pre-industrial
 * village and for a space station: a household, a faction or a school changes per world, but "target
 * is the anchor's parent" does not.
 *
 * Direction follows the design table: for {@link #PARENT} the target is the anchor's parent, for
 * {@link #CHILD} the target is the anchor's child, {@link #MENTOR} and {@link #DISCIPLE} point along
 * the teaching edge, and the rest are symmetric ({@link #SIBLING}, {@link #SPOUSE}, {@link #FRIEND},
 * {@link #RIVAL}, {@link #KIN_COLLATERAL}). Symmetric codes are written in both directions when they
 * reach the relation table, which stores one row per direction.
 */
public final class RelationCodes {

    /** Target is the anchor's parent (directional, along the parent edge). */
    public static final String PARENT = "PARENT";

    /** Target is the anchor's child (directional, along the parent edge). */
    public static final String CHILD = "CHILD";

    /** Siblings: one brother and one sister, never the same gender. */
    public static final String SIBLING = "SIBLING";

    /** Married pair, at most one per person. */
    public static final String SPOUSE = "SPOUSE";

    /** Target is the anchor's teacher or guide. */
    public static final String MENTOR = "MENTOR";

    /** Target is the anchor's student or apprentice. */
    public static final String DISCIPLE = "DISCIPLE";

    /** Close companion, no kinship. */
    public static final String FRIEND = "FRIEND";

    /** Standing antagonist, no kinship. */
    public static final String RIVAL = "RIVAL";

    /** Distant kin: cousins, uncles, in-laws by branch; no direct blood line. */
    public static final String KIN_COLLATERAL = "KIN_COLLATERAL";

    /** Every known code, in catalog order. */
    public static final List<String> ALL = List.of(
            PARENT, CHILD, SIBLING, SPOUSE, MENTOR, DISCIPLE, FRIEND, RIVAL, KIN_COLLATERAL);

    private static final Set<String> KNOWN = Set.copyOf(ALL);

    /** Codes whose edge exists in both directions. */
    private static final Set<String> SYMMETRIC = Set.of(
            SIBLING, SPOUSE, FRIEND, RIVAL, KIN_COLLATERAL);

    /** Codes that imply a shared blood line. */
    private static final Set<String> BLOOD_KIN = Set.of(PARENT, CHILD, SIBLING, KIN_COLLATERAL);

    /**
     * How many people one person may hold under a code.
     *
     * A parent has two parents, a teacher may take several students, but a spouse or a rival is one
     * seat. The numbers are part of the catalog handed to the model; the parser and the consistency
     * step both read them from here so the prompt and the check cannot drift apart.
     */
    private static final Map<String, Integer> MAX_PER_PERSON = Map.ofEntries(
            Map.entry(PARENT, 2),
            Map.entry(CHILD, 2),
            Map.entry(SIBLING, 2),
            Map.entry(SPOUSE, 1),
            Map.entry(MENTOR, 1),
            Map.entry(DISCIPLE, 2),
            Map.entry(FRIEND, 2),
            Map.entry(RIVAL, 1),
            Map.entry(KIN_COLLATERAL, 2));

    private RelationCodes() {
    }

    /**
     * Normalises a raw code coming from a model, a request or a database column.
     *
     * Case and surrounding blanks are the two things a model gets wrong most often, and both are
     * safe to forgive. An unknown value returns null instead of a default, because silently turning
     * "granduncle" into "FRIEND" would invent a relationship nobody asked for.
     */
    public static String normalize(String raw) {
        if (raw == null) {
            return null;
        }
        String code = raw.trim().toUpperCase(Locale.ROOT);
        return KNOWN.contains(code) ? code : null;
    }

    /** Whether the value names a known code. */
    public static boolean isKnown(String raw) {
        return normalize(raw) != null;
    }

    /** Whether an edge of this code has to be written in both directions. */
    public static boolean isSymmetric(String code) {
        return code != null && SYMMETRIC.contains(normalize(code));
    }

    /** Whether an edge of this code implies a shared blood line. */
    public static boolean isBloodKin(String code) {
        return code != null && BLOOD_KIN.contains(normalize(code));
    }

    /**
     * Whether an edge of this code runs from the anchor to the other person.
     *
     * True for the junior end of a relation (the anchor's child, the anchor's student): the anchor
     * is the source there. False for the senior end (the anchor's parent, the anchor's teacher),
     * where the other person is the source, and for the symmetric codes, which are written in both
     * directions regardless.
     */
    public static boolean anchorIsSource(String code) {
        String known = normalize(code);
        return CHILD.equals(known) || DISCIPLE.equals(known);
    }

    /**
     * The code the other end of an edge holds.
     *
     * A relation is one fact seen from two sides: the person whose parent is named holds PARENT,
     * the parent holds CHILD, and a teacher holds MENTOR while the student holds DISCIPLE. Symmetric
     * codes answer themselves. Per-person limits are counted per side, so a caller that checks them
     * has to ask what each endpoint holds rather than what the edge is called.
     */
    public static String inverse(String code) {
        String known = normalize(code);
        if (known == null) {
            return null;
        }
        return switch (known) {
            case PARENT -> CHILD;
            case CHILD -> PARENT;
            case MENTOR -> DISCIPLE;
            case DISCIPLE -> MENTOR;
            default -> known;
        };
    }

    /**
     * How many people one person may hold under a code; zero for an unknown code.
     *
     * Zero is the honest answer for an unknown code: a caller that used it as a cap would otherwise
     * treat "not in the catalog" as "one seat", and let a stranger relation through.
     */
    public static int maxPerPerson(String code) {
        String known = normalize(code);
        return known == null ? 0 : MAX_PER_PERSON.getOrDefault(known, 1);
    }

    /**
     * Whether two core characters may never share this code.
     *
     * The core cast is dispersed by design: each of them lives on their own, so one of them cannot be
     * the other's parent, child or spouse. Those ties belong to the attached people the world fills
     * in around the cast, where they do not collapse two protagonists into one household.
     */
    public static boolean isForbiddenAmongCast(String code) {
        String known = normalize(code);
        return PARENT.equals(known) || CHILD.equals(known) || SPOUSE.equals(known);
    }

    /**
     * Relation type to store for a code, preferring the caller's world-language word.
     *
     * <p>The stored type is display text, so the word wins whenever one is given; the fallback is the
     * catalog word for the language in scope, never the code. A code in this column reads as an
     * identifier and made type icons, type searches and the catalog disagree on the same row.</p>
     *
     * @param code         relation code
     *
     * @param displayLabel word produced for this edge, may be null or blank
     *
     * @return what to store, or null when the code is not in the catalog
     */
    public static String edgeType(String code, String displayLabel) {
        return RelationLabels.stored(code, displayLabel);
    }
}
