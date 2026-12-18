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

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Location type normalisation.
 *
 * <p>Pins three things: a value that already is a type word survives untouched; a terrain sentence is
 * collapsed onto a type word (the fixtures are the raw terrain text from a real run); and anything
 * unrecognisable falls back to a fixed word instead of echoing the sentence back.</p>
 */
class LocationTypesTest {

    @Test
    @DisplayName("A type word survives unchanged (manual entry stays manual)")
    void keepsTypeWord() {
        assertEquals("渔村", LocationTypes.normalize("半月港", "渔村"));
        assertEquals("港口", LocationTypes.normalize("某个地方", "港口"));
        assertTrue(LocationTypes.isTypeWord("盐田"));
        assertFalse(LocationTypes.isTypeWord("南岸深水湾，三面环山"));
    }

    @Test
    @DisplayName("Terrain sentence collapses onto a type word (raw text from a real run)")
    void derivesFromTerrainSentence() {
        assertEquals("港口", LocationTypes.normalize("半月港",
                "南岸深水湾，三面环山，港内水浅处有珊瑚礁"));
        assertEquals("山脉", LocationTypes.normalize("中央山脉",
                "南北走向的火山岩山脉，山脊多裸岩，东坡有温泉带"));
        assertEquals("盐田", LocationTypes.normalize("西岸盐田",
                "低洼盐碱湿地，潮汐涨落形成天然盐池"));
        assertEquals("粮仓", LocationTypes.normalize("北麓粮仓",
                "缓坡平原，土壤肥沃，有两条淡水河交汇"));
    }

    @Test
    @DisplayName("Unrecognisable input falls back to the fixed word, never the sentence")
    void fallsBackInsteadOfReturningSentence() {
        assertEquals(LocationTypes.FALLBACK, LocationTypes.normalize("无名之地",
                "一片荒无人烟的坡地，风很大"));
        assertEquals(LocationTypes.FALLBACK, LocationTypes.normalize(null, null));
    }

    @Test
    @DisplayName("Name beats terrain: the shop street on a riverbank is still a street")
    void nameWinsOverTerrain() {
        // "西岸河滩台地，青石铺面…" once made this one a river because of "河滩".
        assertEquals("街市", LocationTypes.normalize("盐铺街",
                "西岸河滩台地，青石铺面，盐铺门脸挂着褪色的木招牌"));
        // "镇中段河湾凸岸…" once made the shrine a river because of "河湾".
        assertEquals("地标", LocationTypes.normalize("河神祠",
                "镇中段河湾凸岸，三棵老槐树环抱，青石基座"));
        assertEquals("水渠", LocationTypes.normalize("主渠",
                "自北村引水，穿镇而过，渠底铺卵石"));
        // A name ending in "街" is the street; the granary beside it is not the place itself.
        assertEquals("街市", LocationTypes.normalize("粮仓前街",
                "东岸缓坡，土路宽阔，两侧是夯土粮仓"));
    }

    @Test
    @DisplayName("Built-environment words resolve to their own types")
    void derivesBuiltEnvironmentTypes() {
        assertEquals("店铺", LocationTypes.normalize("陈家药铺", "临街的一间门面，柜台摆到檐下"));
        assertEquals("作坊", LocationTypes.normalize("周家磨坊", "溪边水碓，终年潮湿"));
        assertEquals("院落", LocationTypes.normalize("李家老宅", "青砖院墙，进门一座影壁"));
        assertEquals("渡口", LocationTypes.normalize("西河渡", "河面宽阔，往返只靠一条木船"));
        assertEquals("集市", LocationTypes.normalize("集市空地", "逢集搭棚的空场，平日只有零星摊贩"));
    }

    @Test
    @DisplayName("Normalisation is idempotent")
    void idempotent() {
        String once = LocationTypes.normalize("半月港", "南岸深水湾，三面环山，港内水浅处有珊瑚礁");
        assertEquals(once, LocationTypes.normalize("半月港", once));
    }

    @Test
    @DisplayName("A built facility is typed by what it is, not by the landform around it")
    void facilityBeatsLandform() {
        // From a real run: a metro station came out as a river and a school as "地区".
        assertEquals("车站", LocationTypes.normalize("地铁站", "河流"));
        assertEquals("车站", LocationTypes.normalize("城南客运站", "南岸河滩，紧邻主路"));
        assertEquals("学府", LocationTypes.normalize("实验小学", "地区"));
        assertEquals("学府", LocationTypes.normalize("第三中学", "城东片区"));
        assertEquals("医馆", LocationTypes.normalize("社区医院", "河流"));
        assertEquals("场馆", LocationTypes.normalize("市立图书馆", "广场"));
        assertEquals("衙署", LocationTypes.normalize("镇政府", "城镇"));
        assertEquals("集市", LocationTypes.normalize("菜市场", "河流"));
        assertEquals("桥梁", LocationTypes.normalize("清河桥", "河流"));
    }

    @Test
    @DisplayName("The fallback word counts as unknown, so the name re-judges it")
    void genericTypeIsRejudgedFromName() {
        assertEquals("港口", LocationTypes.normalize("半月港", "地区"));
        assertEquals("地标", LocationTypes.normalize("河神祠", "地区"));
        assertEquals(LocationTypes.FALLBACK, LocationTypes.normalize("西边那块坡地", "地区"));
    }

    @Test
    @DisplayName("A description is never accepted as a type (the four fragments seen in sampled worlds)")
    void descriptionsNeverBecomeTypes() {
        // Each of these was stored verbatim in actor_world_location.type in the sampled worlds.
        assertFalse(LocationTypes.acceptsAsType("弄堂宽不足两米"));
        assertFalse(LocationTypes.acceptsAsType("碎石路面"));
        assertFalse(LocationTypes.acceptsAsType("向北抬升的陡坡"));
        assertFalse(LocationTypes.acceptsAsType("商业场所"));
        // A surface description names no category, so the answer is the fallback word.
        assertEquals(LocationTypes.FALLBACK, LocationTypes.normalize("碎石路面", "碎石路面"));
    }

    @Test
    @DisplayName("A name ending in a known type noun keeps that type (over 海/山 in the description)")
    void nameSuffixBeatsSingleCharacterLandforms() {
        // Observed in a run: "云雾洞府" became a bay because its description mentioned 云海, and
        // "小山门" became a mountain because of 山.
        assertEquals("洞府", LocationTypes.normalize("云雾洞府", "常年云雾，山间云海翻涌，石阶直上"));
        assertEquals("山门", LocationTypes.normalize("小山门", "半山腰一座石牌坊，两条石阶"));
        assertEquals("灵田", LocationTypes.normalize("灵田", "溪对岸的几十亩水田，引溪水灌"));
        // The tail still decides: a street in front of a granary is the street, not the granary.
        assertEquals("街市", LocationTypes.normalize("粮仓前街", "东岸缓坡，土路宽阔，两侧是夯土粮仓"));
    }

    @Test
    @DisplayName("Rejecting a description still lets the name and the facility words decide")
    void rejectedDescriptionFallsThroughToNameAndFacilities() {
        // "弄堂宽不足两米" is a lane, and the lane word in it still identifies the place.
        assertEquals("巷弄", LocationTypes.normalize("后弄", "弄堂宽不足两米"));
        assertEquals("码头", LocationTypes.normalize("东滩", "一座废弃的码头，木桩歪斜"));
        // Compound names whose tail is a known type noun are categories too.
        assertTrue(LocationTypes.acceptsAsType("东码头"));
        assertEquals("码头", LocationTypes.normalize("东码头", "东码头"));
    }
}
