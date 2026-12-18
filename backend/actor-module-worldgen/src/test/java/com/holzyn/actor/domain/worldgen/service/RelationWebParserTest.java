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

import com.holzyn.actor.shared.dto.worldgen.RelationEdgeView;
import com.holzyn.actor.shared.util.AgeDemography;
import com.holzyn.actor.shared.util.RelationCodes;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Contract of the relation web parser.
 *
 * These cases are the ones a real model output hits: entries that name a character who is not in
 * the cast, codes outside the catalog, a sibling pair of two men, three parents for one anchor, a
 * slot whose relation cannot exist at the anchor's age. Each of them must cost that entry and leave
 * the rest of the web usable.
 */
class RelationWebParserTest {

    private static final List<RelationWebParser.CastMember> CAST = List.of(
            new RelationWebParser.CastMember("陈阿桂", 25, "女"),
            new RelationWebParser.CastMember("陈阿福", 24, "男"),
            new RelationWebParser.CastMember("沈砚舟", 30, "男"),
            new RelationWebParser.CastMember("阮采薇", 32, "女"));

    private static String web(String relations, String attached) {
        return "{\"relations\":[" + relations + "],\"attached\":[" + attached + "]}";
    }

    private static String edge(String from, String to, String type) {
        return "{\"from\":\"" + from + "\",\"to\":\"" + to + "\",\"type\":\"" + type + "\"}";
    }

    private static String slot(String anchor, String type, String role, boolean required) {
        return "{\"anchor\":\"" + anchor + "\",\"type\":\"" + type + "\",\"role\":\"" + role
                + "\",\"required\":" + required + "}";
    }

    @Test
    @DisplayName("正常输出：兄妹 + 旁系 + 附属角色全部收下，年龄带按锚点推导")
    void acceptsAWellFormedWeb() {
        RelationWebParser.Parsed parsed = RelationWebParser.parse(web(
                edge("陈阿桂", "陈阿福", "SIBLING") + "," + edge("沈砚舟", "阮采薇", "KIN_COLLATERAL"),
                slot("陈阿桂", "PARENT", "娘", true) + "," + slot("沈砚舟", "MENTOR", "师父", true)
                        + "," + slot("阮采薇", "FRIEND", "旧识", false)), CAST);

        assertEquals(2, parsed.edges().size(), "两条边都应保留");
        assertEquals(3, parsed.slots().size(), "三个槽位都应保留");
        assertEquals(0, parsed.droppedEdges());
        assertEquals(0, parsed.droppedSlots());

        RelationEdgeView sibling = parsed.edges().get(0);
        assertEquals("陈阿桂", sibling.fromName());
        assertEquals(RelationCodes.SIBLING, sibling.relationCode());

        RelationWebParser.ParsedSlot mother = parsed.slots().get(0);
        assertEquals("陈阿桂", mother.anchorName());
        assertEquals("娘", mother.displayRole());
        assertTrue(mother.required());
        AgeDemography.Span band = AgeDemography.attachedBand(RelationCodes.PARENT, 25);
        assertEquals(band.min(), mother.ageMin());
        assertEquals(band.max(), mother.ageMax());
        assertTrue(mother.ageMin() >= AgeDemography.PARENT_MIN_AGE, "阿桂的娘不该是同龄人");
    }

    @Test
    @DisplayName("未知锚点：两条目都丢弃并计数，其余仍可用")
    void dropsUnknownNames() {
        RelationWebParser.Parsed parsed = RelationWebParser.parse(web(
                edge("陈阿桂", "路人甲", "SIBLING"),
                slot("路人乙", "PARENT", "娘", true) + "," + slot("陈阿桂", "PARENT", "娘", true)), CAST);

        assertEquals(0, parsed.edges().size());
        assertEquals(1, parsed.slots().size());
        assertEquals(1, parsed.droppedEdges());
        assertEquals(1, parsed.droppedSlots());
    }

    @Test
    @DisplayName("未知关系码与非对象元素：逐条丢弃，不整批失败")
    void dropsUnknownCodesAndJunkElements() {
        RelationWebParser.Parsed parsed = RelationWebParser.parse(
                "{\"relations\":[" + edge("陈阿桂", "陈阿福", "GRANDUNCLE") + ",\"oops\"],"
                        + "\"attached\":[{\"anchor\":\"陈阿桂\",\"type\":\"Cousin\"}]}", CAST);

        assertEquals(0, parsed.edges().size());
        assertEquals(0, parsed.slots().size());
        assertEquals(2, parsed.droppedEdges());
        assertEquals(1, parsed.droppedSlots());
    }

    @Test
    @DisplayName("核心角色之间出现父母/子女/配偶：丢弃（应属于附属角色）")
    void rejectsParentChildAndSpouseInsideTheCast() {
        RelationWebParser.Parsed parsed = RelationWebParser.parse(web(
                edge("陈阿桂", "沈砚舟", "PARENT") + "," + edge("阮采薇", "沈砚舟", "SPOUSE")
                        + "," + edge("陈阿桂", "陈阿福", "SIBLING"), ""), CAST);

        assertEquals(1, parsed.edges().size(), "只有兄妹边可以留在阵容内部");
        assertEquals(RelationCodes.SIBLING, parsed.edges().get(0).relationCode());
        assertEquals(2, parsed.droppedEdges());
    }

    @Test
    @DisplayName("兄妹对规则：同性别与年龄差超限都丢弃，合法的一男一女保留")
    void siblingPairMustBeOneOfEachGenderWithinTheGap() {
        RelationWebParser.Parsed sameGender = RelationWebParser.parse(web(
                edge("沈砚舟", "陈阿福", "SIBLING"), ""), CAST);
        assertEquals(0, sameGender.edges().size(), "两个男角色不能是兄妹对");

        List<RelationWebParser.CastMember> wide = List.of(
                new RelationWebParser.CastMember("甲", 20, "男"),
                new RelationWebParser.CastMember("乙", 40, "女"));
        RelationWebParser.Parsed tooWide = RelationWebParser.parse(web(edge("甲", "乙", "SIBLING"), ""), wide);
        assertEquals(0, tooWide.edges().size(), "差 20 岁不能是兄妹");

        assertEquals(1, RelationWebParser.parse(web(edge("陈阿桂", "陈阿福", "SIBLING"), ""), CAST)
                .edges().size(), "女 25 / 男 24 是合法兄妹");
    }

    @Test
    @DisplayName("兄妹不同姓：两个姓的人不能是兄妹（无亲缘对世界里最常见的越界写法）")
    void siblingPairMustShareOneFamilyName() {
        RelationWebParser.Parsed parsed = RelationWebParser.parse(
                web("{\"from\":\"蓼青娘\",\"to\":\"曲小灯\",\"type\":\"SIBLING\"}", ""),
                List.of(new RelationWebParser.CastMember("蓼青娘", 24, "女"),
                        new RelationWebParser.CastMember("曲小灯", 22, "男")));
        assertEquals(0, parsed.edges().size(), "不同姓的两人不能是兄妹");
        assertEquals(1, parsed.droppedEdges());
    }

    @Test
    @DisplayName("旁系对年龄差上限 25 年")
    void collateralKinStayWithinTheGap() {
        List<RelationWebParser.CastMember> cast = List.of(
                new RelationWebParser.CastMember("甲", 20, "男"),
                new RelationWebParser.CastMember("乙", 46, "女"));
        assertEquals(0, RelationWebParser.parse(web(edge("甲", "乙", "KIN_COLLATERAL"), ""), cast)
                .edges().size(), "差 26 岁不算旁系");
        List<RelationWebParser.CastMember> close = List.of(
                new RelationWebParser.CastMember("甲", 20, "男"),
                new RelationWebParser.CastMember("乙", 44, "女"));
        assertEquals(1, RelationWebParser.parse(web(edge("甲", "乙", "KIN_COLLATERAL"), ""), close)
                .edges().size(), "差 24 岁是旁系");
    }

    @Test
    @DisplayName("同一条对称边写两遍只算一条；方向码不合并")
    void dedupesSymmetricEdges() {
        RelationWebParser.Parsed parsed = RelationWebParser.parse(web(
                edge("陈阿桂", "陈阿福", "SIBLING") + "," + edge("陈阿福", "陈阿桂", "SIBLING"),
                ""), CAST);
        assertEquals(1, parsed.edges().size());
        assertEquals(1, parsed.droppedEdges());
    }

    @Test
    @DisplayName("每人上限：一个锚点最多 4 条（边与附属角色合计）")
    void capsEntriesPerAnchor() {
        RelationWebParser.Parsed parsed = RelationWebParser.parse(web(
                edge("陈阿桂", "陈阿福", "SIBLING") + "," + edge("陈阿桂", "沈砚舟", "FRIEND"),
                slot("陈阿桂", "PARENT", "娘", true) + "," + slot("陈阿桂", "MENTOR", "师父", true)
                        + "," + slot("陈阿桂", "RIVAL", "对头", false)), CAST);

        int entries = parsed.slots().size() + 2;
        assertEquals(RelationWebParser.MAX_ENTRIES_PER_ANCHOR, entries, "阿桂应正好被压到 4 条");
        assertTrue(parsed.droppedEdges() + parsed.droppedSlots() >= 1, "多出来的条目必须被计数");
    }

    @Test
    @DisplayName("每码上限：父母最多 2 个，第三个丢弃；槽位序号从 0 递增")
    void capsPeoplePerCodeAndNumbersSlots() {
        RelationWebParser.Parsed parsed = RelationWebParser.parse(web("",
                slot("陈阿桂", "PARENT", "娘", true) + "," + slot("陈阿桂", "PARENT", "爹", true)
                        + "," + slot("陈阿桂", "PARENT", "养母", false)), CAST);

        assertEquals(2, parsed.slots().size());
        assertEquals(1, parsed.droppedSlots());
        assertEquals(0, parsed.slots().get(0).slotIndex());
        assertEquals(1, parsed.slots().get(1).slotIndex());
    }

    @Test
    @DisplayName("关系与锚点年龄不相容：子女槽位在 20 岁锚点上丢弃")
    void dropsSlotsThatCannotExistAtTheAnchorAge() {
        List<RelationWebParser.CastMember> young = List.of(
                new RelationWebParser.CastMember("少年", 20, "男"),
                new RelationWebParser.CastMember("同伴", 22, "女"));
        RelationWebParser.Parsed parsed = RelationWebParser.parse(web("",
                slot("少年", "CHILD", "儿子", true) + "," + slot("同伴", "FRIEND", "旧识", false)), young);

        assertEquals(1, parsed.slots().size(), "20 岁的人不可能有成年子女");
        assertEquals(RelationCodes.FRIEND, parsed.slots().get(0).relationCode());
        assertEquals(1, parsed.droppedSlots());
    }

    @Test
    @DisplayName("cohabit：全局最多一对，其余强制 false")
    void allowsAtMostOneCohabitingPair() {
        String relations = "{\"from\":\"陈阿桂\",\"to\":\"陈阿福\",\"type\":\"SIBLING\",\"cohabit\":true},"
                + "{\"from\":\"沈砚舟\",\"to\":\"阮采薇\",\"type\":\"KIN_COLLATERAL\",\"cohabit\":true}";
        RelationWebParser.Parsed parsed = RelationWebParser.parse(web(relations, ""), CAST);
        assertEquals(2, parsed.edges().size());
        assertTrue(parsed.edges().get(0).cohabit());
        assertFalse(parsed.edges().get(1).cohabit(), "同住最多一对");
    }

    @Test
    @DisplayName("超长文本按列宽截断，空串归一成 null")
    void truncatesToColumnWidths() {
        String longNote = "守寡之后靠给人缝补过活".repeat(60);
        String relations = "{\"from\":\"陈阿桂\",\"to\":\"陈阿福\",\"type\":\"SIBLING\",\"label\":\""
                + "兄妹".repeat(20) + "\",\"note\":\"" + longNote + "\"}";
        RelationWebParser.Parsed parsed = RelationWebParser.parse(web(relations, ""), CAST);
        assertEquals(RelationWebParser.EDGE_LABEL_MAX, parsed.edges().get(0).displayLabel().length());
        assertEquals(RelationWebParser.NOTE_MAX, parsed.edges().get(0).note().length());

        RelationWebParser.Parsed blank = RelationWebParser.parse(web("",
                "{\"anchor\":\"陈阿桂\",\"type\":\"PARENT\",\"role\":\"  \"}"), CAST);
        assertNull(blank.slots().get(0).displayRole(), "空白称呼归一成 null，不落空串");
    }

    @Test
    @DisplayName("不可解析的载荷：返回空结果而不是抛错，薄锚点数等于阵容人数")
    void unreadablePayloadYieldsAnEmptyWeb() {
        RelationWebParser.Parsed parsed = RelationWebParser.parse("not json at all", CAST);
        assertEquals(0, parsed.edges().size());
        assertEquals(0, parsed.slots().size());
        assertEquals(CAST.size(), parsed.thinAnchors());
        assertEquals(CAST.size(), RelationWebParser.parse(null, CAST).thinAnchors());
        assertEquals(0, RelationWebParser.parse(web("", ""), List.of()).edges().size());
    }

    @Test
    @DisplayName("薄锚点：少于 2 条的角色被计数（用于验收统计）")
    void countsAnchorsBelowTheFloor() {
        RelationWebParser.Parsed parsed = RelationWebParser.parse(web(
                edge("陈阿桂", "陈阿福", "SIBLING"),
                slot("陈阿桂", "PARENT", "娘", true) + "," + slot("陈阿福", "PARENT", "爹", true)), CAST);
        assertEquals(CAST.size() - 2, parsed.thinAnchors(), "只有阿桂与阿福各有两条，另两人为零");
        RelationWebParser.Parsed lonely = RelationWebParser.parse(web("", slot("陈阿桂", "FRIEND", "旧识", false)),
                CAST);
        assertEquals(CAST.size(), lonely.thinAnchors(), "只有阿桂有一条，其余三人都为零");
    }

    @Test
    @DisplayName("真实模型输出（八人水乡世界）：零丢弃，每人 2-4 条，年龄全部落在推导带内")
    void acceptsARealModelWeb() throws Exception {
        String roster = resource("worldgen/relation-web-real-roster.json");
        String raw = resource("worldgen/relation-web-real-sample.json");
        List<RelationWebParser.CastMember> cast = new ArrayList<>();
        Map<String, Integer> ages = new LinkedHashMap<>();
        for (JsonNode member : new ObjectMapper().readTree(roster).path("characters")) {
            String name = member.path("name").asText("").trim();
            int age = RelationWebPersistService.parseAge(member.path("age").asText(""));
            cast.add(new RelationWebParser.CastMember(name, age, member.path("gender").asText("")));
            ages.put(name, age);
        }

        RelationWebParser.Parsed parsed = RelationWebParser.parse(
                new WorldGenSchemaValidator().validateRelationWeb(raw), cast);

        assertEquals(0, parsed.droppedEdges(), "真实输出不应有被丢弃的边");
        assertEquals(0, parsed.droppedSlots(), "真实输出不应有被丢弃的槽位");
        assertTrue(parsed.edges().size() >= 2, "八人阵容应排出计划的亲缘对");
        assertTrue(parsed.slots().size() >= 8, "每位核心角色至少一条待补关系：" + parsed.slots().size());
        assertEquals(0, parsed.thinAnchors(), "真实输出里每人都在 2-4 条区间");

        Map<String, Integer> entries = new LinkedHashMap<>();
        for (RelationWebParser.CastMember member : cast) {
            entries.put(member.name(), 0);
        }
        for (RelationEdgeView edge : parsed.edges()) {
            entries.merge(edge.fromName(), 1, Integer::sum);
            entries.merge(edge.toName(), 1, Integer::sum);
        }
        for (RelationWebParser.ParsedSlot slot : parsed.slots()) {
            entries.merge(slot.anchorName(), 1, Integer::sum);
            AgeDemography.Span band = AgeDemography.attachedBand(slot.relationCode(), ages.get(slot.anchorName()));
            assertEquals(band.min(), slot.ageMin(), slot.anchorName() + "/" + slot.relationCode());
            assertEquals(band.max(), slot.ageMax(), slot.anchorName() + "/" + slot.relationCode());
            int age = AgeDemography.attachedAge(ages.get(slot.anchorName()), slot.relationCode(), slot.slotIndex());
            assertTrue(band.contains(age), slot.anchorName() + "/" + slot.relationCode() + " 推出 " + age);
        }
        for (Map.Entry<String, Integer> entry : entries.entrySet()) {
            assertTrue(entry.getValue() >= 2 && entry.getValue() <= RelationWebParser.MAX_ENTRIES_PER_ANCHOR,
                    entry.getKey() + " 有 " + entry.getValue() + " 条");
        }
    }

    private static String resource(String path) throws Exception {
        try (var in = RelationWebParserTest.class.getClassLoader().getResourceAsStream(path)) {
            assertNotNull(in, "缺少测试资源：" + path);
            return new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        }
    }

    @Test
    @DisplayName("真实模型输出（无亲缘对世界）：阵容内零血缘，关系全部落在待补槽位")
    void acceptsARealModelWebWithoutKinPairs() throws Exception {
        String roster = resource("worldgen/relation-web-real-roster-nopair.json");
        String raw = resource("worldgen/relation-web-real-sample-nopair.json");
        List<RelationWebParser.CastMember> cast = new ArrayList<>();
        for (JsonNode member : new ObjectMapper().readTree(roster).path("characters")) {
            cast.add(new RelationWebParser.CastMember(member.path("name").asText("").trim(),
                    RelationWebPersistService.parseAge(member.path("age").asText("")),
                    member.path("gender").asText("")));
        }

        RelationWebParser.Parsed parsed = RelationWebParser.parse(
                new WorldGenSchemaValidator().validateRelationWeb(raw), cast);

        assertEquals(0, parsed.edges().size(), "计划里没有亲缘对，阵容内不应出现血缘");
        assertEquals(0, parsed.droppedEdges());
        assertEquals(0, parsed.droppedSlots(), "重试后的输出应全部可用");
        assertEquals(0, parsed.thinAnchors());
        assertTrue(parsed.slots().size() >= 8, "八位角色各缺的人都要落成槽位：" + parsed.slots().size());
    }
}
