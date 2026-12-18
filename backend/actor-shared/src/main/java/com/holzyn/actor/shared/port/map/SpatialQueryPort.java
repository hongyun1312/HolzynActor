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

import com.holzyn.actor.shared.dto.map.MapPathView;
import com.holzyn.actor.shared.dto.map.MapPlaceView;
import com.holzyn.actor.shared.dto.map.SpatialCandidateView;
import com.holzyn.actor.shared.dto.map.SpatialFixView;
import com.holzyn.actor.shared.dto.map.SpatialTargetView;

import java.util.List;
import java.util.Optional;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 空间事实只读契约（P70）。
 *
 * <p><b>谁提供</b>：{@code map} 插件（{@code WorldMapQueryService} + {@code NpcSpatialView} +
 * {@code NpcPlaceView} + {@code TargetResolver} + {@code actor_npc_path} 读侧）。
 * <b>谁消费</b>：agent（感知的空间段、行动落点解析）、npc（空间判定）、ops（时间审计的到达复算）。</p>
 *
 * <p><b>为什么合并成一端口</b>：这些方法回答的是<b>同一个问题</b>——「这个世界此刻的空间事实是什么」
 * （我在哪、附近有谁、这附近有什么、从 A 到 B 多远、这个目标能不能落点）。按原来的四个服务各开
 * 一个端口，会让「同一个坐标口径」散在四处，而它们共享的正是那条铁律：
 * <b>格制（沙盘）与米制（地图）不能混用</b>。合并后，单位口径由提供方统一解释。</p>
 *
 * <p><b>为什么 {@code bearing/distanceText/spatialToken} 这类纯函数也在契约里</b>：它们不是「计算工具」，
 * 而是<b>方位词汇与坐标令牌的唯一口径</b>（「东南」怎么算、令牌怎么编码）。调用方各写一份，
 * 就会出现同一对坐标在两个模块里方位不同。</p>
 *
 * <p><b>事务边界</b>：只读，不开事务（§5.4 T2）。</p>
 */
@FrozenApi(since = "1.2.0", owner = "map", status = FrozenApi.Status.DRAFT,
        note = "R3-B6；空间只读面（地点/坐标/候选/路径/方位），写侧在 P69/P78")
public interface SpatialQueryPort {

    /**
     * 角色此刻所在地点。
     *
     * @param projectId 项目 ID
     *
     * @param npcRef 角色引用
     *
     * @return 地点视图（未知地点返回 {@code featureCode=""}、{@code name=""}，永不 {@code null}）
     */
    MapPlaceView placeAt(long projectId, String npcRef);

    /**
     * 角色是否在指定游戏秒之后到过当前位置。
     *
     * @param projectId 项目 ID
     *
     * @param npcRef 角色引用
     *
     * @param spaceSecond 参照游戏秒（可空）
     *
     * @return true=到达发生在参照时刻之后
     */
    boolean arrivedAfter(long projectId, String npcRef, Long spaceSecond);

    /**
     * 角色坐标的统一读口径（权威优先、沙盘回退）。
     *
     * @param projectId 项目 ID
     *
     * @param npcRef 角色引用
     *
     * @param gameSecond 参照游戏秒（可空）
     *
     * @return 坐标视图；两侧都没有记录时 empty
     */
    Optional<SpatialFixView> fixOf(long projectId, String npcRef, Long gameSecond);

    /**
     * 要素编码 → 展示名。
     *
     * @param projectId 项目 ID
     *
     * @param featureCode 要素编码
     *
     * @return 名称；未命中返回 {@code null}
     */
    String featureName(long projectId, String featureCode);

    /**
     * 以某点为中心的空间候选（可去的地方）。
     *
     * @param projectId 项目 ID
     *
     * @param x 中心 X（米）
     *
     * @param z 中心 Z（米）
     *
     * @param limit 最多返回条数（{@code <=0} 取实现默认）
     *
     * @return 候选列表（按距离近→远）
     */
    List<SpatialCandidateView> candidates(long projectId, double x, double z, int limit);

    /**
     * 附近的权威坐标行（他人位置）。
     *
     * <p><b>为什么必须有 {@code excludeRef}</b>：这个方法的语义是「我旁边有谁」，而说话者自己的坐标行
     * 永远在半径 0 处——不排除就会产出「看到自己正从身旁经过」。排除条件放在提供方，是因为
     * 「自己的行算不算邻居」属于坐标口径的一部分；交给每个调用方各自 {@code filter} 就是第二套口径。</p>
     *
     * @param projectId 项目 ID
     *
     * @param x 中心 X（米）
     *
     * @param z 中心 Z（米）
     *
     * @param excludeRef 要排除的角色引用（通常是自己；可空）
     *
     * @param radiusM 半径（米；{@code <=0} 取实现默认）
     *
     * @param limit 最多返回条数（{@code <=0} 取实现默认）
     *
     * @return 坐标视图列表（近→远）
     */
    List<SpatialFixView> nearbyAuthority(long projectId, double x, double z, String excludeRef,
                                         double radiusM, int limit);

    /**
     * 沙盘坐标所在地点名。
     *
     * @param projectId 项目 ID
     *
     * @param sandboxX 沙盘 X（格）
     *
     * @param sandboxZ 沙盘 Z（格）
     *
     * @return 地点名；不落在任何地点内时 {@code null}
     */
    String regionAt(long projectId, double sandboxX, double sandboxZ);

    /**
     * 沙盘坐标附近的角色引用。
     *
     * @param projectId 项目 ID
     *
     * @param sandboxX 沙盘 X（格）
     *
     * @param sandboxZ 沙盘 Z（格）
     *
     * @param excludeRef 排除的角色引用（可空）
     *
     * @param radiusGrids 半径（格）
     *
     * @return 角色引用列表（近→远）
     */
    List<String> nearbyRefs(long projectId, double sandboxX, double sandboxZ,
                            String excludeRef, double radiusGrids);

    /**
     * 沙盘坐标到目标地点的距离文本。
     *
     * @param projectId 项目 ID
     *
     * @param sandboxX 沙盘 X（格）
     *
     * @param sandboxZ 沙盘 Z（格）
     *
     * @param targetLocationId 目标地点 ID（可空=无法按地点判定距离）
     *
     * @return 距离文本（「近，约 30 步」）；无法判定时 {@code null}
     */
    String distanceToTarget(long projectId, double sandboxX, double sandboxZ, Long targetLocationId);

    /**
     * 地点名 → 地点 ID。
     *
     * @param projectId 项目 ID
     *
     * @param locationName 地点名
     *
     * @return 地点 ID；未命中 {@code null}
     */
    Long locationIdByName(long projectId, String locationName);

    /**
     * 方位文本（「东南」）。
     *
     * @param fromX 起点 X
     *
     * @param fromZ 起点 Z
     *
     * @param toX 终点 X
     *
     * @param toZ 终点 Z
     *
     * @return 方位文本
     */
    String bearing(double fromX, double fromZ, double toX, double toZ);

    /**
     * 距离文本（米 → 「约 120 米」）。
     *
     * @param meters 距离（米）
     *
     * @return 距离文本
     */
    String distanceText(double meters);

    /**
     * 坐标令牌（「x,z@gs」，用于感知去重）。
     *
     * @param x 坐标 X
     *
     * @param z 坐标 Z
     *
     * @param gameSecond 游戏秒
     *
     * @return 令牌
     */
    String spatialToken(double x, double z, long gameSecond);

    /**
     * 目标引用 → 可落点坐标。
     *
     * @param projectId 项目 ID
     *
     * @param targetRef 目标引用（要素/地点/NPC/坐标文本）
     *
     * @return 解析结果；无法解析时 empty
     */
    Optional<SpatialTargetView> resolveTarget(long projectId, String targetRef);

    /**
     * 行动文本 → 目标地点文本（诊断/回包用）。
     *
     * @param action 行动文本
     *
     * @return 目标地点文本；无目标返回 {@code null}
     */
    String destinationText(String action);

    /**
     * 角色最近的权威路径行。
     *
     * @param projectId 项目 ID
     *
     * @param npcRef 角色引用
     *
     * @param limit 最多返回条数（{@code <=0} 取实现默认）
     *
     * @return 路径视图列表（按 ID 倒序）
     */
    List<MapPathView> pathsOf(long projectId, String npcRef, int limit);

    /**
     * 角色当前「正在走」的那条路径（{@code status=walking}，按 ID 倒序取最新一条）。
     *
     * <p><b>为什么单开一个方法而不是让调用方从 {@link #pathsOf} 里挑</b>：路径状态过滤属于
     * 路径表的读口径。让调用方先按 {@code limit} 拉一批再 {@code filter("walking")}，等于把
     * 「往回翻多少条才够」变成各调用方的猜测——翻少了会漏掉在途行（感知于是说「站着」），
     * 翻多了则是每次感知都白读几百行。状态条件留在 SQL 侧，这两个问题一起消失。</p>
     *
     * @param projectId 项目 ID
     *
     * @param npcRef 角色引用
     *
     * @return 在途路径；没有在途行时 empty
     */
    Optional<MapPathView> walkingPathOf(long projectId, String npcRef);
}
