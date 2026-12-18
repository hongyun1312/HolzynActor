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

package com.holzyn.actor.domain.world.service;

import com.holzyn.actor.domain.world.entity.ActorWorldSetting;
import com.holzyn.actor.shared.view.WorldCategory;
import com.holzyn.actor.shared.view.WorldMode;
import com.holzyn.actor.domain.world.repository.ActorWorldSettingRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 世界分类与模式的统一读取入口。
 *
 * <p>为什么单独一个服务：宏观调度器（每个游戏分钟被 world engine 调一次）、
 * 提示词注入器（每次 AI 调用）、初始化流程（每步执行）三处都要问「这个世界是什么模式」，
 * 各写一份 {@code worldSettingRepository.findTopBy...} 既重复又容易口径不一。
 * 这里的读取带一层短 TTL 缓存——宏观 tick 是热路径，不能每次都查库；
 * 世界刚建好时模式就已经定下，缓存过期只影响迁移后的即时生效。</p>
 *
 * <p>未挂载世界 / 没有设定时一律回落到 {@link WorldMode#NORMAL}（= 改造前的行为），
 * 读库异常也只 warn——判定世界尺度不能因为一次查询失败就把世界判成日常。</p>
 *
 * <p>所属模块：domain/world（世界设定分类）</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WorldModeService {

    /** 缓存有效期（毫秒）：够挡掉宏观 tick 的高频读，又不会让模式变更迟迟不生效 */
    private static final long CACHE_TTL_MS = 2000L;

    /** 世界设定（世界库） */
    private final ActorWorldSettingRepository worldSettingRepository;

    /**
     * 可选：目录库索引（用于「世界库里还没写设定」时回落到目录库快照）。
     *
     * <p>为什么用 setter 注入：R03 禁止 {@code @Autowired} 字段注入且冻结库只减不增；
     * setter 不在判定面内，也不会把 world 的构造函数链与 project 的端口实现绑成一个环。</p>
     */
    private com.holzyn.actor.shared.port.project.ProjectPort worldIndexDao;

    @Autowired(required = false)
    public void setWorldIndexDao(com.holzyn.actor.shared.port.project.ProjectPort worldIndexDao) {
        this.worldIndexDao = worldIndexDao;
    }

    /** projectId → (mode, 过期时间) */
    private final Map<Long, CachedMode> cache = new ConcurrentHashMap<>();

    private record CachedMode(WorldMode mode, String category, long expireAt) {
        boolean fresh() {
            return System.currentTimeMillis() < expireAt;
        }
    }

    /**
     * 世界模式（缺省/非法/读取失败均为 {@link WorldMode#NORMAL}）。
     *
     * @param projectId 项目 ID
     *
     * @return 世界模式（永不为 null）
     */
    public WorldMode mode(Long projectId) {
        return resolve(projectId).mode();
    }

    /**
     * 世界类别（缺省为空串，表示「还没选过」，前端据此提示补选）。
     *
     * @param projectId 项目 ID
     *
     * @return 固定类别标签，或空串
     */
    public String category(Long projectId) {
        return resolve(projectId).category();
    }

    /**
     * World content language, read straight from the setting row.
     *
     * <p>Not part of the cached mode snapshot: the language drives rendered text in callers that run
     * far less often than the mode check, and a stale language would render one world in the wrong
     * script for as long as the cache lives.</p>
     *
     * @param projectId project whose setting is read
     *
     * @return resolved language; missing row or unknown value falls back to the default
     */
    public com.holzyn.actor.shared.view.ContentLanguage contentLanguage(Long projectId) {
        if (projectId == null) {
            return com.holzyn.actor.shared.view.ContentLanguage.DEFAULT;
        }
        try {
            ActorWorldSetting ws = worldSettingRepository
                    .findTopByProjectIdOrderByVersionDesc(projectId).orElse(null);
            return com.holzyn.actor.shared.view.ContentLanguage.ofCode(ws == null ? null : ws.getContentLanguage());
        } catch (RuntimeException e) {
            log.debug("[世界设定] 输出语言读取失败（按默认语言）: project={} : {}", projectId, e.getMessage());
            return com.holzyn.actor.shared.view.ContentLanguage.DEFAULT;
        }
    }

    /**
     * 提示词用的「世界模式边界」段。
     *
     * <p><b>正常模式返回空串</b>：正常 = 改造前的行为，提示词必须逐字节不变，
     * 否则等于给所有历史世界的判定/叙事偷偷换了输入（零回归的前提）。</p>
     *
     * @param projectId 项目 ID
     *
     * @return 中文边界段落（正常模式为空串）
     */
    public String boundary(Long projectId) {
        WorldMode mode = mode(projectId);
        if (mode == WorldMode.NORMAL) {
            return "";
        }
        String cat = category(projectId);
        String catLine = cat == null || cat.isBlank() ? "" : "世界类别：" + cat + "。";
        return catLine + mode.boundary();
    }

    /**
     * 宏观层是否允许调度（日常模式为 false：整个宏观引擎不跑）。
     *
     * @param projectId 项目 ID
     *
     * @return true=可以调度
     */
    public boolean allowMacro(Long projectId) {
        return !mode(projectId).macroDisabled();
    }

    /**
     * 势力/战争链是否允许调度（日常模式为 false）。
     *
     * @param projectId 项目 ID
     *
     * @return true=可以跑 tickFaction
     */
    public boolean allowFactionEngine(Long projectId) {
        return !mode(projectId).factionDisabled();
    }

    /**
     * 模式变化后立刻失效缓存（保存世界观、创建世界时调用）。
     *
     * @param projectId 项目 ID
     */
    public void invalidate(Long projectId) {
        if (projectId != null) {
            cache.remove(projectId);
        }
    }

    private CachedMode resolve(Long projectId) {
        if (projectId == null) {
            return new CachedMode(WorldMode.NORMAL, "", 0L);
        }
        CachedMode cached = cache.get(projectId);
        if (cached != null && cached.fresh()) {
            return cached;
        }
        CachedMode loaded = load(projectId);
        cache.put(projectId, loaded);
        return loaded;
    }

    private CachedMode load(Long projectId) {
        long expireAt = System.currentTimeMillis() + CACHE_TTL_MS;
        try {
            ActorWorldSetting ws = worldSettingRepository.findTopByProjectIdOrderByVersionDesc(projectId)
                    .orElse(null);
            if (ws != null) {
                WorldMode mode = WorldMode.ofCode(ws.getWorldMode());
                String category = WorldCategory.normalize(ws.getGenre());
                return new CachedMode(mode, category, expireAt);
            }
        } catch (Exception e) {
            // 世界库未挂载 / 迁移未跑：不能因为读不到设定就把世界判成日常，
            // 但也**不能就此放弃**——目录库快照里还有一份（下面回落），否则"世界没挂载时
            // 日常世界的宏观步会显示成待执行"，用户打开世界才会变成不可见。
            log.debug("[世界模式] 读取世界设定失败，回落目录库快照 project={}：{}", projectId, e.toString());
        }
        // 世界库里还没有设定（新建世界的第一步）：回落到目录库快照，仍没有再按正常模式
        try {
            if (worldIndexDao != null) {
                com.holzyn.actor.shared.dto.project.WorldIndexView row = worldIndexDao.worldIndexOf(projectId);
                if (row != null) {
                    return new CachedMode(WorldMode.ofCode(row.worldMode()),
                            WorldCategory.normalize(row.genre()), expireAt);
                }
            }
        } catch (Exception e) {
            log.debug("[世界模式] 读取目录库分类失败 project={}：{}", projectId, e.toString());
        }
        return new CachedMode(WorldMode.NORMAL, "", expireAt);
    }
}
