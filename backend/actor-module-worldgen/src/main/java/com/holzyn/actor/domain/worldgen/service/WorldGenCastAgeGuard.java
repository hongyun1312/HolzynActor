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
import tools.jackson.databind.node.ObjectNode;

import java.util.ArrayList;
import java.util.List;

/**
 * Keeps a generated cast on the age plan.
 *
 * <p>The roster prompt carries the plan, but a model can still answer with the same middle-aged
 * archetypes, so the answer is checked before it becomes the input of the per-character depth stage.</p>
 *
 * <p><b>Three levels, cheapest first</b>:</p>
 * <ol>
 *   <li>a cast that follows the plan is left exactly as written;</li>
 *   <li>a cast that mostly follows it has only its deviating ages rewritten to the planned value, which
 *       costs no extra model call;</li>
 *   <li>a cast that ignored the plan (or came back with the wrong number of people) is sent back for one
 *       more attempt, because rewriting it would invert every role: a shopkeeper turned into a
 *       twenty-year-old is worse than the ageing we set out to fix.</li>
 * </ol>
 *
 * <p>The rewrite also reaches the depth stage: the validated roster is the upstream output that the batch
 * node reads, so a corrected age is the one the deep profile is written around.</p>
 */
@Slf4j
final class WorldGenCastAgeGuard {

    /** Compliance below this is treated as "the plan was ignored" and costs one more attempt. */
    private static final double RETRY_THRESHOLD = 0.5;

    /** First number of an age value, so a range such as {@code 40~50} reads as 40. */
    private static final java.util.regex.Pattern FIRST_NUMBER = java.util.regex.Pattern.compile("\\d+");

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private WorldGenCastAgeGuard() {
    }

    /**
     * Applies the age plan to a validated roster.
     *
     * @param rosterJson validated roster JSON ({@code {"characters": [...]}})
     *
     * @param projectId world id (plan seed); a null id skips the guard
     *
     * @param castCount requested cast size (plan size)
     *
     * @param lastAttempt true when no retry budget is left: correct locally instead of asking again
     *
     * @return roster JSON whose ages follow the plan (unchanged when it already did)
     *
     * @throws BizException when the cast deviates too far and a retry is still available
     */
    static String enforce(String rosterJson, Long projectId, int castCount, boolean lastAttempt) {
        if (projectId == null || rosterJson == null || rosterJson.isBlank()) {
            return rosterJson;
        }
        JsonNode root;
        try {
            root = MAPPER.readTree(rosterJson);
        } catch (Exception e) {
            // The schema validator already accepted this text, so a parse failure here is a bug, not a
            // model problem: return it rather than block a world build on the guard.
            log.warn("[worldgen] 年龄计划守卫跳过：阵容 JSON 无法解析（{}）", e.getMessage());
            return rosterJson;
        }
        JsonNode characters = root.path(WorldGenSchemaValidator.ROSTER_KEY);
        if (!characters.isArray() || characters.isEmpty()) {
            return rosterJson;
        }
        AgeDemography.Plan plan = AgeDemography.planCast(projectId, castCount);
        int size = characters.size();
        if (size != plan.size()) {
            String message = "角色阵容人数 " + size + " 与年龄计划 " + plan.size()
                    + " 不一致：必须按 [Cohort plan] 逐行输出，恰好 " + plan.size() + " 位";
            if (lastAttempt) {
                log.warn("[worldgen] 年龄计划：人数不符但已无重试预算，按原样接收（{}）", message);
                return rosterJson;
            }
            throw new BizException(message);
        }
        List<Integer> ages = new ArrayList<>(size);
        for (JsonNode item : characters) {
            ages.add(ageOf(item));
        }
        double ratio = AgeDemography.bandRatio(ages, plan);
        if (ratio < RETRY_THRESHOLD && !lastAttempt) {
            throw new BizException("年龄结构偏离计划（" + Math.round(ratio * 100) + "% 落在计划区间内）："
                    + "严格执行 [Cohort plan] 每行给定的年龄，不得把年轻角色写成中年");
        }
        AgeDemography.Correction correction = AgeDemography.align(ages, plan);
        log.info("[worldgen] 年龄计划：符合率 {}%，本地校正 {} 位 | {}", Math.round(ratio * 100),
                correction.changed(), AgeDemography.distribution("cast", correction.ages(),
                        AgeDemography.Mode.CAST));
        if (!correction.touched()) {
            return rosterJson;
        }
        ObjectNode out = (ObjectNode) root;
        JsonNode target = out.get(WorldGenSchemaValidator.ROSTER_KEY);
        for (int i = 0; i < target.size(); i++) {
            ((ObjectNode) target.get(i)).put("age", String.valueOf(correction.ages().get(i)));
        }
        return MAPPER.writeValueAsString(out);
    }

    /**
     * Reads the declared age of one roster entry.
     *
     * <p>Only the first number is taken: the roster format allows a range such as {@code 40~50}, and
     * stripping every non-digit would turn that into 405.</p>
     *
     * @param item roster entry
     *
     * @return age in game years, or null when the value carries no number
     */
    static Integer ageOf(JsonNode item) {
        if (item == null || item.isMissingNode()) {
            return null;
        }
        JsonNode age = item.path("age");
        if (age.isNumber()) {
            return age.asInt();
        }
        java.util.regex.Matcher m = FIRST_NUMBER.matcher(age.asText(""));
        if (!m.find()) {
            return null;
        }
        try {
            return Integer.parseInt(m.group());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
