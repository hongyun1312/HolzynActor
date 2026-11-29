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

package com.holzyn.actor.life.memory.recall;

import com.holzyn.actor.life.memory.entity.LifeEntityRef;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 线索抽取：名字/别名命中，单字名不参与匹配。
 */
class LifeCueExtractorTest {

    private static LifeEntityRef entity(long id, String name, String aliases) {
        LifeEntityRef entity = new LifeEntityRef();
        entity.setId(id);
        entity.setName(name);
        entity.setAliasesText(aliases);
        entity.setEntityType("npc");
        return entity;
    }

    @Test
    @DisplayName("主名命中：一个实体、一个名字")
    void matchesPrimaryName() {
        LifeCue cue = LifeCueExtractor.extract("今天沈砚来过。", null, 100, List.of(entity(1, "沈砚", null)));
        assertTrue(cue.entityIds().contains(1L));
        assertTrue(cue.entityNames().contains("沈砚"));
    }

    @Test
    @DisplayName("别名命中：文本里叫阿砚也算")
    void matchesAlias() {
        LifeCue cue = LifeCueExtractor.extract("阿砚今天没来。", null, 100,
                List.of(entity(1, "沈砚", "阿砚\n沈公子")));
        assertTrue(cue.entityIds().contains(1L));
        assertTrue(cue.entityNames().contains("阿砚"));
    }

    @Test
    @DisplayName("单字名不参与匹配，避免任意句子误命中")
    void ignoresSingleCharacterNames() {
        LifeCue cue = LifeCueExtractor.extract("今天安心了。", null, 100, List.of(entity(2, "安", null)));
        assertTrue(cue.entityIds().isEmpty());
    }

    @Test
    @DisplayName("无线索文本时返回空线索，不抛异常")
    void blankTextReturnsEmptyCue() {
        LifeCue cue = LifeCueExtractor.extract("  ", "茶馆", 100, List.of(entity(1, "沈砚", null)));
        assertTrue(cue.entityIds().isEmpty());
        assertEquals("茶馆", cue.placeName());
        assertTrue(!cue.hasText());
    }

    @Test
    @DisplayName("长文本最多携带 8 个实体，避免整本字典被勾出")
    void capsEntityCount() {
        List<LifeEntityRef> entities = new java.util.ArrayList<>();
        for (int i = 1; i <= 20; i++) {
            entities.add(entity(i, "角色" + i, null));
        }
        String text = "角色1角色2角色3角色4角色5角色6角色7角色8角色9角色10角色11";
        LifeCue cue = LifeCueExtractor.extract(text, null, 100, entities);
        assertEquals(8, cue.entityIds().size());
    }
}
