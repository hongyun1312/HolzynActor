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

package com.holzyn.actor.shared.dto;

/**
 * 陪伴角色在世界内的影子快照。
 *
 * <p><b>她不是 NPC</b>：这条记录只是一副「跟着你走」的身体——有位置、能被看见、能被说话，
 * 不进角色表、不占 NPC 名额、不参与人口与谱系、不产生角色生命周期事件。把她做成 NPC，
 * 所有按角色统计的地方都会多出一个人，而那些数字是全仓共用的口径。</p>
 *
 * <p><b>位置是地点名而不是坐标</b>：世界里有米制与格制两套坐标，地点名是所有口径（感知、事件、
 * 对话、地图）唯一共用的键。坐标只用于在地图上画那个点，由提供方换算；调用方拿坐标去比距离，
 * 就会重新引入「多少米算在身边」的第二份常量。</p>
 *
 * @param projectId 项目 ID
 *
 * @param companionId 陪伴角色 ID（目录库的主档 ID，跨世界唯一）
 *
 * @param displayName 在世界里显示的名字（她的主档名字快照；改主档不影响已入场的那副身体）
 *
 * @param locationKey 当前所在地点键（可空：世界还没有任何地点时她也在场，只是没有方位）
 *
 * @param x 当前坐标 X（米制；地点还没有坐标时为 0）
 *
 * @param y 当前坐标 Y（米制；地点还没有坐标时为 0）
 *
 * @param followAvatar 是否跟着玩家化身移动（关掉就是「她留在原地」）
 *
 * @param visible 是否对 NPC 可见（关掉＝隐性跟随：位置照走，但不进感知与对话上下文）
 *
 * @param enteredAtEpochMilli 本次进入的时刻（Unix 毫秒）
 *
 * @param gameSecond 最近一次变更的游戏秒（世界唯一时间轴；0=世界时钟还没起来）
 */
public record CompanionPresenceView(
        long projectId,
        long companionId,
        String displayName,
        String locationKey,
        double x,
        double y,
        boolean followAvatar,
        boolean visible,
        long enteredAtEpochMilli,
        long gameSecond
) {
}
