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

package com.holzyn.actor.domain.worldgen.service;

import com.holzyn.actor.shared.util.AgeDemography;
import com.holzyn.actor.shared.util.RelationCodes;

/**
 * Catalog of relation codes and their limits, written for the relation web prompt.
 *
 * The catalog is code, not template text, because the numbers live in the vocabulary and the age
 * rules: a cap edited in one place would otherwise keep promising the model two parents while the
 * parser only accepted one. Keeping it here also means the prompt says nothing culture specific --
 * a space station and a river town get the same nine codes, and the words a player reads come from
 * the model in the world language.
 */
final class RelationWebCatalog {

    private RelationWebCatalog() {
    }

    /**
     * The {@code relationCatalog} variable: codes, per-person caps, age rules and the dispersion
     * limits that apply to a core cast.
     */
    static String promptBlock() {
        StringBuilder sb = new StringBuilder();
        sb.append("[Relation catalog] The server knows these codes. Put one in \"type\" and never invent")
                .append(" another; never write an age, because the server derives ages from the code and the")
                .append(" anchor's age.\n");
        appendCode(sb, RelationCodes.PARENT, "the target is the anchor's parent",
                AgeDemography.PARENT_AGE_GAP + " to " + AgeDemography.PARENT_MAX_GAP
                        + " years older, never past " + AgeDemography.MAX_AGE
                        + "; the anchor must be under " + (AgeDemography.MAX_AGE - AgeDemography.PARENT_AGE_GAP));
        appendCode(sb, RelationCodes.CHILD, "the target is the anchor's child",
                "at least " + AgeDemography.PARENT_AGE_GAP + " years younger, never under "
                        + AgeDemography.MIN_AGE + "; the anchor must be at least "
                        + (AgeDemography.MIN_AGE + AgeDemography.PARENT_AGE_GAP));
        appendCode(sb, RelationCodes.SIBLING, "siblings, both directions",
                "one brother and one sister, one family name, ages within "
                        + AgeDemography.SIBLING_AGE_GAP + " years");
        appendCode(sb, RelationCodes.SPOUSE, "married, both directions",
                "ages within " + AgeDemography.SPOUSE_AGE_GAP + " years");
        appendCode(sb, RelationCodes.MENTOR, "the target teaches the anchor",
                "8 to " + AgeDemography.MENTOR_MAX_GAP + " years older; the anchor must be under "
                        + (AgeDemography.MAX_AGE - 8));
        appendCode(sb, RelationCodes.DISCIPLE, "the target learns from the anchor",
                "at least 8 years younger, never under " + AgeDemography.MIN_AGE
                        + "; the anchor must be at least " + (AgeDemography.MIN_AGE + 8));
        appendCode(sb, RelationCodes.FRIEND, "close companion, both directions",
                "ages within " + AgeDemography.FRIEND_AGE_GAP + " years");
        appendCode(sb, RelationCodes.RIVAL, "standing antagonist, both directions",
                "ages within " + AgeDemography.RIVAL_AGE_GAP + " years");
        appendCode(sb, RelationCodes.KIN_COLLATERAL, "distant kin: cousins, kin by marriage",
                "ages within " + AgeDemography.COLLATERAL_AGE_GAP
                        + " years, and no parent, child or sibling bond");
        sb.append("Limits that follow from the catalog:\n");
        sb.append("- Two to four entries per core character in total, counting relations and attached")
                .append(" people together. One relation may serve both of its members.\n");
        sb.append("- A blood tie between two core characters exists only where [Kin pairs] names that pair,")
                .append(" and the whole cast holds at most one sibling pair and one collateral pair. When")
                .append(" [Kin pairs] says none, the cast has no blood tie inside it at all.\n");
        sb.append("- Between two core characters only ").append(RelationCodes.SIBLING).append(" and ")
                .append(RelationCodes.KIN_COLLATERAL).append(" are allowed: nobody in the cast is another")
                .append(" core character's parent, child or spouse, and no two of them share a household.\n");
        sb.append("- attached: the people a core character is missing. The anchor must be one of the cast")
                .append(" names, and the person you describe is someone new, living on their own.\n");
        sb.append("- cohabit stays false unless that person truly lives under the anchor's roof; at most")
                .append(" one such pair exists in a world.");
        return sb.toString();
    }

    private static void appendCode(StringBuilder sb, String code, String meaning, String limit) {
        sb.append("- ").append(code).append(" (at most ").append(RelationCodes.maxPerPerson(code))
                .append("): ").append(meaning).append("; ").append(limit).append(".\n");
    }
}
