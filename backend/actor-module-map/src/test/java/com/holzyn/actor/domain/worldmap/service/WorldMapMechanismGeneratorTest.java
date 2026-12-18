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

package com.holzyn.actor.domain.worldmap.service;

import com.holzyn.actor.domain.worldmap.config.WorldMapProperties;
import com.holzyn.actor.domain.worldmap.model.MapCharacter;
import com.holzyn.actor.domain.worldmap.model.WorldMapHome;
import com.holzyn.actor.domain.worldmap.model.WorldMapLayout;
import com.holzyn.actor.domain.worldmap.model.WorldMapRegion;
import com.holzyn.actor.shared.dto.world.WorldLocationView;
import com.holzyn.actor.shared.view.ContentLanguage;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Mechanism fallback generator: settlement shape, one dwelling per person, determinism, spatial rules.
 *
 * The shape assertions are the user-facing ones: the public core sits nearer the centre than production land
 * and the village gate sits at the edge. The dwelling assertion is the one that changed: the world has no
 * household structure, so every character gets a dwelling of their own and no two characters share one.
 */
class WorldMapMechanismGeneratorTest {

    private final WorldMapMechanismGenerator generator =
            new WorldMapMechanismGenerator(new SeededRandomSource());
    private final WorldMapProperties props = new WorldMapProperties();
    private final int sceneSize = 500;

    /**
     * Location view fixture (P11 contract): the generator reads id, name, type and intro.
     *
 * Before this built an {@code ActorWorldLocation} entity, which this module cannot see.
     */
    private WorldLocationView loc(long id, String name, String type) {
        return new WorldLocationView(id, name, type, name + "的简介：此处风物清嘉，人来人往。",
                null, null, null, null, null, null);
    }

    private MapCharacter chara(String ref, String name, String type, String occupation) {
        MapCharacter c = new MapCharacter();
        c.setRef(ref);
        c.setName(name);
        c.setType(type);
        c.setOccupation(occupation);
        c.setImportance(type.equals("special") ? 4 : 1);
        c.setOwnerCandidate(type.equals("special"));
        return c;
    }

    private List<WorldLocationView> villageLocations() {
        List<WorldLocationView> list = new ArrayList<>();
        list.add(loc(1, "村口石牌坊", "地标"));
        list.add(loc(2, "青禾祠堂", "宗祠"));
        list.add(loc(3, "村中集市", "集市"));
        list.add(loc(4, "青禾医馆", "医馆"));
        list.add(loc(5, "沈记粮铺", "商铺"));
        list.add(loc(6, "沈家大宅", "住宅"));
        list.add(loc(7, "李记面馆后屋", "住宅"));
        list.add(loc(8, "竹林茅舍", "住宅"));
        list.add(loc(9, "村西梯田", "农田"));
        list.add(loc(10, "山神庙", "庙宇"));
        list.add(loc(11, "渡口", "码头"));
        return list;
    }

    private List<MapCharacter> villageCharacters() {
        List<MapCharacter> list = new ArrayList<>();
        list.add(chara("npc:1", "沈砚秋", "special", "粮商"));
        list.add(chara("npc:2", "温婉", "special", "医者"));
        list.add(chara("npc:3", "李掌柜", "special", "面馆掌柜"));
        list.add(chara("npc:4", "王阿婆", "common", "农妇"));
        list.add(chara("npc:5", "孙二娘", "common", "摊贩"));
        return list;
    }

    @Test
    void generatesRealisticVillageLayout() {
        WorldMapLayout layout = generator.generate(villageLocations(), villageCharacters(),
                sceneSize, 42L, "village", props, List.of());
        assertEquals("mechanism", layout.getSource());
        assertFalse(layout.getRegions().isEmpty(), "应有区域");
        // ① 坐标界内 + 半径合法
        for (WorldMapRegion r : layout.getRegions()) {
            assertTrue(r.getCenterX() >= props.getMargin() && r.getCenterX() <= sceneSize - props.getMargin(),
                    "区域 X 越界：" + r.getName());
            assertTrue(r.getCenterZ() >= props.getMargin() && r.getCenterZ() <= sceneSize - props.getMargin(),
                    "区域 Z 越界：" + r.getName());
            assertTrue(r.getRadius() >= props.getMinRegionRadius() && r.getRadius() <= props.getMaxRegionRadius(),
                    "区域半径非法：" + r.getName());
        }
        // ② 区域两两不重叠
        List<WorldMapRegion> regions = layout.getRegions();
        for (int i = 0; i < regions.size(); i++) {
            for (int j = i + 1; j < regions.size(); j++) {
                assertFalse(WorldMapValidator.regionsOverlap(regions.get(i), regions.get(j), props.getRegionGap()),
                        "区域重叠：" + regions.get(i).getName() + " ↔ " + regions.get(j).getName());
            }
        }
        // ③ 现实分布：祠堂（核心）比梯田（生产）更近村心
        double cx = sceneSize / 2.0;
        double cz = sceneSize / 2.0;
        double coreDist = distToCenter(regions, cx, cz, "青禾祠堂");
        double fieldDist = distToCenter(regions, cx, cz, "村西梯田");
        assertTrue(coreDist < fieldDist, "祠堂应比梯田更近村心（core=" + coreDist + " field=" + fieldDist + "）");
        // ④ 村口地标在边缘
        double gateDist = distToCenter(regions, cx, cz, "村口石牌坊");
        assertTrue(gateDist > coreDist, "牌坊应在村边（比祠堂远）");
        // ⑤ 道路存在且坐标合法
        assertFalse(layout.getRoads().isEmpty(), "应有道路");
        assertFalse(layout.getPlacements().isEmpty(), "应有建筑摆放");
    }

    @Test
    void everyCharacterGetsADwellingOfTheirOwn() {
        List<MapCharacter> characters = villageCharacters();
        WorldMapLayout layout = generator.generate(villageLocations(), characters,
                sceneSize, 42L, "village", props, List.of());
        assertEquals(characters.size(), layout.getHomes().size(), "一人一屋：5 人应有 5 间住所");
        Set<String> covered = new HashSet<>();
        for (WorldMapHome h : layout.getHomes()) {
            assertEquals(1, h.getMembers().size(), "住所只应住一人：" + h.getName());
            assertEquals(1, h.getMembers().stream().filter(m -> m.isOwner()).count(),
                    "一间住所恰一个户主：" + h.getName());
            String ref = h.getMembers().get(0).getCharacterRef();
            assertTrue(covered.add(ref), "角色重复入住：" + ref);
            assertNotNull(h.getName());
            assertFalse(h.getName().isBlank(), "住所应有名字");
        }
        assertEquals(characters.size(), covered.size(), "全部角色应有住所");
        // 名字取自居住者：特殊角色是「姓氏 + 家大宅」，普通角色是「姓名 + 家」
        WorldMapHome specialHome = layout.getHomes().stream()
                .filter(h -> "npc:1".equals(h.getMembers().get(0).getCharacterRef())).findFirst().orElseThrow();
        assertTrue(specialHome.getName().contains("沈"), "家名应以居住者姓氏开头：" + specialHome.getName());
        WorldMapHome commonHome = layout.getHomes().stream()
                .filter(h -> "npc:4".equals(h.getMembers().get(0).getCharacterRef())).findFirst().orElseThrow();
        assertTrue(commonHome.getName().startsWith("王阿婆"), "普通居民的家名应取自本人：" + commonHome.getName());
    }

    @Test
    void homesAvoidRoadsAndAreSeparated() {
        WorldMapLayout layout = generator.generate(villageLocations(), villageCharacters(),
                sceneSize, 7L, "village", props, List.of());
        for (WorldMapHome h : layout.getHomes()) {
            // 不落任何道路
            for (var road : layout.getRoads()) {
                assertFalse(WorldMapValidator.pointOnPolyline(h.getPosX(), h.getPosZ(),
                                road.getPath(), road.getWidth() / 2 + 3),
                        "住所落在路上：" + h.getName() + " 于 " + road.getName());
            }
        }
        // 住所两两间距 ≥ homeMinDistance
        List<WorldMapHome> homes = layout.getHomes();
        for (int i = 0; i < homes.size(); i++) {
            for (int j = i + 1; j < homes.size(); j++) {
                double d = Math.hypot(homes.get(i).getPosX() - homes.get(j).getPosX(),
                        homes.get(i).getPosZ() - homes.get(j).getPosZ());
                assertTrue(d >= props.getHomeMinDistance(),
                        "住所过近：" + homes.get(i).getName() + " ↔ " + homes.get(j).getName() + " d=" + d);
            }
        }
    }

    @Test
    void deterministicSameSeed() {
        WorldMapLayout a = generator.generate(villageLocations(), villageCharacters(),
                sceneSize, 99L, "village", props, List.of());
        WorldMapLayout b = generator.generate(villageLocations(), villageCharacters(),
                sceneSize, 99L, "village", props, List.of());
        assertEquals(a.getRegions().size(), b.getRegions().size());
        for (int i = 0; i < a.getRegions().size(); i++) {
            assertEquals(a.getRegions().get(i).getCenterX(), b.getRegions().get(i).getCenterX(), 1e-6);
            assertEquals(a.getRegions().get(i).getCenterZ(), b.getRegions().get(i).getCenterZ(), 1e-6);
        }
        assertEquals(a.getHomes().size(), b.getHomes().size());
    }

    @Test
    void englishWorldGetsEnglishDisplayNames() {
        WorldMapLayout layout = generator.generate(villageLocations(), villageCharacters(),
                sceneSize, 42L, "village", props, List.of(), ContentLanguage.EN_US);
        assertEquals("World map (generated by rules)", layout.getMapName());
        assertTrue(layout.getRoads().stream().anyMatch(road -> "Main street".equals(road.getName())),
                "主街应改为英文");
        // The region sentence is a phrase glued to the location intro, so only the phrase before the
        // separator is asserted: the intro itself is world content and stays in the world language.
        for (WorldMapRegion r : layout.getRegions()) {
            String desc = r.getRegionDesc();
            int sep = desc.indexOf(", ");
            assertTrue(sep > 0, "英文描述应以半角逗号分隔前缀与正文：" + desc);
            assertFalse(CJK.matcher(desc.substring(0, sep)).find(), "区域前缀不应含中文：" + desc);
        }
        assertTrue(layout.getPlacements().stream().noneMatch(p -> p.getName().endsWith("民居")),
                "建筑名不应带中文后缀");
    }

    /** Han characters: the region phrase must be pure English in an English world. */
    private static final java.util.regex.Pattern CJK = java.util.regex.Pattern.compile("[\\u4e00-\\u9fff]");

    private double distToCenter(List<WorldMapRegion> regions, double cx, double cz, String name) {
        for (WorldMapRegion r : regions) {
            if (name.equals(r.getName())) {
                return Math.hypot(r.getCenterX() - cx, r.getCenterZ() - cz);
            }
        }
        throw new AssertionError("找不到区域：" + name);
    }
}
