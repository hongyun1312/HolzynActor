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

package com.holzyn.actor.domain.character.service;

import com.holzyn.actor.shared.dto.worldgen.FilledSlotView;
import com.holzyn.actor.shared.dto.worldgen.RelationEdgeView;
import com.holzyn.actor.shared.util.RelationCodes;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The rules one consistency pass applies to a world's relation topology.
 *
 * The cases follow the acceptance list: a topology that is already correct must stay untouched, and
 * then one broken shape at a time — self-loop, duplicate, missing endpoint, forbidden cast tie, too
 * many people under one code, ages the code cannot support, a relation the design asks for but the
 * table does not hold, and a resident nobody can reach.
 */
class RelationConsistencyPlanTest {

    private static final String SPECIAL = "special";

    private static final String COMMON = "common";

    private static RelationConsistencyPlan.Person person(long id, String name, String type,
                                                         Integer age, String gender) {
        return new RelationConsistencyPlan.Person(id, name, type, age, gender);
    }

    private static RelationConsistencyPlan.Row row(long id, long from, long to, String type) {
        return new RelationConsistencyPlan.Row(id, from, to, null, null, type);
    }

    private static RelationConsistencyPlan.Row row(long id, String fromName, String toName, String type) {
        return new RelationConsistencyPlan.Row(id, 0, 0, fromName, toName, type);
    }

    private static RelationEdgeView edge(String from, String to, String code, String label) {
        return new RelationEdgeView(from, to, code, label, "一句关系说明", false);
    }

    private static FilledSlotView filled(long seedId, long anchorId, String code, String role, long personId) {
        return new FilledSlotView(seedId, anchorId, code, role, personId);
    }

    private static RelationConsistencyPlan.Plan plan(List<RelationConsistencyPlan.Person> people,
                                                     List<RelationConsistencyPlan.Row> rows,
                                                     List<RelationEdgeView> edges,
                                                     List<FilledSlotView> slots) {
        return RelationConsistencyPlan.plan(new RelationConsistencyPlan.Snapshot(people, rows, edges, slots));
    }

    /** Two cast members and two residents, every designed relation already written. */
    private static List<RelationConsistencyPlan.Person> world() {
        return List.of(person(1, "芦知潮", SPECIAL, 25, "女"),
                person(2, "芦承川", SPECIAL, 25, "男"),
                person(3, "涂阿篙", COMMON, 52, "男"),
                person(4, "韦阿罾", COMMON, 29, "女"));
    }

    private static List<RelationEdgeView> worldEdges() {
        return List.of(edge("芦知潮", "芦承川", RelationCodes.SIBLING, "兄妹"));
    }

    private static List<FilledSlotView> worldSlots() {
        return List.of(filled(101, 1, RelationCodes.MENTOR, "引路的师父", 3),
                filled(102, 1, RelationCodes.FRIEND, "渔家姐妹", 4));
    }

    private static List<RelationConsistencyPlan.Row> worldRows() {
        return List.of(row(1, 1, 2, "兄妹"), row(2, 2, 1, "兄妹"),
                row(3, 3, 1, "引路的师父"), row(4, 4, 1, "渔家姐妹"), row(5, 1, 4, "渔家姐妹"));
    }

    @Test
    @DisplayName("① 已经自洽的拓扑：不改任何东西，也不留违规")
    void cleanTopologyNeedsNoRepair() {
        RelationConsistencyPlan.Plan plan = plan(world(), worldRows(), worldEdges(), worldSlots());

        assertTrue(plan.isEmpty(), "干净拓扑不应产生任何写入：" + plan.fixes());
        assertEquals(0, plan.issues().size());
    }

    @Test
    @DisplayName("② 自环：一行指向自己，直接删除")
    void selfLoopIsRemoved() {
        List<RelationConsistencyPlan.Row> rows = new ArrayList<>(worldRows());
        rows.add(row(6, 1, 1, "旧识"));

        RelationConsistencyPlan.Plan plan = plan(world(), rows, worldEdges(), worldSlots());

        assertEquals(List.of(6L), plan.removeRows());
        assertEquals(0, plan.issues().size());
    }

    @Test
    @DisplayName("③ 重复：同 from/to/type 的第二行删除，第一行保留")
    void duplicateRowsCollapseToTheFirst() {
        List<RelationConsistencyPlan.Row> rows = new ArrayList<>(worldRows());
        rows.add(row(6, 1, 2, "兄妹"));

        RelationConsistencyPlan.Plan plan = plan(world(), rows, worldEdges(), worldSlots());

        assertEquals(List.of(6L), plan.removeRows());
        assertEquals(0, plan.issues().size());
    }

    @Test
    @DisplayName("④ 悬空端点：两端都找不到人（无 id、无同名角色）的关系删除")
    void danglingRowIsRemoved() {
        List<RelationConsistencyPlan.Row> rows = new ArrayList<>(worldRows());
        rows.add(row(6, "查无此人", "也查无此人", "旧识"));

        RelationConsistencyPlan.Plan plan = plan(world(), rows, worldEdges(), worldSlots());

        assertEquals(List.of(6L), plan.removeRows());
    }

    @Test
    @DisplayName("④b 幽灵行：只填了姓名但姓名对得上角色，按姓名保留而不是删除")
    void nameKeyedRowSurvivesWhenTheNamesResolve() {
        List<RelationConsistencyPlan.Row> rows = new ArrayList<>(worldRows());
        rows.add(row(6, "芦知潮", "芦承川", "同渡"));

        RelationConsistencyPlan.Plan plan = plan(world(), rows, worldEdges(), worldSlots());

        assertTrue(plan.removeRows().isEmpty(), "能按姓名解析的旧行不该被当成悬空：" + plan.fixes());
    }

    @Test
    @DisplayName("⑤ 阵容内配偶：降级为朋友而不是删除（两人仍然相识）")
    void castSpouseIsDowngradedToFriend() {
        List<RelationConsistencyPlan.Row> rows = new ArrayList<>(worldRows());
        rows.add(row(6, 1, 2, "夫妻"));
        rows.add(row(7, 2, 1, "夫妻"));

        RelationConsistencyPlan.Plan plan = plan(world(), rows,
                List.of(edge("芦知潮", "芦承川", RelationCodes.SPOUSE, "夫妻")), List.of());

        assertEquals("朋友", plan.retypeRows().get(6L));
        assertEquals("朋友", plan.retypeRows().get(7L));
        assertTrue(plan.removeRows().isEmpty());
    }

    @Test
    @DisplayName("⑤b 阵容内父母/子女：删除，核心角色不能是另一个核心角色的长辈")
    void castParentIsRemoved() {
        List<RelationConsistencyPlan.Row> rows = new ArrayList<>(worldRows());
        rows.add(row(6, 1, 2, "母女"));

        RelationConsistencyPlan.Plan plan = plan(world(), rows,
                List.of(edge("芦知潮", "芦承川", RelationCodes.PARENT, "母女")), List.of());

        assertEquals(List.of(6L), plan.removeRows());
        assertTrue(plan.retypeRows().isEmpty());
    }

    @Test
    @DisplayName("⑥ 每人上限：同一个人的第 3 条挚友删除，前两条保留")
    void capDropsTheExtraFriends() {
        List<RelationConsistencyPlan.Person> people = List.of(
                person(1, "芦知潮", SPECIAL, 25, "女"),
                person(5, "常宝顺", COMMON, 26, "男"),
                person(6, "戚阿鲞", COMMON, 30, "女"),
                person(7, "闻阿卤", COMMON, 28, "男"));
        List<RelationEdgeView> edges = List.of(
                edge("芦知潮", "常宝顺", RelationCodes.FRIEND, "旧识"),
                edge("芦知潮", "戚阿鲞", RelationCodes.FRIEND, "旧识"),
                edge("芦知潮", "闻阿卤", RelationCodes.FRIEND, "旧识"));
        List<RelationConsistencyPlan.Row> rows = List.of(
                row(1, 1, 5, "旧识"), row(2, 5, 1, "旧识"),
                row(3, 1, 6, "旧识"), row(4, 6, 1, "旧识"),
                row(5, 1, 7, "旧识"), row(6, 7, 1, "旧识"));

        RelationConsistencyPlan.Plan plan = plan(people, rows, edges, List.of());

        assertEquals(List.of(5L, 6L), plan.removeRows(), "第三条挚友的两行都该删除");
        assertEquals(1, plan.issues().size(), "被删掉唯一一条关系的居民会变成不可达，如实报告");
        assertTrue(plan.issues().get(0).contains("闻阿卤"));
    }

    @Test
    @DisplayName("⑦ 亲缘对限量：核心角色最多 1 对兄妹，第 2 对删除")
    void secondSiblingPairIsRemoved() {
        List<RelationConsistencyPlan.Person> people = List.of(
                person(1, "芦知潮", SPECIAL, 25, "女"), person(2, "芦承川", SPECIAL, 25, "男"),
                person(3, "阮阿篾", SPECIAL, 22, "男"), person(4, "阮采薇", SPECIAL, 19, "女"));
        List<RelationEdgeView> edges = List.of(
                edge("芦知潮", "芦承川", RelationCodes.SIBLING, "兄妹"),
                edge("阮阿篾", "阮采薇", RelationCodes.SIBLING, "兄妹"));
        List<RelationConsistencyPlan.Row> rows = List.of(
                row(1, 1, 2, "兄妹"), row(2, 2, 1, "兄妹"),
                row(3, 3, 4, "兄妹"), row(4, 4, 3, "兄妹"));

        RelationConsistencyPlan.Plan plan = plan(people, rows, edges, List.of());

        assertEquals(List.of(3L, 4L), plan.removeRows());
    }

    @Test
    @DisplayName("⑧ 年龄越界：补位角色的年龄被拉回槽位带，关系本身保留")
    void residentAgeIsMovedIntoItsBand() {
        List<RelationConsistencyPlan.Person> people = List.of(
                person(1, "芦知潮", SPECIAL, 25, "女"),
                person(3, "涂阿篙", COMMON, 30, "男"));

        RelationConsistencyPlan.Plan plan = plan(people, List.of(row(1, 3, 1, "引路的师父")),
                List.of(), List.of(filled(101, 1, RelationCodes.MENTOR, "引路的师父", 3)));

        assertEquals(33, plan.ages().get(3L), "师父带 33–60，30 岁应改成 33");
        assertTrue(plan.removeRows().isEmpty());
        assertEquals(0, plan.issues().size());
    }

    @Test
    @DisplayName("⑨ 阵容内年龄不符：核心角色的年龄不由校验改写，边删除")
    void castEdgeWhoseAgesCannotHoldIsRemoved() {
        List<RelationConsistencyPlan.Person> people = List.of(
                person(1, "芦知潮", SPECIAL, 25, "女"), person(2, "桑际", SPECIAL, 26, "男"));
        List<RelationEdgeView> edges = List.of(edge("芦知潮", "桑际", RelationCodes.MENTOR, "师父"));

        RelationConsistencyPlan.Plan plan = plan(people, List.of(row(1, 1, 2, "师父")), edges, List.of());

        assertEquals(List.of(1L), plan.removeRows());
        assertTrue(plan.ages().isEmpty(), "核心角色的年龄是计划的一部分，校验不改");
    }

    @Test
    @DisplayName("⑩ 补边：设计里有、表里没有的关系被补上，双向关系补两行")
    void missingEdgesAreAdded() {
        RelationConsistencyPlan.Plan plan = plan(world(), List.of(), worldEdges(), worldSlots());

        assertEquals(5, plan.addRows().size(), "兄妹 2 行 + 师父 1 行 + 挚友 2 行");
        assertEquals(0, plan.issues().size());
        assertTrue(plan.removeRows().isEmpty());
    }

    @Test
    @DisplayName("⑪ 无人可达的居民：只报告，不编一条关系出来")
    void residentWithoutEdgesIsReported() {
        List<RelationConsistencyPlan.Person> people = new ArrayList<>(world());
        people.add(person(5, "常宝顺", COMMON, 26, "男"));

        RelationConsistencyPlan.Plan plan = plan(people, worldRows(), worldEdges(), worldSlots());

        assertTrue(plan.isEmpty());
        assertEquals(1, plan.issues().size());
        assertTrue(plan.issues().get(0).contains("常宝顺"));
    }

    @Test
    @DisplayName("⑫ 同住：超过 1 组只报告（住址由地图步骤落地，这里没有房子可判）")
    void twoCohabitPairsAreReported() {
        List<RelationEdgeView> edges = List.of(
                new RelationEdgeView("芦知潮", "芦承川", RelationCodes.SIBLING, "兄妹", "同住", true),
                new RelationEdgeView("芦知潮", "芦承川", RelationCodes.KIN_COLLATERAL, "表亲", "同住", true));
        List<RelationConsistencyPlan.Row> rows = new ArrayList<>(worldRows());
        rows.add(row(6, 1, 2, "表亲"));
        rows.add(row(7, 2, 1, "表亲"));

        RelationConsistencyPlan.Plan plan = plan(world(), rows, edges, worldSlots());

        assertEquals(1, plan.issues().size());
        assertTrue(plan.issues().get(0).contains("同住"));
    }

    @Test
    @DisplayName("⑬ 兄妹同性别：报告而不改写（性别不是这条链路能改的列）")
    void sameGenderSiblingIsReported() {
        List<RelationConsistencyPlan.Person> people = List.of(
                person(1, "芦知潮", SPECIAL, 25, "女"), person(2, "芦承川", SPECIAL, 25, "女"));
        List<RelationEdgeView> edges = List.of(edge("芦知潮", "芦承川", RelationCodes.SIBLING, "兄妹"));

        RelationConsistencyPlan.Plan plan = plan(people, List.of(row(1, 1, 2, "兄妹"), row(2, 2, 1, "兄妹")),
                edges, List.of());

        assertEquals(1, plan.issues().size());
        assertTrue(plan.issues().get(0).contains("同性别"));
    }

    @Test
    @DisplayName("⑭ 空快照：没有设计也没有行，什么都不做")
    void emptySnapshotPlansNothing() {
        RelationConsistencyPlan.Plan plan = plan(List.of(), List.of(), List.of(), List.of());

        assertTrue(plan.isEmpty());
        assertEquals(0, plan.issues().size());
        assertEquals(0, plan.fixes().size());
    }

    @Test
    @DisplayName("⑮ 同一份快照两次规划结果一致：修复清单可复现")
    void planIsDeterministic() {
        List<RelationConsistencyPlan.Row> rows = new ArrayList<>(worldRows());
        rows.add(row(6, 1, 1, "旧识"));
        rows.add(row(7, "查无此人", "也查无此人", "旧识"));

        RelationConsistencyPlan.Plan first = plan(world(), rows, worldEdges(), worldSlots());
        RelationConsistencyPlan.Plan second = plan(world(), rows, worldEdges(), worldSlots());

        assertEquals(first.removeRows(), second.removeRows());
        assertEquals(first.fixes(), second.fixes());
        assertFalse(first.removeRows().isEmpty());
    }
}
