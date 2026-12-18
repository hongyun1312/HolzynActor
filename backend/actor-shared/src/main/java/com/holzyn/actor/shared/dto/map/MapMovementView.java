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

package com.holzyn.actor.shared.dto.map;

/**
 * 一条在途移动（P69 的只读投影）。
 *
 * <p><b>谁提供</b>：{@code map} 插件（{@code actor_movement}，沙盘格制）。<b>谁消费</b>：agent 的感知
 * （「正走在去某地的路上」）、npc 的状态评估（在途判定）。</p>
 *
 * <p><b>与 {@link MapPathView} 的区别</b>：这个走的是<b>沙盘格</b>（0..500，渲染单位），
 * {@code MapPathView} 走的是<b>地图米</b>（0..1024，权威单位）。两套坐标混用会产出
 * 「方向是 A、出发点是 B」的自相矛盾句，所以两个视图、两个来源，谁也不冒充谁。</p>
 *
 * @param id 移动行 ID
 *
 * @param projectId 项目 ID
 *
 * @param characterRef 角色引用
 *
 * @param fromX 起点 X（格）
 *
 * @param fromZ 起点 Z（格）
 *
 * @param toX 终点 X（格）
 *
 * @param toZ 终点 Z（格）
 *
 * @param fromGameSecond 出发游戏秒
 *
 * @param arriveGameSecond 预计到达游戏秒
 *
 * @param speed 速度（格/游戏秒）
 *
 * @param status 状态（{@code walking}/{@code arrived}/{@code cancelled}）
 *
 * @param reason 发起原因（{@code plan}/{@code decision}/{@code physio}/{@code home}/{@code sandbox}）
 *
 * @param targetLocationId 目标地点 ID（可空）
 *
 * @param targetLocationName 目标地点名（可空）
 */
public record MapMovementView(
        Long id,
        Long projectId,
        String characterRef,
        Double fromX,
        Double fromZ,
        Double toX,
        Double toZ,
        Long fromGameSecond,
        Long arriveGameSecond,
        Double speed,
        String status,
        String reason,
        Long targetLocationId,
        String targetLocationName
) {

    /** 状态：在途。 */
    public static final String STATUS_WALKING = "walking";

    /** 状态：已到达。 */
    public static final String STATUS_ARRIVED = "arrived";

    /** 状态：已取消。 */
    public static final String STATUS_CANCELLED = "cancelled";

    /** 原因：行动计划。 */
    public static final String REASON_PLAN = "plan";

    /** 原因：AI 决策。 */
    public static final String REASON_DECISION = "decision";

    /** 原因：生理需求。 */
    public static final String REASON_PHYSIO = "physio";

    /** 原因：回家。 */
    public static final String REASON_HOME = "home";

    /** 原因：沙盘干预。 */
    public static final String REASON_SANDBOX = "sandbox";

    /**
     * 是否仍在途。
     *
     * @return true=在途
     */
    public boolean walking() {
        return STATUS_WALKING.equals(status);
    }
}
