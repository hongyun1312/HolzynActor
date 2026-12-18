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

import com.holzyn.actor.shared.dto.map.MapMovementView;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 沙盘移动契约（P69）。
 *
 * <p><b>谁提供</b>：{@code map} 插件（{@code MovementService}，沙盘格制 0..500）。
 * <b>谁消费</b>：agent（推进/取消/回家）、npc（人群移动与生理移动）。</p>
 *
 * <p><b>为什么与 P78 {@code NpcMovementPort} 并存</b>：两套移动引擎<b>坐标单位不同</b>——
 * 本端口是沙盘格（渲染轨迹），P78 是地图米（权威路径 {@code actor_npc_path}）。 已经为坐标
 * 拆过一次端口（P11 格 / P55 米），同一条判据在这里同样成立：合成一个端口就会出现
 * 「同一个 x 有时是格、有时是米」，而那正是「差半米找不到人」的成因。</p>
 *
 * <p><b>为什么返回值是视图而不是实体</b>：{@code ActorMovement} 带 JPA 映射与
 * {@code created_at/updated_at}，跨模块传实体等于把「谁能改移动行」交出去。调用方只读
 * 「起终点 / 到达时刻 / 状态」，因此给 {@link MapMovementView}。</p>
 *
 * <p><b>事务边界</b>：写动作与调用方同事务（§5.4 T3），实现不开新事务（T2）。</p>
 */
@FrozenApi(since = "1.2.0", owner = "map", status = FrozenApi.Status.DRAFT,
        note = "R3-B6；沙盘移动（格制）唯一入口，权威米制移动走 P78")
public interface MovementPort {

    /** 发起原因：日程计划。 */
    String REASON_PLAN = "plan";
    /** 发起原因：AI 决策。 */
    String REASON_DECISION = "decision";
    /** 发起原因：生理需求。 */
    String REASON_PHYSIO = "physio";
    /** 发起原因：回家。 */
    String REASON_HOME = "home";
    /** 发起原因：沙盘干预。 */
    String REASON_SANDBOX = "sandbox";

    /**
     * 发起一次沙盘移动（按目标地点）。
     *
     * @param projectId 项目 ID
     *
     * @param npcRef 角色引用
     *
     * @param npcType 角色类型
     *
     * @param reason 原因（{@code plan}/{@code decision}/{@code physio}/{@code home}/{@code sandbox}）
     *
     * @param targetLocationId 目标地点 ID（可空）
     *
     * @param targetLocationName 目标地点名（可空）
     *
     * @param gameSecond 当前游戏秒（可空）
     *
     * @return 移动行；无法发起时 {@code null}
     */
    MapMovementView startMove(long projectId, String npcRef, String npcType, String reason,
                              Long targetLocationId, String targetLocationName, Long gameSecond);

    /**
     * 推进一个 tick 的所有在途移动。
     *
     * @param projectId 项目 ID
     *
     * @param gameSecond 当前游戏秒
     */
    void tick(long projectId, Long gameSecond);

    /**
     * 取消在途移动。
     *
     * @param projectId 项目 ID
     *
     * @param npcRef 角色引用
     *
     * @param gameSecond 当前游戏秒
     */
    void cancelMove(long projectId, String npcRef, Long gameSecond);

    /**
     * 让角色回家。
     *
     * @param projectId 项目 ID
     *
     * @param npcRef 角色引用
     *
     * @param npcType 角色类型
     *
     * @param gameSecond 当前游戏秒
     */
    void goHome(long projectId, String npcRef, String npcType, Long gameSecond);

    /**
     * 是否在途。
     *
     * @param projectId 项目 ID
     *
     * @param npcRef 角色引用
     *
     * @return true=在途
     */
    boolean isInTransit(long projectId, String npcRef);

    /**
     * 在途移动行（不在途返回 {@code null}）。
     *
     * @param projectId 项目 ID
     *
     * @param npcRef 角色引用
     *
     * @return 移动视图；不在途时 {@code null}
     */
    MapMovementView inTransitMove(long projectId, String npcRef);
}
