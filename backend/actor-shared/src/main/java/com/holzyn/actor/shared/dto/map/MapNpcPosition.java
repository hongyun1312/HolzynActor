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
 * 角色在地图域的坐标（P55 的读投影 + 写请求）。
 *
 * <p><b>谁提供</b>：map（{@code actor_npc_position}，唯一写入口 {@code NpcPositionService}）。
 * <b>谁消费</b>：world（对话位置同步把参与者对齐到会话地点中心）。</p>
 *
 * <p><b>坐标口径</b>：地图域<b>米</b>（与 {@code actor_world_location.center_x/center_z}、
 * {@code actor_map_feature.pos_x/pos_z} 同单位）。这与 P11 {@code MapQueryPort} 的<b>沙盘格</b>
 * 不是一套坐标：沙盘格是 {@code actor_sandbox_state} 的渲染单位（1 格 = 0.2 米），换算要过
 * {@code MapCoordinateSystem}。两套单位分属两个契约，正是为了避免「差半米找不到人」。</p>
 *
 * <p><b>为什么读写共用一张 record</b>：{@code upsert} 的入参与 {@code find} 的返回本来就是同一行
 * 的字段（地图/坐标/朝向/室内/活动/要素/状态/时刻）。拆成 {@code *Write} 会多一份要同步的形状，
 * 且调用方「读旧值 → 改坐标 → 写回」时反而要多做一次字段搬运。</p>
 *
 * <p><b>{@code characterName} 的写语义</b>：{@code null}/空串表示「沿用旧值」——与
 * {@code NpcPositionService.upsert} 的既定口径一致（解析不到名字不该把已有名字擦掉）。</p>
 *
 * @param projectId 项目 ID
 *
 * @param mapId 地图 ID（{@code null}=沿用旧值/未定）
 *
 * @param characterRef 角色引用（{@code npc:{id}}）
 *
 * @param characterName 角色名（读：行上的名字；写：{@code null}=沿用旧值）
 *
 * @param x X（米）
 *
 * @param z Z（米）
 *
 * @param heading 朝向（度）
 *
 * @param indoor 是否室内
 *
 * @param activity 活动描述
 *
 * @param featureCode 所在要素 code
 *
 * @param status 移动状态（{@code static}/{@code walking}/{@code working}）
 *
 * @param gameSecond 对应游戏秒
 */
public record MapNpcPosition(
        long projectId,
        Long mapId,
        String characterRef,
        String characterName,
        double x,
        double z,
        double heading,
        boolean indoor,
        String activity,
        String featureCode,
        String status,
        long gameSecond
) {
}
