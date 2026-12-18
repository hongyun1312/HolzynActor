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

package com.holzyn.actor.shared.dto.character;

import com.holzyn.actor.shared.dto.item.PlayerItemView;
import java.util.List;

/**
 * 玩家化身在世界内的快照。
 *
 * <p><b>为什么没有「是否在场」字段</b>：本视图只在场时存在——
 * {@link com.holzyn.actor.shared.port.character.PlayerAvatarPort#presentOf(long)} 用
 * {@link java.util.Optional} 表达"不在场"，进入与移动返回的必然是快照。多一个布尔字段，
 * 就会出现"present=false 却带着位置"这种没有语义的组合，调用方还得再判一次。</p>
 *
 * @param projectId 项目 ID
 *
 * @param name 化身在这个世界的名字（NPC 感知到的称呼）
 *
 * @param personaJson 身份设定 JSON（可空；NPC 对"这个人是谁"的第一印象来源）
 *
 * @param locationKey 当前所在地点键（非空；进入世界时已落位）
 *
 * @param x 当前坐标 X（世界地图的米制坐标，由提供方换算）
 *
 * @param y 当前坐标 Y（世界地图的米制坐标，由提供方换算）
 *
 * @param enteredAtEpochMilli 本次进入的时刻（Unix 毫秒；用于界面上"已在这个世界停留…"）
 *
 * @param items 轻量背包（非空；为空列表表示身上没东西）
 */
public record AvatarView(
        long projectId,
        String name,
        String personaJson,
        String locationKey,
        double x,
        double y,
        long enteredAtEpochMilli,
        List<PlayerItemView> items
) {
}
