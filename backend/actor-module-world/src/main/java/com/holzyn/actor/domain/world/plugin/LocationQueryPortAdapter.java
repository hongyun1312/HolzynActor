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

package com.holzyn.actor.domain.world.plugin;

import com.holzyn.actor.domain.world.entity.ActorWorldLocation;
import com.holzyn.actor.domain.world.repository.WorldLocationRepository;
import com.holzyn.actor.domain.world.service.LocationNormalizationService;
import com.holzyn.actor.shared.dto.world.WorldLocationView;
import com.holzyn.actor.shared.port.world.LocationQueryPort;
import org.springframework.data.domain.PageRequest;

import java.util.List;

/**
 * {@link LocationQueryPort} 的过渡实现（首批后第一张 world 读契约）。
 *
 * <p><b>为什么住在 legacy</b>：{@code WorldLocationRepository} 已随 首批迁入
 * {@code actor-module-world}，但读侧的 37 个调用点仍分散在 legacy 的各域里；插件不允许依赖 legacy，
 * 所以「端口 → 仓储」这段胶水只能暂时放这边， 随 legacy 一起清零（与
 * {@code transition.clock} / {@code transition.memory} / {@code transition.project} 同形态）。</p>
 *
 * <p><b>行为等价性（逐方法）</b>：四个方法都是 1:1 直调既有查询，唯一加工是「实体 → 视图」的字段搬运，
 * 不做换算、不补默认值：</p>
 * <ul>
 * <li>{@link #locationsOf} 对应 {@code findByProjectIdOrderBySortOrderAscIdAsc}——
 * legacy 里「按项目取全部」的 {@code findByProjectId}（无排序子句）也统一走这里：两种形状的调用点
 * 实测都是按名/按 ID 查找，不依赖数据库自然序，而展示序让遍历结果可复现；</li>
 * <li>{@link #findById} 对应 {@code findById}，{@code Optional} 空 → {@code null}（契约不用 Optional 当公共词汇）；</li>
 * <li>{@link #countOfProject} 对应 {@code countByProjectId}（{@code long} → {@code long}，无装箱差异）；</li>
 * <li>{@link #search} 对应 {@code searchByKeyword}，把契约的 {@code int limit} 包成
 * {@code PageRequest.of(0, limit)}——分页参数是 Spring Data 的方言，不进契约；
 * {@code limit <= 0} 时保持 legacy 调用方的既有上限（20 条），不静默改成「全表」。</li>
 * </ul>
 *
 * <p><b>事务</b>：本类不开事务（§5.4 T2）。只读查询交给仓库的默认语义，与迁移前一致。</p>
 */
public class LocationQueryPortAdapter implements LocationQueryPort {

    /** {@code search} 的缺省上限（与 legacy 全局搜索页的默认条数一致）。 */
    private static final int DEFAULT_SEARCH_LIMIT = 20;

    private final WorldLocationRepository locationRepository;

    /** 地点归一口径的唯一来源（读侧严格归一：未命中返回 null，不做原样兜底）。 */
    private final LocationNormalizationService locationNormalizationService;

    /**
     * 构造适配器。
     *
     * @param locationRepository 地点仓储（只读使用）
     *
     * @param locationNormalizationService 地点归一服务（读侧严格归一）
     */
    public LocationQueryPortAdapter(WorldLocationRepository locationRepository,
                                    LocationNormalizationService locationNormalizationService) {
        this.locationRepository = locationRepository;
        this.locationNormalizationService = locationNormalizationService;
    }

    @Override
    public List<WorldLocationView> locationsOf(long projectId) {
        return locationRepository.findByProjectIdOrderBySortOrderAscIdAsc(projectId).stream()
                .map(LocationQueryPortAdapter::toView)
                .toList();
    }

    @Override
    public WorldLocationView findById(long locationId) {
        return locationRepository.findById(locationId)
                .map(LocationQueryPortAdapter::toView)
                .orElse(null);
    }

    @Override
    public long countOfProject(long projectId) {
        return locationRepository.countByProjectId(projectId);
    }

    @Override
    public List<WorldLocationView> search(long projectId, String keyword, int limit) {
        int size = limit > 0 ? limit : DEFAULT_SEARCH_LIMIT;
        return locationRepository.searchByKeyword(projectId, keyword, PageRequest.of(0, size)).stream()
                .map(LocationQueryPortAdapter::toView)
                .toList();
    }

    @Override
    public Long locationIdOf(long projectId, String freeText) {
        if (freeText == null || freeText.isBlank()) {
            return null;
        }
        return locationNormalizationService.normalizedId(projectId, freeText);
    }

    @Override
    public String canonicalLocationName(long projectId, String freeText) {
        if (freeText == null || freeText.isBlank()) {
            return null;
        }
        LocationNormalizationService.LocationRef ref = locationNormalizationService.canonical(projectId, freeText);
        // 与 legacy 调用点等价：canonical 未命中时给出修剪后的入参名，调用方按「保持原位置」使用
        return ref == null ? null : ref.name();
    }

    /**
     * 实体 → 视图（字段搬运，无换算）。
     *
     * @param location 地点实体
     *
     * @return 地点视图
     */
    private static WorldLocationView toView(ActorWorldLocation location) {
        return new WorldLocationView(location.getId(), location.getName(), location.getType(),
                location.getIntro(), location.getImportance(), location.getSortOrder(),
                location.getCenterX(), location.getCenterZ(), location.getRadius(),
                location.getRegionDesc());
    }
}
