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
 * 地图要素覆盖范围（P55 的只读投影）。
 *
 * <p><b>谁提供</b>：map（{@code actor_map_feature}，随 {@code actor_world_map} 的 layout 落库）。
 * <b>谁消费</b>：world（地点表中心坐标回填：同名要素的位置 + 尺寸即该地点的圆心与半径）。</p>
 *
 * <p><b>为什么给「名字 + 位置 + 尺寸」而不是整个要素</b>：地图要素行有 30+ 列（材质/高度/道路/
 * 朝向/层级/生成批次……），回填只需要四个几何量。把整行投影出去，等于把地图生成的中间产物变成
 * 跨模块契约——加一列就要改契约。尺寸给 {@code sizeW}/{@code sizeD} 而不是半径，
 * 是因为「半径怎么算」（外接圆？对角？+8 米余量？）是消费方的展示策略，不该由地图层预定。</p>
 *
 * <p><b>坐标口径</b>：地图域<b>米</b>（与 {@code actor_npc_position}、{@code actor_world_location}
 * 同单位）。沙盘格读走 P11 {@code MapQueryPort}。</p>
 *
 * @param name 要素名（可空；无名要素不参与按名匹配）
 *
 * @param posX 中心 X（米）
 *
 * @param posZ 中心 Z（米）
 *
 * @param sizeW 宽（米；可空=未知）
 *
 * @param sizeD 深（米；可空=未知）
 */
public record MapFeatureFootprint(
        String name,
        double posX,
        double posZ,
        Double sizeW,
        Double sizeD
) {
}
