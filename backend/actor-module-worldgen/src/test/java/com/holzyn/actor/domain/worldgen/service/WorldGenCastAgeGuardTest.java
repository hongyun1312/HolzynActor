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
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The age guard on the cast roster: leave a compliant cast alone, rewrite a deviating one, ask again when
 * the plan was ignored.
 */
class WorldGenCastAgeGuardTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static final long WORLD = 77L;

    @Test
    @DisplayName("按计划给出的阵容原样返回（一个字节都不动）")
    void compliantRosterIsLeftAlone() {
        AgeDemography.Plan plan = AgeDemography.planCast(WORLD, 8);
        String roster = rosterOf(plan.ages());
        assertEquals(roster, WorldGenCastAgeGuard.enforce(roster, WORLD, 8, false));
    }

    @Test
    @DisplayName("偏离计划的年轻人被拉回年轻带；36-65 的户主不动（带内即合规）")
    void deviatingRosterIsCorrectedOnTheLastAttempt() throws Exception {
        AgeDemography.Plan plan = AgeDemography.planCast(WORLD, 8);
        List<Integer> allMiddleAged = new ArrayList<>();
        for (int i = 0; i < plan.size(); i++) {
            allMiddleAged.add(45);
        }
        String corrected = WorldGenCastAgeGuard.enforce(rosterOf(allMiddleAged), WORLD, 8, true);
        List<Integer> ages = agesOf(corrected);
        assertEquals(plan.size(), ages.size());
        for (int i = 0; i < ages.size(); i++) {
            assertTrue(plan.band(i).contains(ages.get(i)),
                    "第 " + i + " 位仍在计划带外：" + ages.get(i) + " / " + plan.band(i).label());
            if (plan.band(i).max() < 36) {
                assertEquals(plan.slots().get(i).age(), ages.get(i), "年轻带越界必须回到计划年龄");
            }
        }
    }

    @Test
    @DisplayName("整体写成中年人且还有重试预算：退回重试，而不是把小梅改老爷")
    void ignoredPlanAsksForAnotherAttempt() {
        AgeDemography.Plan plan = AgeDemography.planCast(WORLD, 8);
        List<Integer> allMiddleAged = new ArrayList<>();
        for (int i = 0; i < plan.size(); i++) {
            allMiddleAged.add(48);
        }
        BizException e = assertThrows(BizException.class,
                () -> WorldGenCastAgeGuard.enforce(rosterOf(allMiddleAged), WORLD, 8, false));
        assertTrue(e.getMessage().contains("年龄结构偏离计划"), e.getMessage());
    }

    @Test
    @DisplayName("人数与计划不符：有预算就重试，没预算就按原样接收（不阻断建世界）")
    void wrongCountRetriesThenAccepts() {
        String shortRoster = rosterOf(List.of(24, 22, 21));
        BizException e = assertThrows(BizException.class,
                () -> WorldGenCastAgeGuard.enforce(shortRoster, WORLD, 8, false));
        assertTrue(e.getMessage().contains("年龄计划"), e.getMessage());
        assertEquals(shortRoster, WorldGenCastAgeGuard.enforce(shortRoster, WORLD, 8, true));
    }

    @Test
    @DisplayName("年龄解析：数字 / 区间 / 空值")
    void ageIsReadFromTheDeclaredForm() {
        assertEquals(33, WorldGenCastAgeGuard.ageOf(MAPPER.readTree("{\"age\":33}")));
        assertEquals(40, WorldGenCastAgeGuard.ageOf(MAPPER.readTree("{\"age\":\"40~50\"}")));
        assertEquals(22, WorldGenCastAgeGuard.ageOf(MAPPER.readTree("{\"age\":\"22 岁\"}")));
        assertNull(WorldGenCastAgeGuard.ageOf(MAPPER.readTree("{\"age\":\"\"}")));
        assertNull(WorldGenCastAgeGuard.ageOf(MAPPER.readTree("{}")));
    }

    @Test
    @DisplayName("没有世界 ID 时不动手（离线/桩环境）")
    void nullWorldSkipsTheGuard() {
        String roster = rosterOf(List.of(45, 45, 45));
        assertEquals(roster, WorldGenCastAgeGuard.enforce(roster, null, 3, false));
    }

    private static String rosterOf(List<Integer> ages) {
        StringBuilder sb = new StringBuilder("{\"characters\":[");
        for (int i = 0; i < ages.size(); i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append("{\"name\":\"角色").append(i + 1).append("\",\"role\":\"村民\",\"importance\":\"minor\",")
                    .append("\"gender\":\"男\",\"race\":\"人类\",\"age\":\"").append(ages.get(i)).append("\",")
                    .append("\"affiliation\":\"某户\",\"occupation\":\"农户\",\"tagline\":\"沉得住气\"}");
        }
        return sb.append("]}").toString();
    }

    private List<Integer> agesOf(String rosterJson) throws Exception {
        JsonNode root = MAPPER.readTree(rosterJson);
        List<Integer> ages = new ArrayList<>();
        for (JsonNode item : root.path("characters")) {
            ages.add(WorldGenCastAgeGuard.ageOf(item));
        }
        return ages;
    }
}
