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
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The dispersion guard on the cast roster: a spread cast is left alone, a clustered one costs one retry,
 * and the last attempt is accepted rather than failing the world.
 */
class WorldGenCastPlanGuardTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static final long WORLD = 21L;

    private static final int CAST = 8;

    private static final String[] NAMES = {"陈一", "林二", "沈三", "赵四", "钱五", "孙六", "李七", "周八"};

    private static final String[] AFFILIATIONS = {"东村", "西村", "南村", "北村", "河东", "河西", "山前", "山后"};

    private static final String[] OCCUPATIONS = {"木匠", "渔夫", "货郎", "郎中", "教书先生", "铁匠", "船工", "裁缝"};

    @Test
    @DisplayName("达标的分散阵容原样返回：不重试、不改写任何字段")
    void dispersedRosterIsLeftAlone() {
        String roster = rosterOf(AgeDemography.planCast(WORLD, CAST));
        assertEquals(roster, WorldGenCastPlanGuard.enforce(roster, WORLD, CAST, false));
        assertEquals(roster, WorldGenCastPlanGuard.enforce(roster, WORLD, CAST, true));
    }

    @Test
    @DisplayName("三个人同姓：退回重试；末次放行并留告警（不阻断建世界）")
    void threePeopleSharingOneFamilyNameRetries() throws Exception {
        String roster = rosterOf(AgeDemography.planCast(WORLD, CAST));
        roster = patch(roster, 1, "name", "陈二");
        roster = patch(roster, 2, "name", "陈三");
        BizException e = rejected(roster, WORLD);
        assertTrue(e.getMessage().contains("同姓"), e.getMessage());
        assertEquals(roster, WorldGenCastPlanGuard.enforce(roster, WORLD, CAST, true));
    }

    @Test
    @DisplayName("同姓只能出现在亲缘对里：两对计划外的同姓退回重试")
    void sharedFamilyNameOutsideAPlannedPairRetries() throws Exception {
        String roster = rosterOf(AgeDemography.planCast(WORLD, CAST));
        roster = patch(roster, 1, "name", "陈二");
        roster = patch(roster, 4, "name", "沈五");
        BizException e = rejected(roster, WORLD);
        assertTrue(e.getMessage().contains("不在亲缘对里"), e.getMessage());
    }

    @Test
    @DisplayName("两对亲缘对各自同姓是合法的：兄妹一对姓、旁系一对姓不算违反分散")
    void bothPlannedPairsMayShareFamilyNames() throws Exception {
        long world = worldWithBothPairs();
        AgeDemography.Plan plan = AgeDemography.planCast(world, CAST);
        AgeDemography.CastPair sibling = plan.pairs().of(AgeDemography.PairKind.SIBLING);
        AgeDemography.CastPair collateral = plan.pairs().of(AgeDemography.PairKind.COLLATERAL);
        String roster = rosterOf(plan);
        roster = patch(roster, sibling.first(), "name", "芦一");
        roster = patch(roster, sibling.second(), "name", "芦二");
        roster = patch(roster, collateral.first(), "name", "阮三");
        roster = patch(roster, collateral.second(), "name", "阮四");
        assertEquals(roster, WorldGenCastPlanGuard.enforce(roster, world, CAST, false));
    }

    @Test
    @DisplayName("同一归属最多 2 人：第 3 个同归属退回重试")
    void threePeopleInOneAffiliationRetry() throws Exception {
        String roster = rosterOf(AgeDemography.planCast(WORLD, CAST));
        roster = patch(roster, 1, "affiliation", AFFILIATIONS[0]);
        roster = patch(roster, 2, "affiliation", AFFILIATIONS[0]);
        BizException e = rejected(roster, WORLD);
        assertTrue(e.getMessage().contains("同一归属"), e.getMessage());
    }

    @Test
    @DisplayName("8 人要铺开：归属只有 2 种时退回重试")
    void narrowAffiliationSpreadRetries() throws Exception {
        String roster = rosterOf(AgeDemography.planCast(WORLD, CAST));
        for (int i = 0; i < CAST; i++) {
            roster = patch(roster, i, "affiliation", i % 2 == 0 ? "东村" : "西村");
        }
        BizException e = rejected(roster, WORLD);
        assertTrue(e.getMessage().contains("归属只有 2 种"), e.getMessage());
    }

    @Test
    @DisplayName("营生同批不重复：两人同行退回重试")
    void sameOccupationRetries() throws Exception {
        String roster = rosterOf(AgeDemography.planCast(WORLD, CAST));
        roster = patch(roster, 1, "occupation", OCCUPATIONS[0]);
        BizException e = rejected(roster, WORLD);
        assertTrue(e.getMessage().contains("营生重复"), e.getMessage());
    }

    @Test
    @DisplayName("姓名重复直接退回：后面按名字找 id 的链路会全错位")
    void duplicatedNameRetries() throws Exception {
        String roster = rosterOf(AgeDemography.planCast(WORLD, CAST));
        roster = patch(roster, 1, "name", NAMES[0]);
        BizException e = rejected(roster, WORLD);
        assertTrue(e.getMessage().contains("姓名重复"), e.getMessage());
    }

    @Test
    @DisplayName("兄妹对必须一男一女：两行同性别退回重试")
    void siblingPairWithSameGenderRetries() throws Exception {
        long world = worldWithSiblingPair();
        AgeDemography.Plan plan = AgeDemography.planCast(world, CAST);
        AgeDemography.CastPair pair = plan.pairs().of(AgeDemography.PairKind.SIBLING);
        String roster = rosterOf(plan);
        roster = patch(roster, pair.first(), "gender", "男");
        roster = patch(roster, pair.second(), "gender", "男");
        BizException e = rejected(roster, world);
        assertTrue(e.getMessage().contains("一男一女"), e.getMessage());

        String fixed = patch(roster, pair.second(), "gender", "女");
        assertEquals(fixed, WorldGenCastPlanGuard.enforce(fixed, world, CAST, false));
    }

    @Test
    @DisplayName("没有世界 ID 时不动手（离线与桩环境）")
    void nullWorldSkipsTheGuard() {
        String roster = rosterOf(AgeDemography.planCast(WORLD, CAST));
        assertEquals(roster, WorldGenCastPlanGuard.enforce(roster, null, CAST, false));
    }

    @Test
    @DisplayName("姓氏读取：中文取首字，西文取名尾，单词西文名不算同姓")
    void familyNameFollowsTheScript() {
        assertEquals("陈", WorldGenCastPlanGuard.familyNameOf("陈阿桂"));
        assertEquals("smith", WorldGenCastPlanGuard.familyNameOf("Anna Smith"));
        assertEquals("", WorldGenCastPlanGuard.familyNameOf("Grover"));
        assertEquals("", WorldGenCastPlanGuard.familyNameOf("  "));
        assertEquals("", WorldGenCastPlanGuard.familyNameOf(null));
        assertFalse(WorldGenCastPlanGuard.familyNameOf("欧阳明").isEmpty());
    }

    @Test
    @DisplayName("真机产出的阵容直接通过：两对亲缘对各自同姓、八种归属、八种营生")
    void realModelRosterPasses() {
        // Kept verbatim from a real roster call (eight person cast, both pairs planned): it is the case
        // that proves the rule is "only a planned pair may share a family name", not "one pair at most".
        String roster = """
                {"characters":[
                  {"name":"芦知潮","role":"渡口摆渡船娘","importance":"protagonist","gender":"女","race":"人族","age":"25","affiliation":"老渡街","occupation":"摆渡撑船","tagline":"认水路不认来处"},
                  {"name":"阮阿篾","role":"柳湾竹铺学徒","importance":"minor","gender":"男","race":"人族","age":"22","affiliation":"柳湾竹作","occupation":"编竹","tagline":"手上竹痕未退"},
                  {"name":"卫绫","role":"盐号晒盐学徒","importance":"minor","gender":"女","race":"人族","age":"20","affiliation":"丰益盐号","occupation":"晒盐","tagline":"咸汗里讨生活"},
                  {"name":"芦承川","role":"船行跑街伙计","importance":"important","gender":"男","race":"人族","age":"25","affiliation":"通济船行","occupation":"船务跑街","tagline":"嘴快腿也快"},
                  {"name":"石阿螺","role":"渡口渔家女","importance":"minor","gender":"女","race":"人族","age":"19","affiliation":"老渡街渔户","occupation":"打渔","tagline":"天亮前就下水"},
                  {"name":"阮采薇","role":"柳湾新户渔家女","importance":"minor","gender":"女","race":"人族","age":"19","affiliation":"柳湾拓户","occupation":"捕鱼晒鱼干","tagline":"网破了自己缝"},
                  {"name":"桑际","role":"私塾教书先生","importance":"minor","gender":"男","race":"人族","age":"30","affiliation":"柳湾私塾","occupation":"教书","tagline":" chalk灰沾满袖口"},
                  {"name":"裴敬","role":"乡约账房先生","importance":"important","gender":"男","race":"人族","age":"43","affiliation":"渡口乡约","occupation":"管账","tagline":"一笔一笔都记着"}
                ]}
                """;
        assertEquals(roster, WorldGenCastPlanGuard.enforce(roster, 5L, CAST, false));
    }

    private static BizException rejected(String roster, long world) {
        return assertThrows(BizException.class,
                () -> WorldGenCastPlanGuard.enforce(roster, world, CAST, false));
    }

    private static long worldWithSiblingPair() {
        for (long world = 1; world <= 200; world++) {
            if (AgeDemography.planCast(world, CAST).pairs().of(AgeDemography.PairKind.SIBLING) != null) {
                return world;
            }
        }
        throw new IllegalStateException("200 个世界都没有排出兄妹对");
    }

    private static long worldWithBothPairs() {
        for (long world = 1; world <= 400; world++) {
            if (AgeDemography.planCast(world, CAST).pairs().size() == 2) {
                return world;
            }
        }
        throw new IllegalStateException("400 个世界都没有同时排出两对亲缘对");
    }

    /** A roster that satisfies every rule: one home, one trade, one affiliation per person. */
    private static String rosterOf(AgeDemography.Plan plan) {
        ObjectNode root = MAPPER.createObjectNode();
        ArrayNode list = root.putArray("characters");
        for (int i = 0; i < plan.size(); i++) {
            ObjectNode item = list.addObject();
            item.put("name", NAMES[i % NAMES.length]);
            item.put("role", "村民");
            item.put("importance", "minor");
            item.put("gender", i % 2 == 0 ? "男" : "女");
            item.put("race", "人类");
            item.put("age", String.valueOf(plan.slots().get(i).age()));
            item.put("affiliation", AFFILIATIONS[i % AFFILIATIONS.length]);
            item.put("occupation", OCCUPATIONS[i % OCCUPATIONS.length]);
            item.put("tagline", "沉得住气");
        }
        return MAPPER.writeValueAsString(root);
    }

    private static String patch(String rosterJson, int index, String field, String value) throws Exception {
        ObjectNode root = (ObjectNode) MAPPER.readTree(rosterJson);
        ArrayNode list = (ArrayNode) root.get("characters");
        ((ObjectNode) list.get(index)).put(field, value);
        return MAPPER.writeValueAsString(root);
    }
}
