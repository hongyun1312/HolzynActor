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

import com.holzyn.actor.domain.world.entity.ActorStoryPlan;
import com.holzyn.actor.domain.world.entity.ActorWorldLocation;
import com.holzyn.actor.domain.world.entity.ActorWorldSetting;
import com.holzyn.actor.shared.view.WorldCategory;
import com.holzyn.actor.shared.view.WorldMode;
import com.holzyn.actor.domain.world.repository.ActorStoryPlanRepository;
import com.holzyn.actor.domain.world.repository.ActorWorldSettingRepository;
import com.holzyn.actor.domain.world.repository.WorldLocationRepository;
import com.holzyn.actor.domain.world.service.LocationNormalizationService;
import com.holzyn.actor.shared.dto.world.RegionGeometry;
import com.holzyn.actor.shared.dto.world.StoryPlanCommand;
import com.holzyn.actor.shared.dto.world.StoryPlanView;
import com.holzyn.actor.shared.dto.world.WorldLocationCommand;
import com.holzyn.actor.shared.dto.world.WorldLocationView;
import com.holzyn.actor.shared.dto.world.WorldSettingCommand;
import com.holzyn.actor.shared.dto.world.WorldSettingView;
import com.holzyn.actor.shared.port.worldgen.WorldSeedPort;
import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.List;

/**
 * 世界种子数据端口的过渡实现（随 world/project 构件收口）。
 *
 * <p><b>为什么设定的写入走 {@code ProjectService.saveWorldSetting} 而不是直接写仓储</b>：
 * 那个方法是<b>既有的唯一写入口</b>——它自己带版本化覆盖语义、提交后的常识向量化动作、
 * 以及 {@code WorldSettingDTO} 的字段校验。绕过它直接 {@code repository.save} 会造出第二条写路径
 * （AGENTS §8.1.4），而且丢掉「保存后触发向量化」这个副作用。 project 构件收口时这条写路径
 * 会整体迁到 world，届时只换适配器实现，契约不动。</p>
 *
 * <p><b>为什么地点与故事规划直接写仓储</b>：这两个领域当前没有门面服务（地点只有归一服务，
 * 故事规划只有 worldgen 自己的读写）。直接写仓储是「暂时没有门面」的诚实表达——
 * 硬造一个 {@code WorldLocationService} 只是把 {@code repository.save} 包一层。</p>
 *
 * <p><b>为什么版本号在适配器里算</b>：{@code nextVersion} 是「同一项目的历史链」规则，
 * 属于 world 表的写入语义。放到 worldgen 侧会让两个写者（人工保存 + 生成落库）各算一套版本。</p>
 */
@Slf4j
public class WorldSeedPortAdapter implements WorldSeedPort {

    /** 世界设定仓储（最新版读写；设定表的唯一写入口在本适配器） */
    private final ActorWorldSettingRepository settingRepository;

    /** 地点仓储 */
    private final WorldLocationRepository locationRepository;

    /** 地点归一服务 */
    private final LocationNormalizationService locationNormalizationService;

    /** 故事规划仓储 */
    private final ActorStoryPlanRepository storyPlanRepository;

    /** 地点服务（AI 提取 + 全量替换；地点表的唯一写入口） */
    private final com.holzyn.actor.domain.world.service.WorldLocationService worldLocationService;

    /**
     * 构造器。
     *
     * @param settingRepository 世界设定仓储
     *
     * @param locationRepository 地点仓储
     *
     * @param locationNormalizationService 地点归一服务
     *
     * @param storyPlanRepository 故事规划仓储
     *
     * @param worldLocationService 地点服务（提取 / 全量替换）
     */
    public WorldSeedPortAdapter(ActorWorldSettingRepository settingRepository,
                                WorldLocationRepository locationRepository,
                                LocationNormalizationService locationNormalizationService,
                                ActorStoryPlanRepository storyPlanRepository,
                                com.holzyn.actor.domain.world.service.WorldLocationService worldLocationService) {
        this.settingRepository = settingRepository;
        this.locationRepository = locationRepository;
        this.locationNormalizationService = locationNormalizationService;
        this.storyPlanRepository = storyPlanRepository;
        this.worldLocationService = worldLocationService;
    }

    @Override
    public WorldSettingView latestSetting(long projectId) {
        return settingRepository.findTopByProjectIdOrderByVersionDesc(projectId)
                .map(WorldSeedPortAdapter::toView).orElse(null);
    }

    @Override
    public WorldSettingView saveSetting(WorldSettingCommand command) {
        // 覆盖更新：直接取最新一条记录更新，不新增版本（用户每次保存看到同一条数据）
        ActorWorldSetting target = settingRepository
                .findTopByProjectIdOrderByVersionDesc(command.projectId()).orElse(null);
        if (target == null) {
            target = new ActorWorldSetting();
            target.setProjectId(command.projectId());
            target.setVersion(1);
        }
        target.setName(command.name());
        // Genre is fixed to eight labels. A user form is rejected outright so the picker can ask
        // again; a worldgen confirm narrows and keeps what the world already carries, because that
        // run has already been paid for and answers only once (see WorldCategory.narrowOrKeep).
        String genre = command.genre() == null ? "" : command.genre().trim();
        boolean fromWorldgen = command.worldgenTaskId() != null;
        if (fromWorldgen) {
            target.setGenre(WorldCategory.narrowOrKeep(genre, target.getGenre()));
        } else {
            target.setGenre(genre.isEmpty() ? null : WorldCategory.require(genre));
        }
        // 世界模式：创建时写入，之后一律沿用已有值（模式不可更改——工作流、初始化步骤、
        // 页面集与引擎子系统都按它定型，中途改等于把世界换成另一个）
        String requested = command.worldMode() == null ? "" : command.worldMode().trim();
        WorldMode existing = WorldMode.find(target.getWorldMode()).orElse(null);
        WorldMode resolved = existing != null ? existing
                : (requested.isEmpty() ? WorldMode.NORMAL : WorldMode.ofCode(requested));
        if (existing != null && !requested.isEmpty() && !existing.code().equalsIgnoreCase(requested)
                && !existing.label().equals(requested)) {
            log.debug("[世界设定] 忽略模式修改请求：project={}, 已有={}, 请求={}",
                    command.projectId(), existing.code(), requested);
        }
        target.setWorldMode(resolved.code());
        // Output language: the request wins when present (it is user-editable), otherwise keep the
        // stored value, otherwise the default. Unknown values are normalised here so a hand-edited
        // database or an old import package can never inject a third language into the prompts.
        String requestedLanguage = command.contentLanguage() == null ? "" : command.contentLanguage().trim();
        com.holzyn.actor.shared.view.ContentLanguage language = requestedLanguage.isEmpty()
                ? com.holzyn.actor.shared.view.ContentLanguage.ofCode(target.getContentLanguage())
                : com.holzyn.actor.shared.view.ContentLanguage.ofCode(requestedLanguage);
        target.setContentLanguage(language.code());
        target.setEra(command.era());
        target.setGeography(command.geography());
        target.setFactions(command.factions());
        target.setMagicSystem(command.magicSystem());
        target.setCulture(command.culture());
        target.setHistory(command.history());
        target.setFreeText(command.freeText());
        target.setWorldgenTaskId(command.worldgenTaskId());
        target.setStatus(1);
        return toView(settingRepository.save(target));
    }

    @Override
    public String normalizeGenre(String raw) {
        return WorldCategory.normalize(raw);
    }

    @Override
    public List<String> genreLabels() {
        return WorldCategory.labels();
    }

    @Override
    public WorldSettingView renameSetting(long projectId, String name) {
        ActorWorldSetting row = settingRepository
                .findTopByProjectIdOrderByVersionDesc(projectId).orElse(null);
        if (row == null) {
            return null;
        }
        row.setName(name);
        return toView(settingRepository.save(row));
    }

    @Override
    public List<WorldLocationView> locationsOf(long projectId) {
        List<WorldLocationView> out = new ArrayList<>();
        for (ActorWorldLocation location : locationRepository.findByProjectId(projectId)) {
            out.add(new WorldLocationView(location.getId(), location.getName(), location.getType(),
                    location.getIntro(), location.getImportance(), location.getSortOrder(),
                    location.getCenterX(), location.getCenterZ(), location.getRadius(),
                    location.getRegionDesc()));
        }
        return out;
    }

    @Override
    public String normalizeLocationName(long projectId, String rawName) {
        return locationNormalizationService.normalizedName(projectId, rawName);
    }

    @Override
    public long appendLocation(WorldLocationCommand command) {
        ActorWorldLocation entity = new ActorWorldLocation();
        entity.setProjectId(command.projectId());
        entity.setName(command.name());
        entity.setType(command.type());
        entity.setIntro(command.intro());
        entity.setImportance(command.importance() == null ? 3 : command.importance());
        entity.setSortOrder(command.sortOrder() == null ? 0 : command.sortOrder());
        return locationRepository.save(entity).getId();
    }

    @Override
    public void applyRegionGeometry(long projectId, java.util.List<RegionGeometry> regions) {
        if (regions == null || regions.isEmpty()) {
            return;
        }
        java.util.Map<Long, ActorWorldLocation> byId = new java.util.LinkedHashMap<>();
        for (ActorWorldLocation row : locationRepository.findByProjectId(projectId)) {
            byId.put(row.getId(), row);
        }
        for (RegionGeometry g : regions) {
            if (g == null || g.locationId() == null) {
                continue;
            }
            ActorWorldLocation row = byId.get(g.locationId());
            if (row == null) {
                // 归属不符或已被删除：跳过（一次重生成不该因为旧区域消失而整批失败）
                continue;
            }
            if (g.centerX() != null) {
                row.setCenterX(g.centerX());
            }
            if (g.centerZ() != null) {
                row.setCenterZ(g.centerZ());
            }
            if (g.radius() != null) {
                row.setRadius(g.radius());
            }
            if (g.regionDesc() != null) {
                row.setRegionDesc(g.regionDesc());
            }
            locationRepository.save(row);
        }
    }

    @Override
    public List<WorldLocationView> extractLocationsFromGeography(long userId, String geography) {
        return worldLocationService.extractFromGeography(userId, geography).stream()
                .map(dto -> new WorldLocationView(null, dto.getName(), dto.getType(), dto.getIntro(),
                        dto.getImportance(), dto.getSortOrder(), null, null, null, null))
                .toList();
    }

    @Override
    public List<WorldLocationView> replaceLocations(long projectId, List<WorldLocationCommand> items) {
        List<com.holzyn.actor.domain.world.dto.WorldLocationDTO> dtos = new ArrayList<>();
        if (items != null) {
            for (WorldLocationCommand c : items) {
                if (c == null) {
                    continue;
                }
                com.holzyn.actor.domain.world.dto.WorldLocationDTO dto =
                        new com.holzyn.actor.domain.world.dto.WorldLocationDTO();
                dto.setName(c.name());
                dto.setType(c.type());
                dto.setIntro(c.intro());
                dto.setImportance(c.importance());
                dto.setSortOrder(c.sortOrder());
                dtos.add(dto);
            }
        }
        return worldLocationService.batchReplace(projectId, dtos).stream()
                .map(vo -> new WorldLocationView(vo.getId(), vo.getName(), vo.getType(), vo.getIntro(),
                        vo.getImportance(), vo.getSortOrder(), null, null, null, null))
                .toList();
    }

    @Override
    public void backfillLocationCenters(long projectId) {
        worldLocationService.backfillCentersFromMap(projectId);
    }

    @Override
    public StoryPlanView storyPlanOf(long projectId, long taskId) {
        return storyPlanRepository.findByProjectIdAndTaskId(projectId, taskId)
                .map(WorldSeedPortAdapter::toView).orElse(null);
    }

    @Override
    public StoryPlanView saveStoryPlan(StoryPlanCommand command) {
        ActorStoryPlan row = storyPlanRepository
                .findByProjectIdAndTaskId(command.projectId(), command.taskId())
                .orElseGet(() -> {
                    ActorStoryPlan created = new ActorStoryPlan();
                    created.setProjectId(command.projectId());
                    created.setTaskId(command.taskId());
                    created.setVersion(nextVersion(command.projectId()));
                    return created;
                });
        row.setStoryPlanJson(command.storyPlanJson());
        row.setStyleProfileJson(command.styleProfileJson());
        row.setStoryPlanMd(command.storyPlanMd());
        row.setStyleProfileMd(command.styleProfileMd());
        row.setAtmosphereSegment(command.atmosphereSegment());
        return toView(storyPlanRepository.save(row));
    }

    @Override
    public List<StoryPlanView> storyPlansOf(long projectId) {
        List<StoryPlanView> out = new ArrayList<>();
        for (ActorStoryPlan row : storyPlanRepository.findByProjectIdOrderByVersionAsc(projectId)) {
            out.add(toView(row));
        }
        return out;
    }

    /**
     * 下一个版本号（当前最大版本 + 1；无历史从 1 开始）。
     *
     * @param projectId 项目 ID
     *
     * @return 新版本号
     */
    private int nextVersion(long projectId) {
        return storyPlanRepository.findTopByProjectIdOrderByVersionDesc(projectId)
                .map(row -> row.getVersion() == null ? 1 : row.getVersion() + 1)
                .orElse(1);
    }

    /**
     * 实体 → 视图。
     *
     * @param setting 世界设定实体
     *
     * @return 视图
     */
    private static WorldSettingView toView(ActorWorldSetting setting) {
        return com.holzyn.actor.domain.world.service.WorldSettingViews.of(setting);
    }

    /**
     * 实体 → 视图。
     *
     * @param row 故事规划实体
     *
     * @return 视图
     */
    private static StoryPlanView toView(ActorStoryPlan row) {
        return new StoryPlanView(row.getId(), row.getProjectId(), row.getTaskId(), row.getVersion(),
                row.getStoryPlanJson(), row.getStyleProfileJson(), row.getStoryPlanMd(),
                row.getStyleProfileMd(), row.getAtmosphereSegment(), row.getCreatedAt());
    }
}
