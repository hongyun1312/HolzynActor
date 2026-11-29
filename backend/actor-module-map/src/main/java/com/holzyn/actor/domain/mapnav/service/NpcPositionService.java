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

package com.holzyn.actor.domain.mapnav.service;

import com.holzyn.actor.domain.mapnav.entity.ActorNpcPosition;
import com.holzyn.actor.domain.mapnav.repository.ActorNpcPositionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 角色坐标的<b>唯一写入口</b>（表 {@code actor_npc_position}）。
 *
 * <p><b>为什么必须只有一个写入口</b>：位置一旦有第二个写入方，就会出现「两个模块各自算了一份、
 * 差 3 米」的经典事故——AI 说他在门口、图上他还在街角，而且永远说不清谁错。约定是：
 * 想改位置只能调这里，其他模块（感知、决策、编曲、查询）一律只读。</p>
 *
 * <p><b>为什么在内存里留一份</b>：位置每 5 游戏分钟被 tick 刷一遍、又被渲染/感知高频读，
 * 每次都打 DB 既慢又没必要（一个项目几十行）。内存是权威读视图，DB 是持久化副本；
 * 进程重启时从 DB 读回。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class NpcPositionService {

    private final ActorNpcPositionRepository repository;

    /** 单行落库重试次数（乐观锁撞车时重读版本再试；位置语义是「最新为准」，不该被旧版本卡死） */
    private static final int SAVE_RETRY = 3;

    /** 项目 → (角色 → 坐标)。 */
    private final Map<Long, Map<String, ActorNpcPosition>> cache = new ConcurrentHashMap<>();

    /**
     * 列出一张图的全部角色坐标（只读）。
     *
     * @param projectId 项目
     * @return 坐标行（按角色引用排序）
     */
    public List<ActorNpcPosition> list(Long projectId) {
        Map<String, ActorNpcPosition> map = cache.computeIfAbsent(projectId, this::load);
        List<ActorNpcPosition> out = new ArrayList<>(map.values());
        out.sort((a, b) -> String.valueOf(a.getNpcRef()).compareTo(String.valueOf(b.getNpcRef())));
        return out;
    }

    /**
     * 单角色坐标。
     *
     * @param projectId 项目
     * @param npcRef    角色引用
     * @return 坐标；未落位返回 empty
     */
    public Optional<ActorNpcPosition> find(Long projectId, String npcRef) {
        if (npcRef == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(cache.computeIfAbsent(projectId, this::load).get(npcRef));
    }

    /**
     * 写入/更新一个角色坐标（唯一写入口）。
     *
     * @param projectId   项目
     * @param mapId       地图
     * @param npcRef      角色引用
     * @param npcName     角色名（可空，沿用旧值）
     * @param x           X（米）
     * @param z           Z（米）
     * @param heading     朝向（度）
     * @param indoor      是否室内
     * @param activity    活动
     * @param featureCode 所在要素 code
     * @param status      状态（static/walking/working）
     * @param gameSecond  对应游戏秒
     * @return 写入后的行
     */
    public ActorNpcPosition upsert(Long projectId, Long mapId, String npcRef, String npcName,
                                   double x, double z, double heading, boolean indoor,
                                   String activity, String featureCode, String status,
                                   long gameSecond) {
        Map<String, ActorNpcPosition> map = cache.computeIfAbsent(projectId, this::load);
        ActorNpcPosition row = map.get(npcRef);
        if (row == null) {
            row = new ActorNpcPosition();
            row.setProjectId(projectId);
            row.setMapId(mapId);
            row.setNpcRef(npcRef);
            map.put(npcRef, row);
        }
        row.setNpcName(npcName == null || npcName.isBlank() ? row.getNpcName() : npcName);
        row.setMapId(mapId);
        row.setX(x);
        row.setZ(z);
        row.setHeading(heading);
        row.setIndoor(indoor ? 1 : 0);
        row.setActivity(activity);
        row.setFeatureCode(featureCode);
        row.setStatus(status);
        row.setGameSecond(gameSecond);
        row.setUpdatedAt(LocalDateTime.now());
        // 没有地图归属的坐标不落库：map_id 是 NOT NULL，硬写只会在 DB 层抛「NULL not allowed」并被
        // 吞成一条 WARN。玩家化身的角色行没有地图归属（位置由化身自己的坐标列表达），
        // 这类行保留内存视图即可，不该反复产生写失败。
        if (mapId == null) {
            log.warn("[mapnav] 角色坐标缺少地图归属，跳过落库（内存视图仍生效）：project={} ref={}",
                    projectId, npcRef);
            return row;
        }
        try {
            return persistWithVersionRetry(row);
        } catch (Exception e) {
            log.warn("[mapnav] 写角色坐标失败（内存视图仍生效）：ref={} : {}", npcRef, e.getMessage());
            return row;
        }
    }

    /**
     * 批量写（tick 一帧的变更一次性落库）。
     *
     * <p>用 {@code saveAllAndFlush} 而不是 {@code saveAll}：权威坐标是「世界此刻在哪」的唯一真相，
     * 必须在本方法返回时已经落盘。真机实测过强杀进程后权威表回退到上一次正常 unmount 的状态，
     * 与渲染层、注入层同时错位——那正是三方对账最不能容忍的一种裂缝。</p>
     *
     * <p><b>逐行落库而不是整批 {@code saveAllAndFlush}</b>：整批提交时任意一行版本冲突会让
     * 本帧<b>所有</b>角色的坐标都写不进去（真机实测：一个陈旧版本行导致另外 13 行陪跑丢写）。
     * 行与行之间没有事务上的因果关系，逐行隔离更符合「单角色失败就地隔离」的既有纪律。</p>
     *
     * @param rows 行
     */
    public void saveAll(List<ActorNpcPosition> rows) {
        if (rows == null || rows.isEmpty()) {
            return;
        }
        for (ActorNpcPosition row : rows) {
            if (row == null) {
                continue;
            }
            try {
                persistWithVersionRetry(row);
            } catch (Exception e) {
                log.warn("[mapnav] 批量写角色坐标失败（内存视图仍生效）：ref={} : {}",
                        row.getNpcRef(), e.getMessage());
            }
        }
    }

    /**
     * 落库并让内存实例跟上库里的版本号。
     *
     * <p><b>为什么必须接住 {@code save} 的返回值</b>：JPA 的 {@code save} 对已存在实体执行 merge，
     * 返回的是<b>新的托管实例</b>，版本号只在返回实例上递增；调用方手里的旧实例版本不变。
     * 内存视图若继续持有旧实例，下一次落库必然带着过期版本，每一次 tick 都撞
     * {@code StaleObjectStateException}（真机实测：同一角色连续 363 次写失败，位置只能靠内存兜底）。
     * 这里把 id / 版本 / 更新时间写回调用方那一份，保证「内存视图持有的版本 = 库里最新版本」。</p>
     */
    private ActorNpcPosition persist(ActorNpcPosition row) {
        ActorNpcPosition saved = repository.saveAndFlush(row);
        row.setId(saved.getId());
        row.setRowVersion(saved.getRowVersion());
        row.setUpdatedAt(saved.getUpdatedAt());
        return row;
    }

    /** 落库 + 乐观锁冲突时对齐库内版本重试（并发写/缓存版本落后都收敛到库里的最新版本）。 */
    private ActorNpcPosition persistWithVersionRetry(ActorNpcPosition row) {
        for (int attempt = 1; ; attempt++) {
            try {
                return persist(row);
            } catch (OptimisticLockingFailureException e) {
                // 版本落后于库（另一线程先写了这一行）：先取库里当前版本再试，原样重试永远不会成功
                if (attempt >= SAVE_RETRY || !rebaseVersion(row)) {
                    throw e;
                }
            }
        }
    }

    /**
     * 用库里的当前版本号覆盖内存实例的版本号。
     *
     * @param row 待重试的行
     *
     * @return true=已对齐；false=行已被删除/读不到（不再重试）
     */
    private boolean rebaseVersion(ActorNpcPosition row) {
        if (row.getId() == null) {
            return false;
        }
        return repository.findById(row.getId())
                .map(fresh -> {
                    row.setRowVersion(fresh.getRowVersion());
                    return true;
                })
                .orElse(false);
    }

    /**
     * 清掉某张图的坐标与内存缓存（整图重生成时）。
     *
     * @param projectId 项目
     * @param mapId     地图
     */
    public void clear(Long projectId, Long mapId) {
        cache.remove(projectId);
        try {
            repository.deleteByMapId(mapId);
        } catch (Exception e) {
            log.warn("[mapnav] 清理角色坐标失败：{}", e.getMessage());
        }
    }

    /** 失效内存视图（外部改了库，如导入世界后）。 */
    public void invalidate(Long projectId) {
        if (projectId == null) {
            cache.clear();
        } else {
            cache.remove(projectId);
        }
    }

    /** 从库读一份进内存。 */
    private Map<String, ActorNpcPosition> load(Long projectId) {
        Map<String, ActorNpcPosition> map = new ConcurrentHashMap<>();
        try {
            for (ActorNpcPosition row : repository.findByProjectId(projectId)) {
                if (row.getNpcRef() != null) {
                    map.put(row.getNpcRef(), row);
                }
            }
        } catch (Exception e) {
            log.debug("[mapnav] 读角色坐标失败（首启正常）：{}", e.getMessage());
        }
        return map;
    }
}
