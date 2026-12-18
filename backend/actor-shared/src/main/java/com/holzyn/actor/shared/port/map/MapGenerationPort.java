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

import com.holzyn.actor.shared.contract.FrozenApi;


/**
 * 地图生成契约（P71）。
 *
 * <p><b>谁提供</b>：{@code map} 插件（{@code WorldMapGenerationService} + {@code MapGenOrchestrator}）。
 * <b>谁消费</b>：project（世界初始化的「生成地图」两步：结构图 + 管线）。</p>
 *
 * <p><b>为什么是「生成」而不是「重建地图」</b>：调用方只有世界初始化，它要的是「按当前设定把地图
 * 生成出来」，不关心内部是 AI 生成的结构图还是程序化管线。{@code generateForInit} 与
 * {@code generate(projectId, seed)} 的差异是「AI 结构图」与「种子确定性管线」，两者是同一条
 * 初始化链上的两个阶段——合成一个方法会把阶段顺序藏进 map，project 就再也无法单独重跑管线。</p>
 *
 * <p><b>为什么 {@code hasMap} 在契约里</b>：初始化是幂等的（重复调用不能重建地图），
 * 判定「这张地图建过没有」只需要一个布尔。让 project 直连 {@code ActorWorldMapRepository}
 * 就是让读方持有 map 的表——那是表所有权要防的事。</p>
 *
 * <p><b>事务边界</b>：生成链路自己管理事务（AI 调用在事务外，§8.1.1），端口实现不开新事务（T2）。</p>
 */
@FrozenApi(since = "1.2.0", owner = "map", status = FrozenApi.Status.DRAFT,
        note = "R3-B6；世界初始化用的地图生成面（结构图 / 管线 / 是否已建）")
public interface MapGenerationPort {

    /**
     * 世界初始化：生成地图结构图（AI，可关）。
     *
     * @param userId 归属用户 ID
     *
     * @param projectId 项目 ID
     *
     * @return 结果摘要（{@code source=skipped} 表示这一步没做，调用方据此提前返回）
     */
    com.holzyn.actor.shared.dto.map.MapGenerateBrief generateForInit(long userId, long projectId);

    /**
     * 跑一遍程序化地图管线（确定性，给定 seed 可复现）。
     *
     * @param projectId 项目 ID
     *
     * @param seed 随机种子（可空=按项目派生）
     *
     * @return 地图行 ID；管线未产出时 {@code null}
     */
    Long generate(long projectId, Long seed);

    /**
     * 项目是否已有地图。
     *
     * @param projectId 项目 ID
     *
     * @return true=已建过
     */
    boolean hasMap(long projectId);
}
