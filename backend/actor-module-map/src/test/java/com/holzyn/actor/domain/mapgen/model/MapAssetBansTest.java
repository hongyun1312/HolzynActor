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

package com.holzyn.actor.domain.mapgen.model;

import com.holzyn.actor.shared.util.WorldProfile;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pins the two properties the map policy used to lose silently.
 *
 * First, there is one copy of each list. The banned words existed twice - once for the prompt and
 * once for the gate - and the category whitelist existed twice with different lengths, so the gate
 * was rejecting a category the prompt had just offered. Second, the era decides which bans apply:
 * treating modern utilities as a permanent taboo is how a modern seaside town was drawn as a
 * pre-industrial village.
 */
class MapAssetBansTest {

    @Test
    @DisplayName("禁忌清单唯一来源：档案默认值即闸门通用组，且每组带同义词")
    void defaultForbiddenIsTheUniversalGate() {
        assertEquals(MapAssetBans.DEFAULT_NAMES, MapProfile.DEFAULT_FORBIDDEN,
                "档案默认禁忌必须就是闸门的通用组，不能再手写一份");
        assertEquals(MapAssetBans.DEFAULT_NAMES, List.copyOf(MapAssetBans.UNIVERSAL.keySet()),
                "通用组与默认清单必须一一对应");
        for (String name : MapAssetBans.DEFAULT_NAMES) {
            assertFalse(MapAssetBans.synonymsOf(name).isEmpty(),
                    name + " 缺少同义词组，闸门只能字面命中");
        }
    }

    @Test
    @DisplayName("大类白名单唯一来源：档案、资产类型、策略三处同值且含自然类")
    void categoriesHaveOneSource() {
        assertEquals(MapAssetBans.CATEGORIES, MapProfile.DEFAULT_CATEGORIES);
        assertEquals(MapAssetBans.CATEGORIES, MapAssetType.CATEGORIES);
        assertTrue(MapAssetBans.CATEGORIES.contains("自然"),
                "自然类缺失会把林地与池塘整类丢弃，而且不报错");
    }

    @Test
    @DisplayName("默认禁忌随时代档变化：旧时代列出被排除的设施，现代世界不列")
    void defaultsFollowDeclaredEra() {
        assertTrue(MapAssetBans.defaultsFor(WorldProfile.LEVEL_PREMODERN)
                        .containsAll(List.of(MapAssetBans.MODERN_FACILITIES, MapAssetBans.SKYLINE)),
                "前工业世界应把现代设施与高层一并列为默认禁忌");
        assertFalse(MapAssetBans.defaultsFor(WorldProfile.LEVEL_MODERN).contains(MapAssetBans.MODERN_FACILITIES),
                "现代世界不该被要求回避电力与电话");
        assertFalse(MapAssetBans.defaultsFor(WorldProfile.LEVEL_MODERN).contains(MapAssetBans.SKYLINE));
        assertTrue(MapAssetBans.defaultsFor("industrial").contains(MapAssetBans.SKYLINE),
                "工业时代有工厂与铁路，但还盖不出摩天楼");
        assertFalse(MapAssetBans.defaultsFor("industrial").contains(MapAssetBans.MODERN_FACILITIES));
    }

    @Test
    @DisplayName("闸门按时代放行：现代世界放行电梯楼与电话，旧时代拦下")
    void gateFollowsDeclaredEra() {
        assertNotNull(MapAssetBans.hit("电梯楼 与 电话", WorldProfile.LEVEL_PREMODERN));
        assertNull(MapAssetBans.hit("电梯楼 与 电话", WorldProfile.LEVEL_MODERN),
                "现代世界不该拦电梯楼与电话");
        assertNull(MapAssetBans.hit("工厂与火车站", "industrial"));
        assertNotNull(MapAssetBans.hit("电梯楼", "industrial"), "工业时代仍不应出现电梯楼");
        assertNotNull(MapAssetBans.hit("武器铺", WorldProfile.LEVEL_MODERN),
                "通用禁忌不受时代影响");
        assertNull(MapAssetBans.hit(null, WorldProfile.LEVEL_MODERN));
        assertNull(MapAssetBans.hit("   ", WorldProfile.LEVEL_PREMODERN));
    }

    @Test
    @DisplayName("旧式作坊：现代与未来世界拦下铁匠铺与柴房，前工业与工业世界放行")
    void premodernTradesAreBannedOnlyWhereTheyNoLongerExist() {
        assertNotNull(MapAssetBans.hit("铁匠铺", WorldProfile.LEVEL_MODERN),
                "赛博朋克地图里的铁匠铺就是本条的现实来源");
        assertNotNull(MapAssetBans.hit("柴房", WorldProfile.LEVEL_FUTURE));
        assertNotNull(MapAssetBans.hit("磨坊", WorldProfile.LEVEL_MODERN));
        assertNull(MapAssetBans.hit("铁匠铺", WorldProfile.LEVEL_PREMODERN), "前工业世界的铁匠铺是正常资产");
        assertNull(MapAssetBans.hit("磨坊", "industrial"), "工业时代仍有磨坊与作坊");
        assertNull(MapAssetBans.hit("铁匠铺", WorldProfile.LEVEL_FANTASY));
        assertTrue(MapAssetBans.defaultsFor(WorldProfile.LEVEL_MODERN).contains(MapAssetBans.PREMODERN_TRADES),
                "提示词也要被告知回避旧式作坊，否则模型会继续提");
        assertFalse(MapAssetBans.defaultsFor(WorldProfile.LEVEL_PREMODERN).contains(MapAssetBans.PREMODERN_TRADES));
        assertFalse(MapAssetBans.synonymsOf(MapAssetBans.PREMODERN_TRADES).isEmpty());
    }

    @Test
    @DisplayName("大类词表：提示词里的英文标签与中文规范值都归一，未知值返回空串")
    void categoryVocabularyIsCanonicalised() {
        assertEquals("民居", MapAssetBans.canonicalCategory("dwelling"));
        assertEquals("水工", MapAssetBans.canonicalCategory("Waterworks"));
        assertEquals("自然", MapAssetBans.canonicalCategory("  自然 "));
        assertEquals("", MapAssetBans.canonicalCategory("barn"), "未知大类必须返回空串，由闸门拒绝并记日志");
        assertEquals("", MapAssetBans.canonicalCategory(null));
        for (String canonical : MapAssetBans.CATEGORIES) {
            assertEquals(canonical, MapAssetBans.canonicalCategory(canonical),
                    canonical + " 必须原样归一");
        }
    }

    @Test
    @DisplayName("海港设施：内陆世界拦下码头与灯塔，有海岸的世界放行")
    void seaTradesAreBannedOnlyInland() {
        assertNotNull(MapAssetBans.hit("渔港与晒网场", WorldProfile.LEVEL_MODERN, false),
                "内陆城市的渔港来自「一律按海岛起算」，本条是它的回归");
        assertNotNull(MapAssetBans.hit("海景灯塔", WorldProfile.LEVEL_PREMODERN, false));
        assertNull(MapAssetBans.hit("渔港", WorldProfile.LEVEL_MODERN, true),
                "有海岸的世界必须有渔港");
        assertNull(MapAssetBans.hit("河埠头与渡口", WorldProfile.LEVEL_MODERN, false),
                "内河埠头不是海港设施，不该被连坐");
        assertNull(MapAssetBans.hit("江边货运码头", WorldProfile.LEVEL_MODERN, false),
                "内河货运码头是正常城市设施，只有海洋贸易的词才该被拦");
        assertTrue(MapAssetBans.defaultsFor(WorldProfile.LEVEL_MODERN, false).contains(MapAssetBans.SEA_TRADES),
                "提示词也要被告知这个世界没有海");
        assertFalse(MapAssetBans.defaultsFor(WorldProfile.LEVEL_MODERN, true).contains(MapAssetBans.SEA_TRADES));
        assertFalse(MapAssetBans.synonymsOf(MapAssetBans.SEA_TRADES).isEmpty());
    }

    @Test
    @DisplayName("地形族决定有没有海岸：岛/滨海是海岸，河谷/山村/平原城市是内陆")
    void landformDecidesWhetherThereIsACoast() {
        assertTrue(profile("island").coastal());
        assertTrue(profile("coastal_town").coastal());
        assertTrue(profile("").coastal(), "没有题材档时保持旧的沿海行为");
        assertFalse(profile("river_valley_village").coastal());
        assertFalse(profile("mountain_hamlet").coastal());
        assertFalse(profile("plain_city").coastal());
    }

    @Test
    @DisplayName("世界自己写明的庙允许落到图上，没写明的世界仍拦")
    void worshipIsAllowedOnlyWhereTheWorldHasIt() {
        assertFalse(profile("island").worshipAllowed());
        assertTrue(new MapProfile("m", "island", null, null, null, List.of(), List.of(),
                List.of(), null, false, WorldProfile.LEVEL_PREMODERN,
                List.of("天后宫")).worshipAllowed(),
                "世界观地点表里有庙，就应该允许画出来");
    }

    /** A profile with just enough fields for the landform and worship questions. */
    private static MapProfile profile(String genre) {
        return new MapProfile("m", genre, null, null, null, List.of(), List.of(), List.of(),
                null, false, WorldProfile.LEVEL_PREMODERN, List.of());
    }
}
