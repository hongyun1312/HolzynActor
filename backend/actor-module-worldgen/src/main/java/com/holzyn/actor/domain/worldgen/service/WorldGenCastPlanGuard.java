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

import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.shared.util.AgeDemography;
import lombok.extern.slf4j.Slf4j;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Keeps a generated cast dispersed, and keeps the planned kin pair honest.
 *
 * The roster prompt asks for eight people who live in eight different places; in practice a model that
 * is not pushed will still write two families, because that is what a character list looks like in its
 * training data. This guard is the code side of that requirement: it reads the declared names,
 * affiliations, trades and the one sibling pair, and reports what is not dispersed.
 *
 * What it deliberately does not do: rewrite a name, an affiliation or a trade. Those are written in the
 * world language and carry the model's intent; an edit here would produce a stranger ("陈阿桂" turned
 * into "林阿桂") with no reason behind it. The guard therefore spends one retry when the budget allows
 * it and accepts the roster afterwards, which is also what the age guard does: a world that is slightly
 * less dispersed is still a playable world, a world that fails to build is not.
 *
 * Freedoms kept on purpose: no threshold is tied to a culture. A family name is whatever two characters
 * visibly share (see {@link #familyNameOf}), a home is not in the roster at all (the map stage assigns
 * it), and a gender is compared only by "the pair declares two different words".
 */
@Slf4j
final class WorldGenCastPlanGuard {

    /** People allowed to share one family name. Above this the cast reads as one clan. */
    static final int SAME_FAMILY_NAME_MAX = 2;

    /** People allowed to share one affiliation; a settlement is bigger than one workshop. */
    static final int SAME_AFFILIATION_MAX = 2;

    /** Distinct affiliations an eight person cast must reach (four corners of the world). */
    static final int AFFILIATION_KINDS_AT_EIGHT = 4;

    /** Lower bound of distinct affiliations, for casts too small to reach the eight person target. */
    static final int AFFILIATION_KINDS_FLOOR = 2;

    /** How many violations the retry message quotes; a longer list drowns the instruction. */
    private static final int MESSAGE_ITEM_LIMIT = 4;

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private WorldGenCastPlanGuard() {
    }

    /**
     * Checks dispersion and the kin pair of a validated roster.
     *
     * Returns the roster untouched: nothing is rewritten here. When violations exist and a retry budget
     * remains, a {@link BizException} carries them back to the model; on the last attempt they are
     * logged and the roster is accepted.
     */
    static String enforce(String rosterJson, Long projectId, int castCount, boolean lastAttempt) {
        if (projectId == null || rosterJson == null || rosterJson.isBlank()) {
            return rosterJson;
        }
        JsonNode root;
        try {
            root = MAPPER.readTree(rosterJson);
        } catch (Exception e) {
            // The schema validator already accepted this text, so a parse failure is a bug here, not a
            // model problem: never block a world build on the guard.
            log.warn("[worldgen] 阵容分散守卫跳过：阵容 JSON 无法解析（{}）", e.getMessage());
            return rosterJson;
        }
        JsonNode characters = root.path(WorldGenSchemaValidator.ROSTER_KEY);
        if (!characters.isArray() || characters.isEmpty()) {
            return rosterJson;
        }
        List<String> violations = new ArrayList<>();
        AgeDemography.Plan plan = AgeDemography.planCast(projectId, castCount);
        checkNames(characters, plan, violations);
        checkAffiliations(characters, violations);
        checkOccupations(characters, violations);
        checkKinPair(characters, plan, violations);

        String summary = dispersionSummary(characters);
        if (violations.isEmpty()) {
            log.info("[worldgen] 阵容分散度达标：{}", summary);
            return rosterJson;
        }
        if (lastAttempt) {
            log.warn("[worldgen] 阵容分散度不足但已无重试预算，按原样接收：{} | {}", summary,
                    String.join("；", violations));
            return rosterJson;
        }
        log.warn("[worldgen] 阵容分散度不足，退回重试：{}", String.join("；", violations));
        throw new BizException("角色阵容不满足分散与亲缘计划：" + joinForMessage(violations)
                + "。请严格按 [Cohort plan] 的逐行年龄和 [Kin pairs] 的亲缘限制重写，"
                + "不同姓、不同归属、不同营生，各自独立居住");
    }

    /**
     * Duplicate names break every later name-to-id lookup; a shared family name is only legal for a
     * planned kin pair.
     *
     * The rule is "who shares a name", not "how many share one": a world with both a sibling and a
     * collateral pair may legitimately show two shared family names (both pairs are one family each),
     * which a plain cap of one would reject.
     */
    private static void checkNames(JsonNode characters, AgeDemography.Plan plan, List<String> violations) {
        Map<String, List<String>> byName = new LinkedHashMap<>();
        Map<String, List<Integer>> byFamily = new LinkedHashMap<>();
        List<String> names = new ArrayList<>();
        for (JsonNode item : characters) {
            String name = text(item, "name");
            names.add(name);
            if (name.isBlank()) {
                continue;
            }
            byName.computeIfAbsent(name.toLowerCase(Locale.ROOT), k -> new ArrayList<>()).add(name);
            String family = familyNameOf(name);
            if (!family.isEmpty()) {
                byFamily.computeIfAbsent(family, k -> new ArrayList<>()).add(names.size() - 1);
            }
        }
        for (List<String> same : byName.values()) {
            if (same.size() > 1) {
                violations.add("姓名重复「" + same.get(0) + "」共 " + same.size() + " 位");
            }
        }
        for (Map.Entry<String, List<Integer>> entry : byFamily.entrySet()) {
            List<Integer> positions = entry.getValue();
            if (positions.size() > SAME_FAMILY_NAME_MAX) {
                violations.add("同姓最多 " + SAME_FAMILY_NAME_MAX + " 位，实际「" + entry.getKey()
                        + "」姓有 " + positions.size() + " 位：" + namesAt(names, positions));
            } else if (positions.size() == SAME_FAMILY_NAME_MAX
                    && !isPlannedPair(plan, positions.get(0), positions.get(1))) {
                violations.add("「" + names.get(positions.get(0)) + "」与「" + names.get(positions.get(1))
                        + "」同姓但不在亲缘对里：核心角色除兄妹/旁系对外不得同姓");
            }
        }
    }

    /** Whether the two positions form one of the planned kin pairs. */
    private static boolean isPlannedPair(AgeDemography.Plan plan, int first, int second) {
        if (plan == null || first >= plan.size() || second >= plan.size()) {
            return false;
        }
        for (AgeDemography.CastPair pair : plan.pairs().pairs()) {
            if (pair.covers(first) && pair.covers(second)) {
                return true;
            }
        }
        return false;
    }

    private static String namesAt(List<String> names, List<Integer> positions) {
        List<String> out = new ArrayList<>(positions.size());
        for (Integer position : positions) {
            out.add(names.get(position));
        }
        return String.join("、", out);
    }

    /** Affiliation is what makes a cast feel like one corner of the world, so both spread and cap count. */
    private static void checkAffiliations(JsonNode characters, List<String> violations) {
        Map<String, List<String>> byAffiliation = new LinkedHashMap<>();
        int present = 0;
        for (JsonNode item : characters) {
            String affiliation = text(item, "affiliation");
            if (!affiliation.isBlank()) {
                present++;
                byAffiliation.computeIfAbsent(affiliation.toLowerCase(Locale.ROOT), k -> new ArrayList<>())
                        .add(text(item, "name"));
            }
        }
        for (List<String> same : byAffiliation.values()) {
            if (same.size() > SAME_AFFILIATION_MAX) {
                violations.add("同一归属最多 " + SAME_AFFILIATION_MAX + " 位，实际「" + same.get(0)
                        + "」有 " + same.size() + " 位：" + String.join("、", same));
            }
        }
        if (present < 2) {
            return;
        }
        int wanted = Math.min(AFFILIATION_KINDS_AT_EIGHT,
                Math.max(AFFILIATION_KINDS_FLOOR, (characters.size() + 1) / 2));
        int wantedHere = Math.min(wanted, present);
        if (byAffiliation.size() < wantedHere) {
            violations.add("归属只有 " + byAffiliation.size() + " 种（本批至少 " + wantedHere + " 种）："
                    + String.join("、", byAffiliation.keySet()));
        }
    }

    /** Two characters with the same trade read as one household's workforce instead of a society. */
    private static void checkOccupations(JsonNode characters, List<String> violations) {
        Map<String, List<String>> byOccupation = new LinkedHashMap<>();
        for (JsonNode item : characters) {
            String occupation = text(item, "occupation");
            if (!occupation.isBlank()) {
                byOccupation.computeIfAbsent(occupation.toLowerCase(Locale.ROOT), k -> new ArrayList<>())
                        .add(text(item, "name"));
            }
        }
        for (List<String> same : byOccupation.values()) {
            if (same.size() > 1) {
                violations.add("营生重复「" + same.get(0) + "」共 " + same.size() + " 位："
                        + String.join("、", same));
            }
        }
    }

    /**
     * Checks the planned sibling pair against the roster.
     *
     * Only two things are verifiable here: the pair must declare two different genders (one brother and
     * one sister) and the two declared ages must stay inside the sibling gap. The family name is not
     * required, because step siblings and world-specific naming make it a hint rather than a rule.
     */
    private static void checkKinPair(JsonNode characters, AgeDemography.Plan plan,
                                     List<String> violations) {
        AgeDemography.CastPair pair = plan.pairs().of(AgeDemography.PairKind.SIBLING);
        if (pair == null || characters.size() != plan.size()) {
            return;
        }
        JsonNode first = characters.get(pair.first());
        JsonNode second = characters.get(pair.second());
        String firstName = text(first, "name");
        String secondName = text(second, "name");
        String genderA = text(first, "gender");
        String genderB = text(second, "gender");
        if (genderA.isBlank() || genderB.isBlank() || genderA.equalsIgnoreCase(genderB)) {
            violations.add("第 " + (pair.first() + 1) + " 位「" + firstName + "」与第 " + (pair.second() + 1)
                    + " 位「" + secondName + "」是兄妹对，必须一男一女（写成不同性别），实际为「"
                    + genderA + "」与「" + genderB + "」");
        }
        Integer ageA = WorldGenCastAgeGuard.ageOf(first);
        Integer ageB = WorldGenCastAgeGuard.ageOf(second);
        if (ageA != null && ageB != null
                && Math.abs(ageA - ageB) > AgeDemography.SIBLING_AGE_GAP) {
            violations.add("兄妹对「" + firstName + "」（" + ageA + " 岁）与「" + secondName + "」（" + ageB
                    + " 岁）年龄差超过 " + AgeDemography.SIBLING_AGE_GAP + " 岁");
        }
    }

    /** One line of measured dispersion, for the log and the acceptance record. */
    private static String dispersionSummary(JsonNode characters) {
        Map<String, Boolean> families = new LinkedHashMap<>();
        Map<String, Boolean> affiliations = new LinkedHashMap<>();
        Map<String, Boolean> occupations = new LinkedHashMap<>();
        int named = 0;
        for (JsonNode item : characters) {
            String name = text(item, "name");
            String family = familyNameOf(name);
            if (!family.isEmpty()) {
                families.put(family, Boolean.TRUE);
            }
            if (!name.isBlank()) {
                named++;
            }
            String affiliation = text(item, "affiliation");
            if (!affiliation.isBlank()) {
                affiliations.put(affiliation.toLowerCase(Locale.ROOT), Boolean.TRUE);
            }
            String occupation = text(item, "occupation");
            if (!occupation.isBlank()) {
                occupations.put(occupation.toLowerCase(Locale.ROOT), Boolean.TRUE);
            }
        }
        return "人数 " + characters.size() + "、姓氏 " + families.size() + " 种、归属 " + affiliations.size()
                + " 种、营生 " + occupations.size() + " 种、姓名 " + named + " 个";
    }

    /**
     * Family name a player would read off a name.
     *
     * A CJK name leads with the family name, so the first character is it. A spaced name trails it, so
     * the last token is. A single token in another script carries no visible family name, and is
     * reported as unknown rather than guessed: guessing would give two unrelated people one surname.
     */
    static String familyNameOf(String name) {
        if (name == null) {
            return "";
        }
        String n = name.trim();
        if (n.isEmpty()) {
            return "";
        }
        String[] tokens = n.split("\\s+");
        if (tokens.length > 1) {
            return tokens[tokens.length - 1].toLowerCase(Locale.ROOT);
        }
        char first = n.charAt(0);
        return isHan(first) ? n.substring(0, 1) : "";
    }

    private static boolean isHan(char c) {
        return c >= '\u4e00' && c <= '\u9fff';
    }

    private static String text(JsonNode item, String field) {
        if (item == null || item.isMissingNode()) {
            return "";
        }
        JsonNode value = item.path(field);
        return value.isNull() || value.isMissingNode() ? "" : value.asText("").trim();
    }

    private static String joinForMessage(List<String> violations) {
        if (violations.size() <= MESSAGE_ITEM_LIMIT) {
            return String.join("；", violations);
        }
        return String.join("；", violations.subList(0, MESSAGE_ITEM_LIMIT))
                + "；另有 " + (violations.size() - MESSAGE_ITEM_LIMIT) + " 项";
    }
}
