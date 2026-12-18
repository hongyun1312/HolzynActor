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

import com.holzyn.actor.domain.mapnav.entity.ActorNpcPath;
import com.holzyn.actor.domain.mapnav.repository.ActorNpcPathRepository;
import com.holzyn.actor.domain.mapnav.service.NpcPlaceView;
import com.holzyn.actor.domain.mapnav.service.NpcSpatialView;
import com.holzyn.actor.domain.mapnav.service.TargetResolver;
import com.holzyn.actor.domain.mapnav.vo.SpatialFix;
import com.holzyn.actor.domain.worldmap.service.WorldMapQueryService;
import com.holzyn.actor.shared.dto.map.MapPathView;
import com.holzyn.actor.shared.dto.map.MapMovementView;
import com.holzyn.actor.shared.dto.map.MapPlaceView;
import com.holzyn.actor.shared.dto.map.SpatialCandidateView;
import com.holzyn.actor.shared.dto.map.SpatialFixView;
import com.holzyn.actor.shared.dto.map.SpatialTargetView;
import com.holzyn.actor.shared.port.map.SpatialQueryPort;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * {@link SpatialQueryPort} 的实现（P70）。
 *
 * <p><b>为什么把五个服务收进一个适配器</b>：端口本来就是「空间事实」的一个面——地点
 * （{@code NpcPlaceView}）、坐标与候选（{@code NpcSpatialView}）、沙盘格判定与文本
 * （{@code WorldMapQueryService}）、落点解析（{@code TargetResolver}）、路径读侧
 * （{@code actor_npc_path}）。它们各自只回答其中一问，合并成端口后单位口径由这一个类解释：
 * <b>{@code *At}/{@code nearbyRefs} 是格制，{@code fixOf}/{@code candidates} 是米制</b>，
 * 方法名已经写明，不做任何隐式换算。</p>
 *
 * <p><b>为什么纯函数（{@code bearing}/{@code distanceText}/{@code spatialToken}）也委托</b>：
 * 它们是「方位词汇与坐标令牌」的唯一实现（{@code WorldMapQueryService} / {@code NpcSpatialView}
 * 的静态方法）。在这里重写一遍就是第二套口径。</p>
 *
 * <p><b>空值口径</b>：服务缺席时读方法返回空/默认值；{@code placeAt} 按端口约定返回
 * 「空地点」（{@code featureCode=""}/{@code name=""}），不是 {@code null}。</p>
 */
public class SpatialQueryPortAdapter implements SpatialQueryPort {

    /** 地点快照（权威行 → 地点） */
    private final NpcPlaceView npcPlaceView;

    /** 空间读取统一口径（坐标/候选/要素名） */
    private final NpcSpatialView npcSpatialView;

    /** 世界地图查询（沙盘格判定与文本） */
    private final WorldMapQueryService worldMapQueryService;

    /** 落点解析 */
    private final TargetResolver targetResolver;

    /** 权威路径仓储（路径读侧） */
    private final ActorNpcPathRepository pathRepository;

    /**
     * 构造器。
     *
     * @param npcPlaceView 地点快照（可空）
     *
     * @param npcSpatialView 空间读取口径（可空）
     *
     * @param worldMapQueryService 世界地图查询（可空）
     *
     * @param targetResolver 落点解析（可空）
     *
     * @param pathRepository 权威路径仓储（可空）
     */
    public SpatialQueryPortAdapter(NpcPlaceView npcPlaceView,
                                   NpcSpatialView npcSpatialView,
                                   WorldMapQueryService worldMapQueryService,
                                   TargetResolver targetResolver,
                                   ActorNpcPathRepository pathRepository) {
        this.npcPlaceView = npcPlaceView;
        this.npcSpatialView = npcSpatialView;
        this.worldMapQueryService = worldMapQueryService;
        this.targetResolver = targetResolver;
        this.pathRepository = pathRepository;
    }

    @Override
    public MapPlaceView placeAt(long projectId, String npcRef) {
        if (npcPlaceView == null || npcRef == null || npcRef.isBlank()) {
            return emptyPlace();
        }
        NpcPlaceView.Place place = npcPlaceView.at(projectId, npcRef);
        if (place == null) {
            return emptyPlace();
        }
        return new MapPlaceView(place.featureCode(), place.name(), place.category(), place.indoor(),
                place.hasHome(), place.mine());
    }

    @Override
    public boolean arrivedAfter(long projectId, String npcRef, Long spaceSecond) {
        return npcPlaceView != null && npcPlaceView.arrivedAfter(projectId, npcRef, spaceSecond);
    }

    @Override
    public Optional<SpatialFixView> fixOf(long projectId, String npcRef, Long gameSecond) {
        if (npcSpatialView == null || npcRef == null || npcRef.isBlank()) {
            return Optional.empty();
        }
        Optional<SpatialFix> fix = npcSpatialView.resolve(projectId, npcRef, gameSecond);
        return fix == null ? Optional.empty() : fix.map(MapViews::fixView);
    }

    @Override
    public String featureName(long projectId, String featureCode) {
        return npcSpatialView == null ? null : npcSpatialView.featureName(projectId, featureCode);
    }

    @Override
    public List<SpatialCandidateView> candidates(long projectId, double x, double z, int limit) {
        if (npcSpatialView == null) {
            return List.of();
        }
        List<SpatialCandidateView> out = new ArrayList<>();
        for (NpcSpatialView.Candidate c : npcSpatialView.candidates(projectId, x, z, limit)) {
            SpatialCandidateView view = MapViews.candidateView(c);
            if (view != null) {
                out.add(view);
            }
        }
        return out;
    }

    @Override
    public List<SpatialFixView> nearbyAuthority(long projectId, double x, double z, String excludeRef,
                                                double radiusM, int limit) {
        if (npcSpatialView == null) {
            return List.of();
        }
        List<SpatialFixView> out = new ArrayList<>();
        for (SpatialFix fix : npcSpatialView.nearbyAuthority(projectId, x, z, excludeRef, radiusM, limit)) {
            SpatialFixView view = MapViews.fixView(fix);
            if (view != null) {
                out.add(view);
            }
        }
        return out;
    }

    @Override
    public String regionAt(long projectId, double sandboxX, double sandboxZ) {
        return worldMapQueryService == null ? null : worldMapQueryService.regionAt(projectId, sandboxX, sandboxZ);
    }

    @Override
    public List<String> nearbyRefs(long projectId, double sandboxX, double sandboxZ,
                                   String excludeRef, double radiusGrids) {
        if (worldMapQueryService == null) {
            return List.of();
        }
        List<String> refs = worldMapQueryService.nearbyRefs(projectId, sandboxX, sandboxZ, excludeRef, radiusGrids);
        return refs == null ? List.of() : refs;
    }

    @Override
    public String distanceToTarget(long projectId, double sandboxX, double sandboxZ, Long targetLocationId) {
        return worldMapQueryService == null
                ? null : worldMapQueryService.distanceToTarget(projectId, sandboxX, sandboxZ, targetLocationId);
    }

    @Override
    public Long locationIdByName(long projectId, String locationName) {
        return worldMapQueryService == null ? null : worldMapQueryService.locationIdByName(projectId, locationName);
    }

    @Override
    public String bearing(double fromX, double fromZ, double toX, double toZ) {
        return WorldMapQueryService.bearing(fromX, fromZ, toX, toZ);
    }

    @Override
    public String distanceText(double meters) {
        return WorldMapQueryService.distanceText(meters);
    }

    @Override
    public String spatialToken(double x, double z, long gameSecond) {
        return NpcSpatialView.token(x, z, gameSecond);
    }

    @Override
    public Optional<SpatialTargetView> resolveTarget(long projectId, String targetRef) {
        if (targetResolver == null || targetRef == null || targetRef.isBlank()) {
            return Optional.empty();
        }
        Optional<TargetResolver.Resolved> resolved = targetResolver.resolve(projectId, targetRef);
        if (resolved == null || resolved.isEmpty()) {
            return Optional.empty();
        }
        TargetResolver.Resolved r = resolved.get();
        return Optional.of(new SpatialTargetView(r.getTargetRef(), r.getX(), r.getZ(),
                r.getFeatureCode(), r.getResolvedBy(), r.isSnapped()));
    }

    @Override
    public String destinationText(String action) {
        return TargetResolver.destinationText(action);
    }

    @Override
    public List<MapPathView> pathsOf(long projectId, String npcRef, int limit) {
        if (pathRepository == null || npcRef == null || npcRef.isBlank()) {
            return List.of();
        }
        int cap = limit <= 0 ? DEFAULT_PATH_LIMIT : limit;
        List<MapPathView> out = new ArrayList<>();
        for (ActorNpcPath row : pathRepository.findByProjectIdAndNpcRefOrderByIdDesc(projectId, npcRef)) {
            MapPathView view = MapViews.pathView(row);
            if (view != null) {
                out.add(view);
            }
            if (out.size() >= cap) {
                break;
            }
        }
        return out;
    }

    @Override
    public Optional<MapPathView> walkingPathOf(long projectId, String npcRef) {
        if (pathRepository == null || npcRef == null || npcRef.isBlank()) {
            return Optional.empty();
        }
        List<ActorNpcPath> rows = pathRepository
                .findByProjectIdAndNpcRefAndStatusOrderByIdDesc(projectId, npcRef, MapMovementView.STATUS_WALKING);
        if (rows == null || rows.isEmpty()) {
            return Optional.empty();
        }
        return Optional.ofNullable(MapViews.pathView(rows.get(0)));
    }

    /**
     * 端口约定的「未知地点」投影（空编码 + 空名，永不 {@code null}）。
     *
     * @return 空地点
     */
    private static MapPlaceView emptyPlace() {
        return new MapPlaceView("", "", null, false, false, false);
    }

    /** 路径默认条数（调用方传 {@code <=0} 时）。 */
    private static final int DEFAULT_PATH_LIMIT = 20;
}
