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
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Age plan behaviour: cohort shares, the absent households, the kin pairs, the rewrite and the prompt text.
 */
class AgeDemographyTest {

    @Test
    @DisplayName("① 12 人阵容按 75/15/10 落成 9/2/1：年轻占大头，仍留得住持重角色")
    void castOfTwelveFollowsTheShares() {
        AgeDemography.Plan plan = AgeDemography.planCast(7L, 12);
        assertEquals(12, plan.size());
        assertEquals(9, plan.countOf(AgeDemography.Cohort.YOUNG), plan.summary());
        assertEquals(2, plan.countOf(AgeDemography.Cohort.PRIME), plan.summary());
        assertEquals(1, plan.countOf(AgeDemography.Cohort.ESTABLISHED), plan.summary());
        assertTrue(plan.shareOf(AgeDemography.Cohort.YOUNG) >= 0.7, plan.summary());
    }

    @Test
    @DisplayName("② 计划里没有户：槽位只剩 序号/年龄/性别/梯度 四个字段，提示词也不提 household")
    void thePlanCarriesNoHousehold() {
        var components = AgeDemography.Slot.class.getRecordComponents();
        assertEquals(4, components.length, "Slot 只应有 index/age/male/cohort 四个字段");
        Set<String> names = new HashSet<>();
        for (var component : components) {
            names.add(component.getName());
        }
        assertEquals(Set.of("index", "age", "male", "cohort"), names);

        String block = AgeDemography.promptBlockForCast(AgeDemography.planCast(7L, 8));
        assertFalse(block.contains("Household lines"), "阵容提示词不能再按户分组：\n" + block);
        assertFalse(block.contains("head of household"), "阵容提示词不能再出现户主：\n" + block);
        assertFalse(block.contains("household 1:"), "阵容提示词不能再给户编号：\n" + block);
        assertTrue(block.contains("not a member of another line's household"), "必须明说每人独立成家：\n" + block);
        String residentBlock = AgeDemography.promptBlockForResidents(AgeDemography.planResidents(7L, 5, 1));
        assertFalse(residentBlock.contains("Household lines"), residentBlock);
        assertTrue(residentBlock.contains("not one household"), residentBlock);
    }

    @Test
    @DisplayName("③ 年龄永远落在 18~70：不生成未成年人，也不越过上限")
    void agesStayInsideTheGeneratableBand() {
        for (int n = 1; n <= AgeDemography.MAX_CAST_SIZE; n++) {
            AgeDemography.Plan plan = AgeDemography.planCast(3L, n);
            assertEquals(n, plan.size(), "人数必须等于请求人数：" + n);
            for (AgeDemography.Slot slot : plan.slots()) {
                assertTrue(slot.age() >= AgeDemography.MIN_AGE, "出现未成年人：" + slot.age());
                assertTrue(slot.age() <= AgeDemography.MAX_AGE, "超过上限：" + slot.age());
            }
        }
    }

    @Test
    @DisplayName("④ 人数从 6 到 20，年轻始终是主群体")
    void youngStayTheMajorityAtEverySize() {
        for (int n = 6; n <= AgeDemography.MAX_CAST_SIZE; n++) {
            for (long world = 1; world <= 10; world++) {
                AgeDemography.Plan plan = AgeDemography.planCast(world, n);
                assertTrue(plan.shareOf(AgeDemography.Cohort.YOUNG) >= 0.6,
                        "n=" + n + " 年轻占比过低：" + plan.summary());
            }
        }
    }

    @Test
    @DisplayName("⑤ 计划是纯函数：同世界同人数同结果（含亲缘对）；换世界换结果")
    void planIsDeterministicPerWorld() {
        AgeDemography.Plan first = AgeDemography.planCast(42L, 12);
        AgeDemography.Plan again = AgeDemography.planCast(42L, 12);
        assertEquals(first, again, "同参数必须同计划（年龄与亲缘对都算在内）");
        AgeDemography.Plan other = AgeDemography.planCast(43L, 12);
        assertNotEquals(first.ages(), other.ages(), "不同世界应得到不同年龄");
    }

    @Test
    @DisplayName("⑥ 居民批次：年轻 18-28 约占四成，且批次里带老人")
    void residentBatchKeepsTheYoungShareAndCarriesTheOld() {
        AgeDemography.Plan plan = AgeDemography.planResidents(9L, 5, 1);
        assertEquals(5, plan.size());
        assertEquals(2, plan.countOf(AgeDemography.Cohort.YOUNG), plan.summary());
        assertEquals(1, plan.countOf(AgeDemography.Cohort.ELDER), plan.summary());
        for (AgeDemography.Slot slot : plan.slots()) {
            if (slot.cohort() == AgeDemography.Cohort.YOUNG) {
                assertTrue(slot.age() >= 18 && slot.age() <= 28, "年轻带越界：" + slot.age());
            }
            if (slot.cohort() == AgeDemography.Cohort.ELDER) {
                assertTrue(slot.age() >= 56 && slot.age() <= AgeDemography.MAX_AGE, "老年带越界：" + slot.age());
            }
        }
        assertTrue(plan.pairs().isEmpty(), "居民批次不排亲缘对");
    }

    @Test
    @DisplayName("⑦ 兄妹对：一男一女、同代、差 ≤8；旁系对不与人重叠；每批最多各 1 对")
    void kinPairsAreSparseAndLegal() {
        int siblingWorlds = 0;
        int collateralWorlds = 0;
        int worlds = 400;
        for (long world = 1; world <= worlds; world++) {
            AgeDemography.Plan plan = AgeDemography.planCast(world, 8);
            AgeDemography.PairPlan pairs = plan.pairs();
            assertTrue(pairs.size() <= 2, "每批最多 1 对兄妹 + 1 对旁系：world=" + world);
            AgeDemography.CastPair sibling = pairs.of(AgeDemography.PairKind.SIBLING);
            AgeDemography.CastPair collateral = pairs.of(AgeDemography.PairKind.COLLATERAL);
            if (sibling != null) {
                siblingWorlds++;
                AgeDemography.Slot a = plan.slots().get(sibling.first());
                AgeDemography.Slot b = plan.slots().get(sibling.second());
                assertNotEquals(a.male(), b.male(), "兄妹对必须一男一女：world=" + world);
                assertEquals(AgeDemography.Cohort.YOUNG, a.cohort(), "兄妹对取同代：world=" + world);
                assertEquals(AgeDemography.Cohort.YOUNG, b.cohort(), "兄妹对取同代：world=" + world);
                assertTrue(Math.abs(a.age() - b.age()) <= AgeDemography.SIBLING_AGE_GAP,
                        "兄妹年龄差越界：world=" + world + " " + a.age() + "/" + b.age());
            }
            if (collateral != null) {
                collateralWorlds++;
                AgeDemography.Slot a = plan.slots().get(collateral.first());
                AgeDemography.Slot b = plan.slots().get(collateral.second());
                assertEquals(AgeDemography.Cohort.YOUNG, a.cohort(), "旁系对取同代：world=" + world);
                assertTrue(Math.abs(a.age() - b.age()) <= AgeDemography.COLLATERAL_AGE_GAP,
                        "旁系年龄差越界：world=" + world);
                if (sibling != null) {
                    Set<Integer> taken = Set.of(sibling.first(), sibling.second());
                    assertFalse(taken.contains(collateral.first()) || taken.contains(collateral.second()),
                            "两对不能共用同一个人：world=" + world);
                }
            }
        }
        double siblingShare = (double) siblingWorlds / worlds;
        double collateralShare = (double) collateralWorlds / worlds;
        assertTrue(siblingShare >= 0.15 && siblingShare <= 0.35,
                "兄妹对应是小概率（约 25%），实际 " + Math.round(siblingShare * 100) + "%");
        assertTrue(collateralShare >= 0.05 && collateralShare <= 0.25,
                "旁系对应更罕见（约 15%），实际 " + Math.round(collateralShare * 100) + "%");
        assertTrue(collateralShare < siblingShare, "旁系比兄妹更罕见");
    }

    @Test
    @DisplayName("⑧ 小阵容（<4 人）不排亲缘对：三个人还要各自住开")
    void tinyCastHasNoKinPair() {
        for (int n = 1; n < AgeDemography.MIN_PAIR_CAST_SIZE; n++) {
            for (long world = 1; world <= 20; world++) {
                assertTrue(AgeDemography.planCast(world, n).pairs().isEmpty(),
                        "n=" + n + " 不应有亲缘对：world=" + world);
            }
        }
    }

    @Test
    @DisplayName("⑨ 校正只改写越界的那几条，带内原值保留")
    void alignRewritesOnlyOutOfBandAges() {
        AgeDemography.Plan plan = AgeDemography.planCast(5L, 12);
        List<Integer> generated = new ArrayList<>(plan.ages());
        int establishedAt = indexOf(plan, AgeDemography.Cohort.ESTABLISHED);
        int youngAt = indexOf(plan, AgeDemography.Cohort.YOUNG);
        generated.set(establishedAt, 25);
        generated.set(youngAt, 55);
        AgeDemography.Correction correction = AgeDemography.align(generated, plan);
        assertEquals(2, correction.changed());
        assertEquals(plan.slots().get(establishedAt).age(), correction.ages().get(establishedAt));
        assertEquals(plan.slots().get(youngAt).age(), correction.ages().get(youngAt));
        for (int i = 0; i < generated.size(); i++) {
            if (i != establishedAt && i != youngAt) {
                assertEquals(generated.get(i), correction.ages().get(i), "带内年龄不得被改写：" + i);
            }
        }
    }

    private static int indexOf(AgeDemography.Plan plan, AgeDemography.Cohort cohort) {
        for (AgeDemography.Slot slot : plan.slots()) {
            if (slot.cohort() == cohort) {
                return slot.index();
            }
        }
        throw new IllegalStateException("计划里没有该梯度：" + cohort);
    }

    @Test
    @DisplayName("⑩ 截断的批次按前缀对齐；超长列表不动（多出来的人没有对应槽位）")
    void alignHandlesShorterAndLongerLists() {
        AgeDemography.Plan plan = AgeDemography.planCast(5L, 12);
        List<Integer> shorter = List.of(30, 31, 32);
        AgeDemography.Correction prefix = AgeDemography.align(shorter, plan);
        assertEquals(3, prefix.ages().size(), "前缀对齐不得改变长度");
        assertEquals(plan.slots().get(0).age(), prefix.ages().get(0));

        List<Integer> longer = new ArrayList<>(plan.ages());
        longer.add(44);
        AgeDemography.Correction untouched = AgeDemography.align(longer, plan);
        assertEquals(0, untouched.changed());
        assertEquals(longer, untouched.ages());
    }

    @Test
    @DisplayName("⑪ 符合率：全部在带内=1，全部越界=0")
    void bandRatioMeasuresCompliance() {
        AgeDemography.Plan plan = AgeDemography.planCast(11L, 12);
        assertEquals(1d, AgeDemography.bandRatio(plan.ages(), plan), 1e-9);
        List<Integer> allOld = new ArrayList<>();
        for (int i = 0; i < plan.size(); i++) {
            allOld.add(45);
        }
        assertTrue(AgeDemography.bandRatio(allOld, plan) < 0.6, "全填 45 岁应判为不符合");
    }

    @Test
    @DisplayName("⑫ 人数解析：缺省 6，越界夹取，非数字回落")
    void castSizeIsParsedAndClamped() {
        assertEquals(AgeDemography.DEFAULT_CAST_SIZE, AgeDemography.parseCastSize(null));
        assertEquals(AgeDemography.DEFAULT_CAST_SIZE, AgeDemography.parseCastSize(" "));
        assertEquals(AgeDemography.DEFAULT_CAST_SIZE, AgeDemography.parseCastSize("abc"));
        assertEquals(12, AgeDemography.parseCastSize("12"));
        assertEquals(12, AgeDemography.parseCastSize(" 12 位 "));
        assertEquals(AgeDemography.MAX_CAST_SIZE, AgeDemography.parseCastSize("999"));
        assertEquals(1, AgeDemography.parseCastSize("0"));
    }

    @Test
    @DisplayName("⑬ 阵容提示词逐行列年龄；亲缘对提示词点出两行，无对时明说互不沾亲")
    void promptBlocksListEverySlot() {
        AgeDemography.Plan cast = AgeDemography.planCast(21L, 8);
        String block = AgeDemography.promptBlockForCast(cast);
        assertTrue(block.contains("[Cohort plan]"), block);
        for (int i = 1; i <= 8; i++) {
            assertTrue(block.contains("\n  " + i + ". "), "缺少第 " + i + " 行：\n" + block);
        }
        assertTrue(block.contains("36-65"), block);
        for (AgeDemography.Slot slot : cast.slots()) {
            assertTrue(block.contains(slot.age() + " years old"), "缺少年龄：" + slot.age() + "\n" + block);
        }

        AgeDemography.Plan residents = AgeDemography.planResidents(21L, 5, 2);
        String residentBlock = AgeDemography.promptBlockForResidents(residents);
        assertTrue(residentBlock.contains("[Cohort plan of this batch]"), residentBlock);
        for (int i = 1; i <= 5; i++) {
            assertTrue(residentBlock.contains("\n  " + i + ". "), "缺少第 " + i + " 行：\n" + residentBlock);
        }
    }

    @Test
    @DisplayName("⑭ 亲缘对提示词：有对时说清一男一女与岁数差，无对时说全员异姓")
    void kinPairBlockStatesTheRules() {
        AgeDemography.Plan withPair = firstPlanWithPairs();
        String pairBlock = AgeDemography.promptBlockForPairs(withPair);
        AgeDemography.CastPair sibling = withPair.pairs().of(AgeDemography.PairKind.SIBLING);
        assertNotNull(sibling, "该世界应当排出兄妹对");
        assertTrue(pairBlock.contains("- line " + (sibling.first() + 1) + " and line " + (sibling.second() + 1)),
                pairBlock);
        assertTrue(pairBlock.contains("brother") && pairBlock.contains("sister"), pairBlock);
        assertTrue(pairBlock.contains(String.valueOf(AgeDemography.SIBLING_AGE_GAP)), pairBlock);

        String none = AgeDemography.promptBlockForPairs(planWithoutPairs());
        assertTrue(none.contains("None"), none);
        assertTrue(none.contains("different family name"), none);
    }

    @Test
    @DisplayName("⑮ 分布统计按带输出人数与占比")
    void distributionRendersBands() {
        List<Integer> ages = List.of(18, 20, 22, 24, 30, 33, 45, 50, 60, 66);
        String text = AgeDemography.distribution("cast", ages, AgeDemography.Mode.CAST);
        assertTrue(text.startsWith("cast: "), text);
        assertTrue(text.contains("18-25 4/10 (40%)"), text);
        assertTrue(text.contains("26-35 2/10 (20%)"), text);
        assertEquals("cast: no ages", AgeDemography.distribution("cast", List.of(), AgeDemography.Mode.CAST));
    }

    @Test
    @DisplayName("⑯ 亲缘对为空时 of() 返回 null，size()/isEmpty() 一致")
    void emptyPairPlanButNoPair() {
        AgeDemography.PairPlan none = AgeDemography.planCast(21L, 12).pairs();
        if (none.isEmpty()) {
            assertNull(none.of(AgeDemography.PairKind.SIBLING));
            assertNull(none.of(AgeDemography.PairKind.COLLATERAL));
            assertEquals(0, none.size());
        }
        AgeDemography.CastPair pair = new AgeDemography.CastPair(AgeDemography.PairKind.SIBLING, 2, 5);
        assertTrue(pair.covers(2) && pair.covers(5) && !pair.covers(3));
        assertEquals(AgeDemography.SIBLING_AGE_GAP, pair.maxAgeGap());
    }

    @Test
    @DisplayName("⑰ 附件角色年龄带服从关系码：父母更年长、子女更年轻、兄妹同代、跨代受限")
    void attachedBandFollowsTheCatalog() {
        AgeDemography.Span parent = AgeDemography.attachedBand(RelationCodes.PARENT, 30);
        assertTrue(parent.min() >= 30 + AgeDemography.PARENT_AGE_GAP, parent.label());
        assertTrue(parent.min() >= AgeDemography.PARENT_MIN_AGE, "父母不应是 30 岁的同龄人：" + parent.label());
        assertTrue(parent.max() <= AgeDemography.MAX_AGE, parent.label());

        AgeDemography.Span child = AgeDemography.attachedBand(RelationCodes.CHILD, 45);
        assertTrue(child.max() <= 45 - AgeDemography.PARENT_AGE_GAP, child.label());
        assertTrue(child.max() <= AgeDemography.CHILD_MAX_AGE, child.label());
        assertTrue(child.min() >= AgeDemography.MIN_AGE, child.label());

        AgeDemography.Span sibling = AgeDemography.attachedBand(RelationCodes.SIBLING, 25);
        assertEquals(Math.max(AgeDemography.MIN_AGE, 25 - AgeDemography.SIBLING_AGE_GAP), sibling.min());
        assertEquals(25 + AgeDemography.SIBLING_AGE_GAP, sibling.max());

        AgeDemography.Span spouse = AgeDemography.attachedBand(RelationCodes.SPOUSE, 40);
        assertEquals(40 - AgeDemography.SPOUSE_AGE_GAP, spouse.min());
        assertEquals(40 + AgeDemography.SPOUSE_AGE_GAP, spouse.max());

        AgeDemography.Span mentor = AgeDemography.attachedBand(RelationCodes.MENTOR, 22);
        assertTrue(mentor.min() >= AgeDemography.MENTOR_MIN_AGE, mentor.label());
        assertTrue(mentor.min() >= 22 + 8, mentor.label());
        assertTrue(mentor.max() <= AgeDemography.MENTOR_MAX_AGE, mentor.label());

        AgeDemography.Span disciple = AgeDemography.attachedBand(RelationCodes.DISCIPLE, 50);
        assertTrue(disciple.max() <= 50 - 8, disciple.label());
        assertTrue(disciple.max() <= AgeDemography.CHILD_MAX_AGE, disciple.label());

        assertTrue(AgeDemography.attachedBand("GRANDUNCLE", 30).isEmpty(), "未知关系码没有年龄带");
        assertTrue(AgeDemography.attachedBand(RelationCodes.CHILD, 20).isEmpty(),
                "20 岁的人不可能有成年人子女");
        assertTrue(AgeDemography.attachedBand(RelationCodes.PARENT, 65).isEmpty(),
                "65 岁的人不可能还有在世父母（上限 70）");
    }

    @Test
    @DisplayName("⑱ 附件角色年龄落在带内、边界内，且同参数可复现")
    void attachedAgeStaysInsideTheBand() {
        for (String code : RelationCodes.ALL) {
            for (int anchor = AgeDemography.MIN_AGE; anchor <= AgeDemography.MAX_AGE; anchor++) {
                AgeDemography.Span band = AgeDemography.attachedBand(code, anchor);
                int age = AgeDemography.attachedAge(anchor, code, 0);
                if (band.isEmpty()) {
                    assertEquals(-1, age, "无解的关系码应返回 -1：" + code + "/" + anchor);
                    continue;
                }
                assertTrue(age >= band.min() && age <= band.max(),
                        code + " 在锚点 " + anchor + " 岁推出 " + age + "，越出 " + band.label());
                assertTrue(age >= AgeDemography.MIN_AGE && age <= AgeDemography.MAX_AGE,
                        code + " 推出越界年龄 " + age);
                assertEquals(age, AgeDemography.attachedAge(anchor, code, 0), "同参数必须同结果");
            }
        }
    }

    @Test
    @DisplayName("⑲ 同一锚点同关系的第二个槽位仍在带内（父母 0/1 不互相越界）")
    void attachedAgeKeepsEverySlotInsideTheBand() {
        AgeDemography.Span band = AgeDemography.attachedBand(RelationCodes.PARENT, 30);
        int first = AgeDemography.attachedAge(30, RelationCodes.PARENT, 0);
        int second = AgeDemography.attachedAge(30, RelationCodes.PARENT, 1);
        assertTrue(band.contains(first) && band.contains(second), first + "/" + second);
        assertEquals(first, AgeDemography.attachedAge(30, RelationCodes.PARENT), "两参重载等同槽位 0");
    }

    @Test
    @DisplayName("⑳ 空年龄带的判定：min>max 为空，单点带不算空")
    void spanEmptiness() {
        assertTrue(new AgeDemography.Span(30, 29).isEmpty());
        assertFalse(new AgeDemography.Span(30, 30).isEmpty());
        assertTrue(AgeDemography.Mode.CAST.span(AgeDemography.Cohort.YOUNG).contains(20));
    }

    @Test
    @DisplayName("㉑ 补位提示块：逐槽位写出称呼、年龄带与提示，空槽位返回空串")
    void promptBlockForFillDescribesEverySlot() {
        RelationSlotView slot = new RelationSlotView(7L, "芦知潮", 43, "female", RelationCodes.PARENT,
                "母亲", "female", 46, 59, "裁缝", "陈家船行", "北岸老宅巷", "阿桂的娘，独居", false);

        String block = AgeDemography.promptBlockForFill(List.of(slot));

        assertTrue(block.startsWith("[Open slots]"));
        assertTrue(block.contains("芦知潮 (43, female) needs 母亲 - PARENT, age 46-59"), block);
        assertTrue(block.contains("trade 裁缝"));
        assertTrue(block.contains("place 北岸老宅巷"));
        assertTrue(block.contains("阿桂的娘，独居"));
        assertEquals("", AgeDemography.promptBlockForFill(List.of()), "无槽位不追加段落");
        assertEquals("", AgeDemography.promptBlockForFill(null));
    }

    @Test
    @DisplayName("㉒ 补位提示块：缺失字段不写出空标签，同住槽位单独标注")
    void promptBlockForFillSkipsBlankHints() {
        RelationSlotView slot = new RelationSlotView(8L, "阮阿篾", 25, null, RelationCodes.MENTOR,
                null, null, 33, 60, null, null, null, null, true);

        String block = AgeDemography.promptBlockForFill(List.of(slot));

        assertTrue(block.contains("needs MENTOR - MENTOR, age 33-60"), block);
        assertFalse(block.contains("gender ,"), block);
        assertTrue(block.contains("shares the anchor's dwelling"));
    }

    private static AgeDemography.Plan firstPlanWithPairs() {
        for (long world = 1; world <= 200; world++) {
            AgeDemography.Plan plan = AgeDemography.planCast(world, 8);
            if (plan.pairs().of(AgeDemography.PairKind.SIBLING) != null) {
                return plan;
            }
        }
        throw new IllegalStateException("200 个世界都没有排出兄妹对");
    }

    private static AgeDemography.Plan planWithoutPairs() {
        for (long world = 1; world <= 200; world++) {
            AgeDemography.Plan plan = AgeDemography.planCast(world, 8);
            if (plan.pairs().isEmpty()) {
                return plan;
            }
        }
        throw new IllegalStateException("200 个世界都排了亲缘对");
    }
}
