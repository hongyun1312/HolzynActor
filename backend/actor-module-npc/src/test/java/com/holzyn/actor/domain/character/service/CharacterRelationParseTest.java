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

import com.holzyn.actor.domain.character.vo.RelationDraftVO;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Relation drafts are parsed from a batch reply that a verbose model can cut off at the output
 * ceiling. A truncated array used to yield zero relations and fail a required initialisation step,
 * even though every relationship written before the cut was complete.
 */
class CharacterRelationParseTest {

    @Test
    void parseDraftsSalvagesRelationsFromTruncatedArray() {
        String reply = "[{\"from\":\"陈雪娟\",\"to\":\"洪茂生\",\"relationType\":\"雇佣\",\"description\":\"冷库值班\"},"
                + "{\"from\":\"洪茂生\",\"to\":\"陈雪娟\",\"relation_type\":\"受雇于\",\"description\":\"按班表上机\"},"
                + "{\"from\":\"陈雪娟\",\"to\":\"郑水官\",\"relationType\":\"收购\",\"description\":\"过秤议";
        List<RelationDraftVO> drafts = CharacterRelationService.parseDrafts(reply);
        assertEquals(2, drafts.size());
        assertEquals("陈雪娟", drafts.get(0).from());
        assertEquals("雇佣", drafts.get(0).relationType());
        assertEquals("受雇于", drafts.get(1).relationType());
    }

    @Test
    void parseDraftsStillReadsCleanArraysAndDeduplicates() {
        String reply = "{\"relations\":[{\"from\":\"甲\",\"to\":\"乙\",\"relationType\":\"邻居\"},"
                + "{\"from\":\"甲\",\"to\":\"乙\",\"relationType\":\"邻居\"},"
                + "{\"from\":\"乙\",\"to\":\"乙\",\"relationType\":\"自己\"}]}";
        List<RelationDraftVO> drafts = CharacterRelationService.parseDrafts(reply);
        assertEquals(1, drafts.size());
        assertEquals("邻居", drafts.get(0).relationType());
    }

    @Test
    void parseDraftsReturnsEmptyForGarbage() {
        assertTrue(CharacterRelationService.parseDrafts(null).isEmpty());
        assertTrue(CharacterRelationService.parseDrafts("不是 JSON").isEmpty());
        assertTrue(CharacterRelationService.parseDrafts("[]").isEmpty());
    }
}
