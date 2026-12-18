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

package com.holzyn.actor.domain.mapgen.service;

import com.holzyn.actor.domain.mapgen.config.MapGenProperties;
import com.holzyn.actor.domain.mapgen.model.WorldMapBrief;
import com.holzyn.actor.domain.worldmap.entity.ActorNpcHome;
import com.holzyn.actor.domain.worldmap.repository.ActorNpcHomeRepository;
import com.holzyn.actor.shared.dto.world.WorldLocationView;
import com.holzyn.actor.shared.port.world.LocationQueryPort;
import com.holzyn.actor.shared.port.worldgen.WorldSeedPort;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * S0b 契约的「世界地点兜底」单测（P6- 根因回归）。
 *
 * <p><b>失败现场</b>：{@code mapgen.ai-enabled=false} 时旧实现直接用
 * {@link WorldMapBrief#genericFallback(int)}（只有户数、没有任何设施）。于是机制兜底地图只生成
 * 「广场/民居/柴房」，而世界地点表里是「南溪渡口/镇口牌坊/小庙/县城」——两套名字对不上，
 * 角色的 {@code move_to} 到地点名永远解析不到落点（P6 七日验收 13.96% 因果违反的直接根因）。</p>
 *
 * <p>用例守两件事：① AI 关闭时地点仍变成具名设施（名字沿用原名、锚点也是原名）；
 * ② AI 给出的契约漏掉某个地点时，补锚点不覆盖 AI 已有设施。</p>
 */
class MapBriefLocationsFallbackTest {

    private static final long PROJECT = 1L;

    /**
     * AI 关闭：四个世界地点 → 四个具名设施，且不触达 AI 网关。
     */
    @Test
    @DisplayName("mapgen.ai=false：世界地点仍生成具名设施（名字/锚点=地点原名）")
    void aiOffAnchorsWorldLocations() {
        LocationQueryPort locations = mock(LocationQueryPort.class);
        ActorNpcHomeRepository homes = mock(ActorNpcHomeRepository.class);
        MapGenAiCaller ai = mock(MapGenAiCaller.class);
        MapGenProperties props = new MapGenProperties();
        props.setAiEnabled(false);

        when(locations.locationsOf(PROJECT)).thenReturn(List.of(
                location(11L, "南溪渡口", "渡口"),
                location(12L, "镇口牌坊", null),
                location(13L, "小庙", "庙"),
                location(14L, "县城", "城镇")));
        when(homes.findByProjectIdOrderByIdAsc(PROJECT)).thenReturn(List.of(home("周家老宅"), home("陈家大宅")));

        MapBriefService service = new MapBriefService(ai, null, null, locations, homes, props);
        WorldMapBrief brief = service.build(PROJECT, 42L);

        assertEquals(4, brief.facilities().size(), "四个地点都要有落点");
        WorldMapBrief.Facility pier = brief.facilities().stream()
                .filter(f -> "南溪渡口".equals(f.name())).findFirst().orElse(null);
        assertNotNull(pier, "渡口必须成为具名设施");
        assertEquals("pier", pier.kind(), "「渡口」要归一到 pier 语义");
        assertEquals("南溪渡口", pier.anchorLocation(), "锚点必须是地点原名，才能被中心回填认出来");
        for (WorldMapBrief.Facility f : brief.facilities()) {
            assertTrue(f.code().startsWith("loc_facility_"), "设施 code 必须稳定可复现：" + f.code());
            assertEquals(f.name(), f.anchorLocation());
        }
        assertEquals(2, brief.dwellings().size(), "住所仍按住所表推导");
        verifyNoInteractions(ai);
    }

    /**
     * AI 契约漏了「县城」：补锚点只补缺的那一个，已有设施原样保留。
     */
    @Test
    @DisplayName("AI 契约漏地点：只补缺失锚点，不覆盖 AI 已有设施")
    void missingLocationGetsAnchoredWithoutTouchingAiFacilities() {
        LocationQueryPort locations = mock(LocationQueryPort.class);
        ActorNpcHomeRepository homes = mock(ActorNpcHomeRepository.class);
        MapGenProperties props = new MapGenProperties();
        props.setAiEnabled(false);
        when(homes.findByProjectIdOrderByIdAsc(PROJECT)).thenReturn(List.of());

        WorldMapBrief aiBrief = new WorldMapBrief("ISLAND", List.of(), null,
                new WorldMapBrief.Demography(1, 3),
                List.of(new WorldMapBrief.Facility("f_ferry", "老渡口", "pier", "南溪渡口", "公共", 12, 6, 1)),
                List.of(), List.of(), List.of(), "{}", true);

        MapBriefService service = new MapBriefService(mock(MapGenAiCaller.class), null, null,
                locations, homes, props);
        WorldMapBrief merged = service.withLocationAnchors(aiBrief, List.of(
                location(11L, "南溪渡口", "渡口"),
                location(14L, "县城", "城镇")));

        assertEquals(2, merged.facilities().size(), "渡口已被 AI 覆盖，只补县城");
        assertEquals("f_ferry", merged.facilities().get(0).code(), "AI 设施必须原样保留");
        assertEquals("县城", merged.facilities().get(1).name());
        assertEquals("县城", merged.facilities().get(1).anchorLocation());
    }

    private static WorldLocationView location(Long id, String name, String type) {
        return new WorldLocationView(id, name, type, null, 3, 0, null, null, null, null);
    }

    private static ActorNpcHome home(String name) {
        ActorNpcHome h = new ActorNpcHome();
        h.setName(name);
        h.setLocationId(11L);
        h.setRegion("南溪镇");
        return h;
    }
}
