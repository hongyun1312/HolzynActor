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

package com.holzyn.actor.shared.dto.world;

/**
 * 地点区域几何回填项（P45 的写侧扩展）。
 *
 * <p><b>谁组装</b>：{@code map} 插件（地图生成落库时把 S4 求出的区域圆盘写回地点表）。
 * <b>谁消费</b>：{@code world} 插件（{@code actor_world_location} 的唯一写入口）。</p>
 *
 * <p><b>为什么 map 不自己写这四列</b>：{@code center_x/center_z/radius/region_desc} 在
 * {@code actor_world_location} 表里——那张表的写入口只有一个（§8.1.4 单一写入口）。地图管线需要的是
 * 「把这几个数写进去」这个动作，不是「可以改这张表」。所以契约传的是<b>一次回填的载荷</b>，
 * 不是实体：world 收到后自己加载行、写列、提交。</p>
 *
 * <p><b>为什么四列可以全空</b>：区域圆盘是地图生成的产物，某次生成可能只给中心不给半径
 * （旧版 layout 没有 radius）。{@code null} 语义是「这一列本次不改」，不是「清空」——
 * 清空会让一张好图因为少算一个半径而丢掉区域描述。</p>
 *
 * @param locationId 地点 ID（非空；world 侧按 ID 定位行）
 *
 * @param centerX 区域中心 X（可空=不改）
 *
 * @param centerZ 区域中心 Z（可空=不改）
 *
 * @param radius 区域半径（格=米，可空=不改）
 *
 * @param regionDesc 区域口语描述（可空=不改）
 */
public record RegionGeometry(
        Long locationId,
        Double centerX,
        Double centerZ,
        Double radius,
        String regionDesc
) {
}
