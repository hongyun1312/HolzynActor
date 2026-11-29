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

package com.holzyn.actor.life.memory.service;

import com.holzyn.actor.life.memory.entity.LifeEntityRef;
import com.holzyn.actor.life.memory.repository.LifeEntityRefRepository;
import com.holzyn.actor.shared.dto.CharacterRefView;
import com.holzyn.actor.shared.dto.WorldLocationView;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import com.holzyn.actor.shared.port.LocationQueryPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 实体索引：把世界里"有名字的东西"登记成记忆的线索字典。
 *
 * <p><b>为什么要有这一层</b>：中文人名、地名没有空格边界，通用分词既重又不准。而角色、地点
 * 本来就登记在各自的表里——直接读它们的名字建一份字典，召回时做包含匹配，准确且完全可复现。</p>
 *
 * <p><b>同步节奏</b>：项目内的角色/地点不会每秒变化，因此按游戏时间限频（默认每游戏小时一次）。
 * 字典缺失时召回会退化成"只按时间/重要度"，所以这里是"宁可有、不追求实时"。</p>
 *
 * <p><b>为什么读别人的表要走端口</b>：角色与地点的写入口在 npc/world 模块，本模块只借它们的
 * 只读契约建自己的索引，不持有别人的实体，也不在别人的表上写。</p>
 */
@Service
public class LifeEntityIndexer {

    private static final Logger log = LoggerFactory.getLogger(LifeEntityIndexer.class);

    /** 玩家在记忆里的固定引用：对话中"你"指向的记忆对象。 */
    public static final String PLAYER_REF = "player:local";

    /** 人物类实体的固定前缀。 */
    public static final String NPC_PREFIX = "npc:";

    /** 地点类实体的固定前缀。 */
    public static final String PLACE_PREFIX = "place:";

    private final LifeEntityRefRepository repository;

    private final ObjectProvider<CharacterQueryPort> characters;

    private final ObjectProvider<LocationQueryPort> locations;

    /** 项目 → 上次同步的游戏秒。 */
    private final Map<Long, Long> syncedAt = new ConcurrentHashMap<>();

    /** 同步间隔（游戏秒，默认 3600=1 游戏时）。 */
    @Value("${holzyn.actor.life-memory.entity.sync-interval-seconds:3600}")
    private long syncIntervalSeconds = 3600L;

    public LifeEntityIndexer(LifeEntityRefRepository repository,
                             ObjectProvider<CharacterQueryPort> characters,
                             ObjectProvider<LocationQueryPort> locations) {
        this.repository = repository;
        this.characters = characters;
        this.locations = locations;
    }

    /**
     * 确保该项目的实体字典是最新的（按游戏时间限频）。
     *
     * @param projectId  项目 ID
     *
     * @param gameSecond 当前游戏秒
     */
    public void ensureSynced(long projectId, long gameSecond) {
        Long last = syncedAt.get(projectId);
        if (last != null && gameSecond >= last && gameSecond - last < syncIntervalSeconds) {
            return;
        }
        synchronize(projectId, gameSecond);
    }

    /**
     * 立即同步一次（忽略限频；供调试与首次写入使用）。
     *
     * @param projectId  项目 ID
     *
     * @param gameSecond 当前游戏秒
     */
    public synchronized void synchronize(long projectId, long gameSecond) {
        syncCharacters(projectId, gameSecond);
        syncLocations(projectId, gameSecond);
        syncedAt.put(projectId, gameSecond);
    }

    /**
     * 该项目的实体字典（按显著度倒序）。
     *
     * @param projectId 项目 ID
     *
     * @return 实体列表（无则空列表）
     */
    public List<LifeEntityRef> dictionaryOf(long projectId) {
        return repository.findByProjectIdOrderBySalienceDesc(projectId);
    }

    /**
     * 该项目的已知人名（未完成抽取用）。
     *
     * @param projectId 项目 ID
     *
     * @return 人名列表（无则空列表）
     */
    public List<String> namesOf(long projectId) {
        List<String> names = new ArrayList<>();
        for (LifeEntityRef entity : dictionaryOf(projectId)) {
            if ("npc".equals(entity.getEntityType()) && entity.getName() != null) {
                names.add(entity.getName());
            }
        }
        return List.copyOf(names);
    }

    /**
     * 按引用取实体。
     *
     * @param projectId 项目 ID
     *
     * @param entityRef 实体引用
     *
     * @return 实体；不存在返回空
     */
    public Optional<LifeEntityRef> find(long projectId, String entityRef) {
        return repository.findByProjectIdAndEntityRef(projectId, entityRef);
    }

    /**
     * 按名字取实体（人物优先）。
     *
     * @param projectId 项目 ID
     *
     * @param name      名字
     *
     * @return 实体；未命中返回空
     */
    public Optional<LifeEntityRef> findByName(long projectId, String name) {
        if (name == null || name.isBlank()) {
            return Optional.empty();
        }
        LifeEntityRef fallback = null;
        for (LifeEntityRef entity : dictionaryOf(projectId)) {
            if (!name.equals(entity.getName())) {
                continue;
            }
            if ("npc".equals(entity.getEntityType())) {
                return Optional.of(entity);
            }
            if (fallback == null) {
                fallback = entity;
            }
        }
        return Optional.ofNullable(fallback);
    }

    /**
     * 该引用是否是玩家同构角色（{@code actor_profile.controller=player}）。
     *
     * <p><b>为什么生活记忆要跳过它</b>：对话事件会把玩家角色也列进参与者，旧记忆通道因此
     * 给玩家角色镜像了一份"玩家自己说的话"；生活记忆按角色持有，玩家角色的那一份不会进入
     * 任何 NPC 的提示词，却会在探针里被误读成"另一个 NPC 也记得"。玩家的记忆对象统一由
     * {@link #PLAYER_REF} 表示，由 NPC 的印象/未完成事项反向引用。</p>
     *
     * @param projectId    项目 ID
     *
     * @param characterRef 角色引用（{@code npc:{id}}）
     *
     * @return true=玩家角色（无法判定时按 false，宁可多记也不丢）
     */
    public boolean isPlayerCharacter(long projectId, String characterRef) {
        Long id = characterIdOf(characterRef);
        CharacterQueryPort port = characters.getIfAvailable();
        if (id == null || port == null) {
            return false;
        }
        try {
            var profile = port.profileInProject(id, projectId);
            return profile != null && profile.player();
        } catch (RuntimeException ex) {
            return false;
        }
    }

    /**
     * 角色引用 → 角色名（查不到返回 {@code null}）。
     *
     * @param projectId    项目 ID
     *
     * @param characterRef 角色引用
     *
     * @return 角色名或 {@code null}
     */
    public String nameOf(long projectId, String characterRef) {
        return find(projectId, characterRef).map(LifeEntityRef::getName).orElse(null);
    }

    private Long characterIdOf(String characterRef) {
        if (characterRef == null || !characterRef.startsWith(NPC_PREFIX)) {
            return null;
        }
        try {
            return Long.parseLong(characterRef.substring(NPC_PREFIX.length()));
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    /**
     * 提升实体显著度（被反复提到的人/地更容易成为线索）。
     *
     * @param projectId  项目 ID
     *
     * @param entityRef  实体引用
     *
     * @param gameSecond 当前游戏秒
     */
    public void touch(long projectId, String entityRef, long gameSecond) {
        repository.findByProjectIdAndEntityRef(projectId, entityRef).ifPresent(entity -> {
            entity.setGameSecond(gameSecond);
            entity.setLastSeenGameSecond(gameSecond);
            entity.setSalience(Math.min(1.0, (entity.getSalience() == null ? 0 : entity.getSalience()) + 0.05));
            repository.save(entity);
        });
    }

    private void syncCharacters(long projectId, long gameSecond) {
        CharacterQueryPort port = characters.getIfAvailable();
        if (port == null) {
            return;
        }
        try {
            for (CharacterRefView ref : port.refsOfProject(projectId)) {
                if (ref == null || ref.id() == null || ref.name() == null || ref.name().isBlank()) {
                    continue;
                }
                upsert(projectId, NPC_PREFIX + ref.id(), "npc", ref.name(), gameSecond);
            }
        } catch (RuntimeException ex) {
            log.warn("[life-memory] 角色实体同步失败：projectId={}，原因={}；本次跳过人物线索，"
                    + "召回退化为按时间/重要度", projectId, ex.toString());
        }
    }

    private void syncLocations(long projectId, long gameSecond) {
        LocationQueryPort port = locations.getIfAvailable();
        if (port == null) {
            return;
        }
        try {
            for (WorldLocationView location : port.locationsOf(projectId)) {
                if (location == null || location.id() == null || location.name() == null
                        || location.name().isBlank()) {
                    continue;
                }
                upsert(projectId, PLACE_PREFIX + location.id(), "place", location.name(), gameSecond);
            }
        } catch (RuntimeException ex) {
            log.warn("[life-memory] 地点实体同步失败：projectId={}，原因={}；本次跳过地点线索",
                    projectId, ex.toString());
        }
    }

    private void upsert(long projectId, String entityRef, String entityType, String name, long gameSecond) {
        LifeEntityRef entity = repository.findByProjectIdAndEntityRef(projectId, entityRef)
                .orElseGet(() -> {
                    LifeEntityRef created = new LifeEntityRef();
                    created.setProjectId(projectId);
                    created.setEntityRef(entityRef);
                    created.setEntityType(entityType);
                    created.setFirstSeenGameSecond(gameSecond);
                    created.setSalience(0.5);
                    return created;
                });
        entity.setName(name);
        entity.setGameSecond(gameSecond);
        entity.setLastSeenGameSecond(gameSecond);
        repository.save(entity);
    }
}
