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

package com.holzyn.actor.domain.mapgen.plugin;

import com.holzyn.actor.domain.mapgen.repository.ActorWorldMapRepository;
import com.holzyn.actor.domain.mapgen.service.MapGenOrchestrator;
import com.holzyn.actor.domain.worldmap.service.WorldMapGenerationService;
import com.holzyn.actor.domain.worldmap.vo.WorldMapGenerateVO;
import com.holzyn.actor.shared.dto.map.MapGenerateBrief;
import com.holzyn.actor.shared.port.map.MapGenerationPort;

/**
 * {@link MapGenerationPort} 的实现（P71）。
 *
 * <p><b>为什么两个服务各管一半</b>：{@code generateForInit} 走 AI 结构图（可关），
 * {@code generate} 走确定性程序化管线（给定 seed 可复现）——它们是同一条初始化链上的两个阶段，
 * 各自的事务与 AI 边界都不同（§8.1.1：AI 调用必须在事务外，{@code generateForInit} 因此自己
 * 不开事务）。合并成一个方法会把「阶段顺序」藏进 map，project 就再也没法单独重跑管线。</p>
 *
 * <p><b>为什么 {@code hasMap} 读仓储</b>：初始化幂等只需要一个布尔。让 project 直连
 * {@code ActorWorldMapRepository} 就是让读方持有 map 的表；适配器用
 * {@code findFirstByProjectIdOrderByIdDesc} 判存在，与「最新一张地图」同口径。</p>
 */
public class MapGenerationPortAdapter implements MapGenerationPort {

    /** 地图生成服务（AI 结构图阶段；可空） */
    private final WorldMapGenerationService generationService;

    /** 程序化管线编排（确定性阶段；可空） */
    private final MapGenOrchestrator orchestrator;

    /** 地图行仓储（是否已建；可空） */
    private final ActorWorldMapRepository mapRepository;

    /**
     * 构造器。
     *
     * @param generationService 地图生成服务（可空）
     *
     * @param orchestrator 程序化管线编排（可空）
     *
     * @param mapRepository 地图行仓储（可空）
     */
    public MapGenerationPortAdapter(WorldMapGenerationService generationService,
                                    MapGenOrchestrator orchestrator,
                                    ActorWorldMapRepository mapRepository) {
        this.generationService = generationService;
        this.orchestrator = orchestrator;
        this.mapRepository = mapRepository;
    }

    @Override
    public MapGenerateBrief generateForInit(long userId, long projectId) {
        if (generationService == null) {
            return new MapGenerateBrief("skipped", "地图生成服务未装配", 0, 0, 0, 0, 0);
        }
        WorldMapGenerateVO vo = generationService.generateForInit(userId, projectId);
        if (vo == null) {
            return new MapGenerateBrief("skipped", "地图生成无返回", 0, 0, 0, 0, 0);
        }
        return new MapGenerateBrief(vo.getSource(), vo.getMessage(), vo.getRegionCount(),
                vo.getRoadCount(), vo.getPlacementCount(), vo.getHomeCount(), vo.getMemberCount());
    }

    @Override
    public Long generate(long projectId, Long seed) {
        return orchestrator == null ? null : orchestrator.generate(projectId, seed);
    }

    @Override
    public boolean hasMap(long projectId) {
        return mapRepository != null && mapRepository.findFirstByProjectIdOrderByIdDesc(projectId).isPresent();
    }
}
