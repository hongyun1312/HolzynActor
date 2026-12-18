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
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Contract of the relation web output validator.
 *
 * The validator is the tolerant half of the pair: it recovers structure from a real reply (fences,
 * prose around the object, a trailing comma, one broken element) and raises only when nothing can be
 * recovered, which is what earns the node its single retry.
 */
class WorldGenSchemaValidatorRelationTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final WorldGenSchemaValidator validator = new WorldGenSchemaValidator();

    private JsonNode parse(String raw) {
        try {
            return MAPPER.readTree(validator.validateRelationWeb(raw));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    @DisplayName("围栏与说明文字被剥离，两个数组恒存在")
    void extractsJsonFromAFencedReply() {
        String raw = "Here is the web you asked for:\n```json\n"
                + "{\"relations\":[{\"from\":\"甲\",\"to\":\"乙\",\"type\":\"sibling\"}],\"attached\":[]}\n```\n"
                + "Hope it fits.";
        JsonNode root = parse(raw);
        assertEquals(1, root.path(WorldGenSchemaValidator.RELATION_WEB_EDGES_KEY).size());
        assertEquals("SIBLING", root.path(WorldGenSchemaValidator.RELATION_WEB_EDGES_KEY).get(0)
                .path("type").asText(), "关系码归一成大写");
        assertTrue(root.path(WorldGenSchemaValidator.RELATION_WEB_SLOTS_KEY).isArray());
    }

    @Test
    @DisplayName("尾随逗号与弯引号可修复")
    void repairsTrailingCommaAndCurlyQuotes() {
        String raw = "{\u201Crelations\u201D:[{\"from\":\"甲\",\"to\":\"乙\",\"type\":\"FRIEND\",},],"
                + "\"attached\":[]}";
        JsonNode root = parse(raw);
        assertEquals(1, root.path(WorldGenSchemaValidator.RELATION_WEB_EDGES_KEY).size());
    }

    @Test
    @DisplayName("元素级问题只丢元素：未知码、缺字段、非对象")
    void dropsUnusableElementsWithoutLosingTheRest() {
        String raw = "{\"relations\":["
                + "{\"from\":\"甲\",\"to\":\"乙\",\"type\":\"GRANDUNCLE\"},"
                + "{\"from\":\"甲\",\"type\":\"SIBLING\"},"
                + "\"oops\","
                + "{\"from\":\"甲\",\"to\":\"乙\",\"type\":\"SIBLING\"}],"
                + "\"attached\":[{\"anchor\":\"甲\",\"type\":\"PARENT\",\"role\":\"娘\"},{\"type\":\"PARENT\"}]}";
        JsonNode root = parse(raw);
        assertEquals(1, root.path(WorldGenSchemaValidator.RELATION_WEB_EDGES_KEY).size());
        assertEquals(1, root.path(WorldGenSchemaValidator.RELATION_WEB_SLOTS_KEY).size());
        JsonNode slot = root.path(WorldGenSchemaValidator.RELATION_WEB_SLOTS_KEY).get(0);
        assertEquals("娘", slot.path("role").asText());
        assertFalse(slot.has("gender"), "空字段不落键");
    }

    @Test
    @DisplayName("不可恢复的输出抛错（让节点花掉一次重试）")
    void rejectsWhatCannotBeRecovered() {
        assertThrows(BizException.class, () -> validator.validateRelationWeb(""));
        assertThrows(BizException.class, () -> validator.validateRelationWeb("no json here"));
        assertThrows(BizException.class, () -> validator.validateRelationWeb("[1,2,3]"),
                "根是数组而不是关系网对象");
        assertThrows(BizException.class, () -> validator.validateRelationWeb("{\"edges\":[]}"),
                "既无 relations 也无 attached");
    }

    @Test
    @DisplayName("空关系网是合法载荷（末次放行的就是它）")
    void acceptsAnEmptyWeb() {
        JsonNode root = parse(WorldGenSchemaValidator.EMPTY_RELATION_WEB);
        assertEquals(0, root.path(WorldGenSchemaValidator.RELATION_WEB_EDGES_KEY).size());
        assertEquals(0, root.path(WorldGenSchemaValidator.RELATION_WEB_SLOTS_KEY).size());
    }
}
