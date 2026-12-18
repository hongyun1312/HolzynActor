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

import com.holzyn.actor.domain.mapgen.entity.ActorMapFeature;
import com.holzyn.actor.domain.mapgen.entity.ActorWorldMap;
import com.holzyn.actor.domain.mapgen.repository.ActorMapFeatureRepository;
import com.holzyn.actor.domain.mapgen.repository.ActorWorldMapRepository;
import com.holzyn.actor.domain.mapnav.entity.ActorNpcPath;
import com.holzyn.actor.domain.mapnav.entity.ActorNpcPosition;
import com.holzyn.actor.domain.mapnav.repository.ActorNpcPathRepository;
import com.holzyn.actor.domain.mapnav.service.NpcPositionService;
import com.holzyn.actor.shared.dto.map.MapFeatureFootprint;
import com.holzyn.actor.shared.dto.map.MapNpcPosition;
import com.holzyn.actor.shared.dto.map.MapPathView;
import com.holzyn.actor.shared.port.map.MapRuntimePort;
import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * {@link MapRuntimePort} 的实现（立契约； 随 {@code domain.mapnav}/{@code domain.mapgen}
 * 一起搬进 {@code actor-module-map}）。
 *
 * <p><b>为什么在 {@code plugin} 包</b>：契约实现归提供方模块的 {@code plugin/}，与 {@code actor-shared}
 * 的接口同批演进；搬进构件后本类不再有「反向依赖 legacy」的问题。</p>
 *
 * <p><b>行为等价性</b>：</p>
 * <ul>
 * <li>坐标读写直接委托 {@code NpcPositionService}（唯一写入口，含内存缓存与 {@code saveAndFlush}），
 * 本类不碰仓储、不做缓存——绕过它就会与 {@code list}/{@code find} 的内存视图错位；</li>
 * <li>要素覆盖取<b>项目最新一张地图</b>（与原 {@code WorldLocationService#backfillCentersFromMap}
 * 的 {@code findFirstByProjectIdOrderByIdDesc} 同口径），按 {@code sortOrder} 升序；</li>
 * <li>空值口径：坐标行缺失返回 {@code Optional.empty()}，无地图/无要素返回空列表——「没有」是
 * 正常状态，不是异常。</li>
 * </ul>
 *
 * <p><b>失败口径</b>：要素读取失败按空列表处理（只 WARN）。地点中心回填是「尽力而为」的启动期
 * 增强，一次查询失败不该让世界起不来；坐标写失败由 {@code NpcPositionService} 自己隔离
 * （内存视图仍生效）。</p>
 *
 * <p><b>事务</b>：本类不开事务（§5.4 T2），写操作与调用方同事务（T3）。</p>
 */
@Slf4j
public class MapRuntimePortAdapter implements MapRuntimePort {

    /** 路径默认条数（调用方传 {@code <=0} 时）：最近 20 条足够覆盖一次审计窗口 */
    private static final int DEFAULT_PATH_LIMIT = 20;

    /** 角色坐标服务（可空：未装配地图的上下文） */
    private final NpcPositionService positionService;

    /** 地图行仓储（要素覆盖用；可空） */
    private final ActorWorldMapRepository mapRepository;

    /** 地图要素仓储（要素覆盖用；可空） */
    private final ActorMapFeatureRepository featureRepository;

    /** 角色轨迹仓储（路径只读投影用；可空） */
    private final ActorNpcPathRepository pathRepository;

    /**
     * 构造适配器。
     *
     * @param positionService 角色坐标服务（可空）
     *
     * @param mapRepository 地图行仓储（可空）
     *
     * @param featureRepository 地图要素仓储（可空）
     *
     * @param pathRepository 角色轨迹仓储（可空）
     */
    public MapRuntimePortAdapter(NpcPositionService positionService,
                                 ActorWorldMapRepository mapRepository,
                                 ActorMapFeatureRepository featureRepository,
                                 ActorNpcPathRepository pathRepository) {
        this.positionService = positionService;
        this.mapRepository = mapRepository;
        this.featureRepository = featureRepository;
        this.pathRepository = pathRepository;
    }

    @Override
    public Optional<MapNpcPosition> npcPositionOf(long projectId, String characterRef) {
        if (positionService == null || characterRef == null) {
            return Optional.empty();
        }
        return positionService.find(projectId, characterRef).map(MapRuntimePortAdapter::toView);
    }

    @Override
    public void putNpcPosition(MapNpcPosition position) {
        if (positionService == null || position == null || position.characterRef() == null) {
            return;
        }
        positionService.upsert(position.projectId(), position.mapId(), position.characterRef(),
                position.characterName(), position.x(), position.z(), position.heading(),
                position.indoor(), position.activity(), position.featureCode(), position.status(),
                position.gameSecond());
    }

    @Override
    public List<MapFeatureFootprint> featuresOfProject(long projectId) {
        if (mapRepository == null || featureRepository == null) {
            return List.of();
        }
        try {
            ActorWorldMap map = latestMap(projectId);
            if (map == null) {
                return List.of();
            }
            List<MapFeatureFootprint> out = new ArrayList<>();
            for (ActorMapFeature f : featureRepository.findByMapIdOrderBySortOrderAsc(map.getId())) {
                if (f == null || f.getPosX() == null || f.getPosZ() == null) {
                    continue;
                }
                out.add(new MapFeatureFootprint(f.getName(), f.getPosX(), f.getPosZ(),
                        f.getSizeW(), f.getSizeD()));
            }
            return out;
        } catch (Exception e) {
            log.warn("[地图运行面] 要素覆盖读取失败（按空处理）: project={} : {}", projectId, e.getMessage());
            return List.of();
        }
    }

    @Override
    public List<MapNpcPosition> npcPositionsOf(long projectId) {
        if (positionService == null) {
            return List.of();
        }
        List<MapNpcPosition> out = new ArrayList<>();
        for (ActorNpcPosition row : positionService.list(projectId)) {
            if (row != null) {
                out.add(toView(row));
            }
        }
        return out;
    }

    @Override
    public List<MapPathView> pathsOf(long projectId, String characterRef, int limit) {
        if (pathRepository == null || characterRef == null || characterRef.isBlank()) {
            return List.of();
        }
        int cap = limit <= 0 ? DEFAULT_PATH_LIMIT : limit;
        List<MapPathView> out = new ArrayList<>();
        try {
            for (ActorNpcPath row : pathRepository.findByProjectIdAndNpcRefOrderByIdDesc(projectId, characterRef)) {
                MapPathView view = MapViews.pathView(row);
                if (view == null) {
                    continue;
                }
                out.add(view);
                if (out.size() >= cap) {
                    break;
                }
            }
        } catch (Exception e) {
            log.warn("[地图运行面] 路径读取失败（按空处理）: project={} npc={} : {}",
                    projectId, characterRef, e.getMessage());
            return List.of();
        }
        return out;
    }

    @Override
    public String featureNameOf(long projectId, String featureCode) {
        if (featureRepository == null || featureCode == null || featureCode.isBlank()) {
            return null;
        }
        ActorWorldMap map = latestMap(projectId);
        if (map == null) {
            return null;
        }
        String want = featureCode.trim();
        try {
            for (ActorMapFeature f : featureRepository.findByMapIdOrderBySortOrderAsc(map.getId())) {
                if (f.getCode() != null && want.equalsIgnoreCase(f.getCode().trim())) {
                    return f.getName();
                }
            }
        } catch (Exception e) {
            log.warn("[地图运行面] 要素名读取失败（按未命中处理）: project={} code={} : {}",
                    projectId, featureCode, e.getMessage());
        }
        return null;
    }

    @Override
    public void invalidate(long projectId) {
        if (positionService != null) {
            positionService.invalidate(projectId);
        }
    }

    /**
     * 项目最新一张地图（与 {@code findFirstByProjectIdOrderByIdDesc} 同口径）。
     *
     * @param projectId 项目 ID
     *
     * @return 地图行；无地图返回 {@code null}
     */
    private ActorWorldMap latestMap(long projectId) {
        if (mapRepository == null) {
            return null;
        }
        return mapRepository.findFirstByProjectIdOrderByIdDesc(projectId).orElse(null);
    }

    /**
     * 坐标行 → 契约投影（空值按 0/false 降级，与 {@code NpcPositionService} 的写入默认值一致）。
     *
     * @param row 坐标行
     *
     * @return 契约投影
     */
    private static MapNpcPosition toView(ActorNpcPosition row) {
        return new MapNpcPosition(
                row.getProjectId() == null ? 0L : row.getProjectId(),
                row.getMapId(),
                row.getNpcRef(),
                row.getNpcName(),
                row.getX() == null ? 0d : row.getX(),
                row.getZ() == null ? 0d : row.getZ(),
                row.getHeading() == null ? 0d : row.getHeading(),
                Integer.valueOf(1).equals(row.getIndoor()),
                row.getActivity(),
                row.getFeatureCode(),
                row.getStatus() == null ? "static" : row.getStatus(),
                row.getGameSecond() == null ? 0L : row.getGameSecond());
    }
}
