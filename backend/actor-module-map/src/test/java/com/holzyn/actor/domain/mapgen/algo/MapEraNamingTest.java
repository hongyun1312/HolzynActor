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

package com.holzyn.actor.domain.mapgen.algo;

import com.holzyn.actor.shared.util.WorldProfile;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pins the era-bound words a map may carry.
 *
 * The layout is the same in every era; the nouns are not. A modern seaside town with a firewood shed
 * behind every house, a raised vegetable bed attached to every yard and an imperial post road in its
 * legend reads as a historical village, which is exactly the failure this vocabulary exists to stop.
 */
class MapEraNamingTest {

    /** Words that only make sense before mains power reached the house. */
    private static final List<String> PREMODERN_ONLY = List.of(
            "柴房", "灶房", "菜畦", "厢房", "三合院", "田埂土路", "官道", "农舍", "瓦房", "铁匠铺",
            "井台", "挑水", "喂鸡", "喂牲口", "拾柴火", "磨坊", "铺子", "集市");

    @Test
    @DisplayName("声明缺失按前现代处理，未知值也回落到前现代")
    void undeclaredLevelFallsBackToPremodern() {
        assertEquals(WorldProfile.LEVEL_PREMODERN, MapEraNaming.band(null));
        assertEquals(WorldProfile.LEVEL_PREMODERN, MapEraNaming.band(""));
        assertEquals(WorldProfile.LEVEL_PREMODERN, MapEraNaming.band("steampunk-ish"));
        assertEquals("柴房", MapEraNaming.annexName(true, null));
        assertEquals("田埂土路", MapEraNaming.farmTrackName(null));
    }

    @Test
    @DisplayName("现代世界的地图词汇不得出现前现代名词")
    void modernVocabularyDropsPremodernNouns() {
        String level = WorldProfile.LEVEL_MODERN;
        List<String> words = Arrays.asList(
                MapEraNaming.annexName(true, level), MapEraNaming.annexName(false, level),
                MapEraNaming.gardenName(level), MapEraNaming.farmTrackName(level),
                MapEraNaming.courtyardName(level), MapEraNaming.wingName(true, level),
                MapEraNaming.wingName(false, level),
                MapEraNaming.roadLabel(RoadGrade.TRACK, level), MapEraNaming.roadLabel(RoadGrade.VILLAGE, level),
                MapEraNaming.roadLabel(RoadGrade.STREET, level), MapEraNaming.roadLabel(RoadGrade.TRUNK, level));
        for (String word : words) {
            for (String banned : PREMODERN_ONLY) {
                assertFalse(word.contains(banned), "现代世界不该出现「" + banned + "」：命中了 " + word);
            }
        }
    }

    @Test
    @DisplayName("四个等级各有独立词条，现代世界的图例不再共用前现代一套")
    void roadLabelsDifferPerGrade() {
        String level = WorldProfile.LEVEL_MODERN;
        List<String> modern = List.of(
                MapEraNaming.roadLabel(RoadGrade.TRACK, level),
                MapEraNaming.roadLabel(RoadGrade.VILLAGE, level),
                MapEraNaming.roadLabel(RoadGrade.STREET, level),
                MapEraNaming.roadLabel(RoadGrade.TRUNK, level));
        assertEquals(modern.size(), modern.stream().distinct().count(), "四级图例必须互不相同");
        assertEquals("宅间小路", modern.get(0));
        assertEquals("城市干道", modern.get(3));
    }

    @Test
    @DisplayName("等级越界夹到端点，不抛异常也不返回空")
    void roadLabelClampsOutOfRangeGrade() {
        assertEquals(MapEraNaming.roadLabel(RoadGrade.TRACK, WorldProfile.LEVEL_MODERN),
                MapEraNaming.roadLabel(-7, WorldProfile.LEVEL_MODERN));
        assertEquals(MapEraNaming.roadLabel(RoadGrade.TRUNK, WorldProfile.LEVEL_MODERN),
                MapEraNaming.roadLabel(99, WorldProfile.LEVEL_MODERN));
    }

    @Test
    @DisplayName("未来与工业世界各用自己的名词，不互相借用")
    void futureAndIndustrialHaveTheirOwnWords() {
        assertEquals("储物舱", MapEraNaming.annexName(true, WorldProfile.LEVEL_FUTURE));
        assertEquals("煤棚", MapEraNaming.annexName(true, WorldProfile.LEVEL_INDUSTRIAL));
        assertEquals("种植台", MapEraNaming.gardenName(WorldProfile.LEVEL_FUTURE));
        assertEquals("厂区小径", MapEraNaming.roadLabel(RoadGrade.TRACK, WorldProfile.LEVEL_INDUSTRIAL));
    }

    @Test
    @DisplayName("现代世界的日程文案不再挑水喂鸡，前现代仍保留原样")
    void routineVariantsFollowTheEra() {
        for (String slot : List.of("morning", "noon", "afternoon", "evening", "chat",
                "work_field", "work_market", "work_shore", "unknown-slot")) {
            String[] modern = MapEraNaming.routineVariants(slot, WorldProfile.LEVEL_MODERN);
            assertTrue(modern.length > 0, "时段 " + slot + " 必须有可用文案");
            for (String word : modern) {
                for (String banned : PREMODERN_ONLY) {
                    assertFalse(word.contains(banned), "现代日程不该出现「" + banned + "」：" + word);
                }
            }
            assertTrue(MapEraNaming.routineVariants(slot, null).length > 0, "未声明时代也要有文案");
        }
        assertTrue(Arrays.asList(MapEraNaming.routineVariants("morning", WorldProfile.LEVEL_PREMODERN))
                .contains("起床、挑水、喂鸡"), "前现代文案必须原样保留");
    }

    @Test
    @DisplayName("通用建筑兜底名按时代换库，未登记大类退回调用方给的清单")
    void buildingNamesFollowTheEra() {
        String[] premodern = {"民居", "农舍", "老屋", "瓦房", "小院", "人家"};
        String[] modern = MapEraNaming.buildingNames("民居", WorldProfile.LEVEL_MODERN, premodern);
        assertFalse(Arrays.asList(modern).contains("农舍"), "现代民居兜底不该再叫农舍");
        assertFalse(Arrays.asList(modern).contains("瓦房"), "现代民居兜底不该再叫瓦房");
        assertEquals(premodern, MapEraNaming.buildingNames("民居", WorldProfile.LEVEL_PREMODERN, premodern),
                "前现代必须原样退回调用方清单，不再抄一份");
        assertEquals(premodern, MapEraNaming.buildingNames("不存在的类", WorldProfile.LEVEL_MODERN, premodern),
                "未登记大类退回调用方清单");
        assertTrue(MapEraNaming.buildingNames("水工", WorldProfile.LEVEL_MODERN, premodern).length > 0);
    }
}
