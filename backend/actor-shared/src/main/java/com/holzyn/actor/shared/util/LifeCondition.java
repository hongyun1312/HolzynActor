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

/**
 * Life baseline for generated characters: most households are comfortable, most bodies are sound.
 *
 * A character sheet that demands a failing sense, an extreme constitution score and a trauma from
 * every person produces a town where everyone is ill and ruined. The distribution is therefore
 * decided here, once per character, from the world and the name: seven in ten live comfortably,
 * two make do, one is in real hardship, and one in five carries a chronic condition. The prompt
 * then writes the details inside that frame.
 *
 * The calculation is a pure hash of the world and the name, so regenerating the same character
 * lands on the same band, and no column or table is needed to remember it.
 */
public final class LifeCondition {

    /** Household bands a generated character can fall into. */
    public enum Household {
        STABLE,
        MODEST,
        HARD
    }

    /** Buckets the household band is drawn from. */
    public static final int HOUSEHOLD_BUCKETS = 10;

    /** Buckets 0..6 are comfortable: seven in ten. */
    public static final int STABLE_LAST_BUCKET = 6;

    /** Buckets 7..8 make do: two in ten. */
    public static final int MODEST_LAST_BUCKET = 8;

    /** One in five carries a chronic condition or a disability. */
    public static final int AFFLICTED_DIVISOR = 5;

    private static final String HOUSEHOLD_STABLE = "comfortable enough: a roof, steady work and food on"
            + " the table; debts small or none; the family is together";

    private static final String HOUSEHOLD_MODEST = "making do: work enough to eat, a room short, one"
            + " season thin; no disaster has struck";

    private static final String HOUSEHOLD_HARD = "real hardship: an illness, a debt, a death or a lost"
            + " trade is pressing on the household, and they live on very little";

    private static final String HEALTH_SOUND = "sound: no chronic illness and no disability; the ordinary"
            + " stiffness of the work is all";

    private static final String HEALTH_AFFLICTED = "carrying one chronic condition or disability, explained"
            + " by age or by the trade; it limits them, it does not define them";

    private LifeCondition() {
    }

    /**
     * Household band of one character, stable across regenerations.
     *
     * @param projectId world id
     *
     * @param name character name
     *
     * @return band; a missing name or world yields {@link Household#STABLE}
     */
    public static Household householdOf(long projectId, String name) {
        if (name == null || name.isBlank()) {
            return Household.STABLE;
        }
        int bucket = Math.floorMod(seed(projectId, name), HOUSEHOLD_BUCKETS);
        if (bucket <= STABLE_LAST_BUCKET) {
            return Household.STABLE;
        }
        return bucket <= MODEST_LAST_BUCKET ? Household.MODEST : Household.HARD;
    }

    /**
     * Whether one character carries a chronic condition or a disability (about one in five).
     *
     * @param projectId world id
     *
     * @param name character name
     *
     * @return true when the health line should allow an illness
     */
    public static boolean afflictedOf(long projectId, String name) {
        if (name == null || name.isBlank()) {
            return false;
        }
        return Math.floorMod(("health:" + projectId + ":" + name.trim()).hashCode(), AFFLICTED_DIVISOR) == 0;
    }

    /**
     * The instruction appended to a single-character generation prompt.
     *
     * Empty when the name is missing, so call sites that do not know the character keep the old
     * behaviour instead of stating a band that belongs to nobody.
     *
     * @param projectId world id
     *
     * @param name character name
     *
     * @return prompt block, or an empty string
     */
    public static String promptBlock(long projectId, String name) {
        if (name == null || name.isBlank()) {
            return "";
        }
        Household household = householdOf(projectId, name);
        String householdText = switch (household) {
            case STABLE -> HOUSEHOLD_STABLE;
            case MODEST -> HOUSEHOLD_MODEST;
            case HARD -> HOUSEHOLD_HARD;
        };
        String healthText = afflictedOf(projectId, name) ? HEALTH_AFFLICTED : HEALTH_SOUND;
        StringBuilder sb = new StringBuilder("[Life condition] Household: ").append(householdText)
                .append(". Health: ").append(healthText)
                .append(". Every dimension must fit this: do not add a misfortune the household does not")
                .append(" have, and do not give this person an illness the health line rules out.");
        switch (household) {
            case HARD -> sb.append(" Let the hardship show in the experience: one trauma or one or two"
                    + " unresolved knots.");
            case MODEST -> sb.append(" At most one small regret; no tragedy.");
            case STABLE -> sb.append(" No trauma and no tragedy; an ordinary disappointment is enough.");
        }
        return sb.toString();
    }

    /**
     * The instruction appended to a batch generation prompt, derived from the batch size.
     *
     * The batch is a small sample, so a per-character hash could hand a six-person cast three
     * misfortunes; the quota keeps the batch itself close to the target mix.
     *
     * @param count people generated in this call
     *
     * @return prompt block, or an empty string when the count is not positive
     */
    public static String batchBlock(int count) {
        if (count <= 0) {
            return "";
        }
        int stable = (int) Math.round(count * 0.7);
        int modest = (int) Math.round(count * 0.2);
        int hard = Math.max(0, count - stable - modest);
        int afflicted = count >= 3 ? Math.max(1, (int) Math.round(count * 0.2)) : 0;
        return "[Life condition of this batch] Of these " + count + " people: about " + stable
                + " live comfortably, " + modest + " make do, " + hard + " are in real hardship; at most "
                + afflicted + " carries a chronic illness or disability, and only where age or trade"
                + " explains it. Do not give everyone a misfortune.";
    }

    /** Stable seed shared by the household band and the health band. */
    private static int seed(long projectId, String name) {
        return ("life:" + projectId + ":" + name.trim()).hashCode();
    }
}
