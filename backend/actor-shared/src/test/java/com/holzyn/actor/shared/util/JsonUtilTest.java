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

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Covers the two shapes of a model reply that is not clean JSON: prose around the payload, and a
 * payload cut off at the output ceiling.
 */
class JsonUtilTest {

    @Test
    void completeObjectsKeepsEveryObjectBeforeTheCut() {
        String reply = "[{\"from\":\"甲\",\"to\":\"乙\"},{\"from\":\"乙\",\"to\":\"丙\"},{\"from\":\"丙\",\"to\":\"半";
        List<String> objects = JsonUtil.completeObjects(reply);
        assertEquals(2, objects.size());
        assertTrue(objects.get(0).contains("甲"));
        assertTrue(objects.get(1).contains("乙"));
    }

    @Test
    void completeObjectsIgnoresBracesInsideStringsAndKeepsNestedObjects() {
        String reply = "说明：{\"name\":\"老周\",\"dims\":{\"identity\":{\"note\":\"他说{这个}不算\"}}},"
                + "{\"name\":\"半截\",\"dims\":{\"identity\":{\"note\":\"被";
        List<String> objects = JsonUtil.completeObjects(reply);
        assertEquals(1, objects.size());
        assertTrue(objects.get(0).contains("{这个}"));
        assertTrue(objects.get(0).contains("\"identity\""));
    }

    @Test
    void completeObjectsHandlesEmptyAndUnbalancedInput() {
        assertTrue(JsonUtil.completeObjects(null).isEmpty());
        assertTrue(JsonUtil.completeObjects("").isEmpty());
        assertTrue(JsonUtil.completeObjects("{\"a\":1").isEmpty());
        assertTrue(JsonUtil.completeObjects("不是 JSON").isEmpty());
    }

    @Test
    void extractJsonStripsFenceAndSurroundingProse() {
        assertEquals("[{\"a\":1}]", JsonUtil.extractJson("```json\n[{\"a\":1}]\n```"));
        assertEquals("{\"a\":1}", JsonUtil.extractJson("结果如下：{\"a\":1} 完"));
    }
}
