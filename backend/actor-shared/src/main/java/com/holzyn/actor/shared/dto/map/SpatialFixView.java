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
 * 角色坐标的统一读口径（P70 的只读投影）。
 *
 * <p><b>谁提供</b>：{@code map} 插件（{@code NpcSpatialView.resolve}）。<b>谁消费</b>：agent 的感知
 * （空间段）、npc 的空间判定、ops 的空间审计。</p>
 *
 * <p><b>为什么带 {@code source}</b>：权威行（{@code actor_npc_position}，米制 0..1024）与沙盘行
 * （{@code actor_sandbox_state}，格制 0..500）<b>不是同一个坐标系</b>。调用方必须知道这个坐标来自哪一侧，
 * 否则会拿米制坐标去反查沙盘区域，算到错的地方（历史事故：「差半米找不到人」）。
 * 把来源做成契约字段，比让每个调用方自己猜「这行是权威还是沙盘」少一次错法。</p>
 *
 * <p><b>为什么没有 projectId</b>：所有查询入口都按项目过滤，拿到视图的调用方必已知道项目。</p>
 *
 * @param npcRef 角色引用
 *
 * @param npcName 角色名（可空）
 *
 * @param x 坐标 X（单位随 {@code source}）
 *
 * @param z 坐标 Z（单位随 {@code source}）
 *
 * @param heading 朝向（度）
 *
 * @param featureCode 所在要素编码（可空）
 *
 * @param gameSecond 该坐标生效的游戏秒
 *
 * @param lastChangedGameSecond 最后一次变化的游戏秒
 *
 * @param status 坐标行状态（{@code static}/{@code walking}…）
 *
 * @param activity 当前活动文本（可空）
 *
 * @param indoor 是否室内
 *
 * @param source 来源（{@link #SOURCE_AUTHORITY} / {@link #SOURCE_SANDBOX}）
 */
public record SpatialFixView(
        String npcRef,
        String npcName,
        double x,
        double z,
        double heading,
        String featureCode,
        long gameSecond,
        long lastChangedGameSecond,
        String status,
        String activity,
        boolean indoor,
        String source
) {

    /** 来源：权威坐标行（米制）。 */
    public static final String SOURCE_AUTHORITY = "authority";

    /** 来源：沙盘状态行（格制）。 */
    public static final String SOURCE_SANDBOX = "sandbox";

    /**
     * 是否来自权威坐标行。
     *
     * @return true=权威侧
     */
    public boolean authority() {
        return SOURCE_AUTHORITY.equals(source);
    }
}
