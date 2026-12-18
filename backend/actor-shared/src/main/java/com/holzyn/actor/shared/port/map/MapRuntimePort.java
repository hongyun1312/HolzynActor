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

package com.holzyn.actor.shared.port.map;

import com.holzyn.actor.shared.dto.map.MapFeatureFootprint;
import com.holzyn.actor.shared.dto.map.MapNpcPosition;
import com.holzyn.actor.shared.dto.map.MapPathView;

import java.util.List;
import java.util.Optional;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 地图运行面契约（P55）。
 *
 * <p><b>谁提供</b>：{@code map} 插件（{@code NpcPositionService} 角色坐标 + {@code actor_map_feature}
 * 要素覆盖）。<b>谁消费</b>：world（对话位置同步、地点中心回填）。</p>
 *
 * <p><b>为什么与 P11 {@code MapQueryPort} 分开</b>：两个端口的<b>坐标单位不同</b>——P11 是沙盘格
 * （渲染单位，{@code actor_sandbox_state}），本端口是地图域米（{@code actor_npc_position} /
 * {@code actor_map_feature} / {@code actor_world_location}）。合成一个端口就会出现「同一个
 * {@code x} 有时是格、有时是米」，这正是历史上「差半米找不到人」的成因。</p>
 *
 * <p><b>为什么写也在契约里</b>：{@code actor_npc_position} 的唯一写入口是 map 的
 * {@code NpcPositionService}；world 的对话位置同步必须「把参与者挪到会话地点」，这件事只能写
 * 这张表。读端口另配写方法在架构上不干净，但把写拆到「第四个地图端口」同样是把一个领域切成碎片
 * ——这里的取舍是：<b>坐标是 map 独占的运行时事实，读写成对出现</b>；要素与坐标同属 map 运行面，
 * 因此同一个端口。</p>
 *
 * <p><b>事务语义</b>（设计文档 §5.4）：实现禁止开新事务（T2）；写操作与调用方同事务（T3）。
 * {@code putNpcPosition} 的落盘由提供方 {@code saveAndFlush} 保证（权威坐标必须返回即落盘）。</p>
 */
@FrozenApi(since = "1.2.0", owner = "map", status = FrozenApi.Status.DRAFT,
        note = "B5 收口 world->map；沙盘格读仍走 P11，本端口只碰地图域坐标")
public interface MapRuntimePort {

    /**
     * 某个角色在地图域的坐标。
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 角色引用
     *
     * @return 坐标；该角色尚未落位时 empty
     */
    Optional<MapNpcPosition> npcPositionOf(long projectId, String characterRef);

    /**
     * 写入/更新一个角色坐标（保留未给出的旧字段：名字为空沿用旧名）。
     *
     * @param position 坐标（{@code projectId}/{@code characterRef} 必填）
     */
    void putNpcPosition(MapNpcPosition position);

    /**
     * 项目最新一张地图的要素覆盖（按要素排序字段升序）。
     *
     * <p><b>为什么是「项目最新地图」而不是「地图 ID」</b>：地点表只记项目，不记它属于哪张地图；
     * 重生成后旧地图的行仍是历史数据，回填只该对齐当前这张。</p>
     *
     * @param projectId 项目 ID
     *
     * @return 要素列表（无地图/无要素时为空列表，永不 {@code null}）
     */
    List<MapFeatureFootprint> featuresOfProject(long projectId);

    /**
     * 项目全部角色坐标（只取定位所需列）。
     *
     * <p><b>为什么与 {@link #npcPositionOf} 并存</b>：单查是「这个人现在在哪」，批量是「把这个项目的
     * 坐标一次读全」（调试面板、空间审计的入口）。让批量调用方循环单查，等于把 N+1 次查询
     * 藏进一个看起来无害的 for 循环。</p>
     *
     * @param projectId 项目 ID
     *
     * @return 坐标列表（按行 ID 升序；无记录为空列表，永不 {@code null}）
     */
    List<MapNpcPosition> npcPositionsOf(long projectId);

    /**
     * 角色最近的权威路径行（{@code actor_npc_path}，米制）。
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 角色引用
     *
     * @param limit 最多返回条数（{@code <=0} 取实现默认）
     *
     * @return 路径视图列表（按 ID 倒序；无记录为空列表）
     */
    List<MapPathView> pathsOf(long projectId, String characterRef, int limit);

    /**
     * 要素编码 → 展示名（{@code actor_map_feature.name}）。
     *
     * @param projectId 项目 ID
     *
     * @param featureCode 要素编码
     *
     * @return 名称；未命中返回 {@code null}
     */
    String featureNameOf(long projectId, String featureCode);

    /**
     * 丢弃某项目的坐标内存视图（地图重建后调用）。
     *
     * <p><b>为什么写动作在只读端口里</b>：{@code NpcPositionService} 有内存视图，重建地图后必须失效，
     * 否则下一次读会命中旧地图的坐标。这不是「写业务数据」，是缓存失效——与 {@code applyRate}
     * 只改内存态同性质，不开新事务（§5.4 T2）。</p>
     *
     * @param projectId 项目 ID
     */
    void invalidate(long projectId);
}
