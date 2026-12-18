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

import java.util.Optional;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 权威移动契约（P78）。
 *
 * <p><b>谁提供</b>：{@code map} 插件（{@code NpcMovementService} + {@code NpcIntentLock}，
 * 米制 {@code actor_npc_path}）。<b>谁消费</b>：agent（行动落点、tick 推进、意图驻留窗口）、
 * npc（状态机里的在途判定）。</p>
 *
 * <p><b>为什么与 P69 分开</b>：见 {@link MovementPort} 的裁定——格制与米制是两套坐标，
 * 不是一个端口的两个方法。本端口还多一件事：<b>意图驻留锁</b>（AI 让人去哪，日程在窗口内不抢人），
 * 那是权威路径独有的语义，沙盘轨迹没有。</p>
 *
 * <p><b>为什么 {@code hold} 带 {@code npcType}</b>：驻留锁只对特殊角色生效（人群由日程驱动），
 * 类型判定属于提供方；调用方传的是它已知的类型，不额外查一次。</p>
 */
@FrozenApi(since = "1.2.0", owner = "map", status = FrozenApi.Status.DRAFT,
        note = "R3-B6；权威米制移动 + 意图驻留窗口")
public interface NpcMovementPort {

    /**
     * 沿路网发起一次权威移动（A* 规划 + 落库 {@code actor_npc_path}）。
     *
     * @param projectId 项目 ID
     *
     * @param npcRef 角色引用
     *
     * @param targetX 目标 X（米）
     *
     * @param targetZ 目标 Z（米）
     *
     * @param featureCode 目标要素编码（落库用，可空）
     *
     * @param reason 原因（{@code plan}/{@code decision}/{@code physio}/{@code home}/{@code sandbox}）
     *
     * @param gameSecond 当前游戏秒
     *
     * @return 路径视图；无法规划时 {@code null}
     */
    MapPathView startMove(long projectId, String npcRef, double targetX, double targetZ,
                          String featureCode, String reason, long gameSecond);

    /**
     * 推进权威路径（到达判定 + 坐标行回写）。
     *
     * @param projectId 项目 ID
     *
     * @param gameSecond 当前游戏秒
     */
    void tick(long projectId, long gameSecond);

    /**
     * 当前在途路径。
     *
     * @param projectId 项目 ID
     *
     * @param npcRef 角色引用
     *
     * @return 路径；不在途时 empty
     */
    Optional<MapPathView> currentPath(long projectId, String npcRef);

    /**
     * 建立意图驻留窗口（到站后 {@code dwellGameMinutes} 内日程不抢人）。
     *
     * @param projectId 项目 ID
     *
     * @param npcRef 角色引用
     *
     * @param untilGameSecond 驻留截止游戏秒
     *
     * @param featureCode 目标要素编码
     *
     * @param action 行动原话（诊断用）
     *
     * @param npcType 角色类型（{@code special} 才生效）
     */
    void hold(long projectId, String npcRef, long untilGameSecond, String featureCode,
              String action, String npcType);

    /**
     * 驻留窗口时长（游戏分钟）。
     *
     * @return 分钟数
     */
    long intentDwellGameMinutes();

    /**
     * 角色在该时刻的日程活动码（{@code spc.npc_routine.activity}：sleep / work / meal / chores …）。
     *
     * <p><b>为什么放在移动契约里</b>：日程表（{@code actor_npc_routine}）与权威移动同属 mapnav——
     * 「他现在该在哪、该做什么」是同一份日程的两面。消费方（自主决策）只需要一个活动码，
     * 用来判断「这个人此刻正在睡觉」；它不该为了这一个事实自己再读一遍日程表，否则
     * 「几点睡」就有了第二个判定入口。</p>
     *
     * <p>没有日程/没有该角色/该时刻不落在任何段 → {@code Optional.empty()}（不构成约束）。</p>
     *
     * @param projectId 项目 ID
     *
     * @param npcRef 角色引用（{@code npc:{id}}）
     *
     * @param gameSecond 世界游戏秒
     *
     * @return 活动码；无日程时 empty
     */
    Optional<String> scheduledActivityAt(long projectId, String npcRef, long gameSecond);
}
