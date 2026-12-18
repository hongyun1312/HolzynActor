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

import com.holzyn.actor.shared.dto.map.MapHome;
import com.holzyn.actor.shared.dto.map.MapPosition;
import com.holzyn.actor.shared.dto.map.SandboxStateView;

import java.util.List;
import java.util.Optional;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 地图/沙盘查询契约（设计文档 §5.1 P11）。
 *
 * <p><b>谁提供</b>：{@code map} 插件（<b></b>）。<b>谁消费</b>：world（16 条边）/ unity / agent。</p>
 *
 * <p><b>为什么是「查询」而不是「地图服务」</b>：地图有三件事——生成（{@code MapPlacer}，6,732 行）、
 * 持久化（{@code MapPersistService}，单一写入口）、查询（本契约）。跨模块只允许第三件；
 * 生成与落库都是 map 模块内部事务。把所有能力塞进一个端口，等于把 6,732 行的门面重新暴露一次。</p>
 *
 * <p><b>坐标口径</b>：一律<b>沙盘格</b>（与 {@code actor_sandbox_state.pos_x/pos_z} 同单位，
 * 现状注释：30 格 = 6 米，即 1 格 = 0.2 米）。契约层不引入第二套单位——一旦这里改成米，
 * 每个调用点都要乘 5，四舍五入误差会直接变成「差半米找不到人」。</p>
 *
 * <p><b>可选值语义</b>：查不到（世界没有该角色、没有该住所、坐标不落在任何区域内）返回
 * {@code Optional.empty()}，不是异常——「没有」是世界的一种正常状态；只有读取失败（数据源不可用）
 * 才抛 {@link IllegalStateException}。禁止用工号/哨兵值（{@code -1}、{@code "未知"}）表示缺失。</p>
 */
@FrozenApi(since = "1.2.0", owner = "map", status = FrozenApi.Status.DRAFT,
        note = "B6 前置；本契约只读，写入口（MapPersistService）不进端口")
public interface MapQueryPort {

    /**
     * 某角色在沙盘中的位置。
     *
     * @param projectId 项目 ID
     * @param characterRef 角色引用
     *
     * @return 位置；该角色尚未落到沙盘时 empty
     */
    Optional<MapPosition> positionOf(long projectId, String characterRef);

    /**
     * 沙盘上所有角色的位置（unity 下行、world 感知批量读用）。
     *
     * <p>按 {@code actor_sandbox_state.id} 升序返回，保证同一状态下两次调用的顺序一致
     * （前端 diff 与事件比对都依赖稳定顺序）。</p>
     *
     * @param projectId 项目 ID
     *
     * @return 位置列表（可能为空，永不 {@code null}）
     */
    List<MapPosition> positionsOf(long projectId);

    /**
     * 某角色的住所。
     *
     * @param projectId 项目 ID
     * @param characterRef 角色引用
     *
     * @return 住所；该角色没有登记住所时 empty
     */
    Optional<MapHome> homeOf(long projectId, String characterRef);

    /**
     * 以沙盘坐标为中心、给定格半径内的角色（按距离近→远）。
     *
     * @param projectId 项目 ID
     * @param x 中心 X（沙盘格）
     * @param z 中心 Z（沙盘格）
     * @param radiusGrids 半径（格）；{@code <= 0} 时由提供方取默认 30 格
     * @param excludeRef 需要排除的角色引用（通常是「自己」），可为 {@code null}
     *
     * @return 角色引用列表（近→远；无命中为空列表）
     */
    List<String> characterRefsNear(long projectId, double x, double z, double radiusGrids, String excludeRef);

    /**
     * 某沙盘坐标所在地点（区域/聚落）的名称。
     *
     * @param projectId 项目 ID
     * @param x 坐标 X（沙盘格）
     * @param z 坐标 Z（沙盘格）
     *
     * @return 地点名；不落在任何已登记地点内时 empty
     */
    Optional<String> regionNameAt(long projectId, double x, double z);

    /**
 * 沙盘状态行的一列投影（补：跨模块只需要「在哪个场景、站在哪、从什么时候开始」）。
     *
     * <p><b>为什么不复用 {@code SandboxQueryPort.npcPositionsOf}</b>：那个方法给的是「渲染用的
     * 坐标」（{@code SandboxNpcPosition}），本方法给的是「状态行的时刻与场景」——两个消费方
     * （agent 的持续时长注入读 {@code gameSecond}、npc 的场景人数门控读 {@code sceneId}）
     * 读的都不是坐标。合并会让其中一个多拿一堆用不到的列。</p>
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 角色引用
     *
     * @return 状态投影；该角色尚未建沙盘行时 empty
     */
    Optional<SandboxStateView> sandboxStateOf(long projectId, String characterRef);

    /**
     * 项目全部沙盘状态行的投影（按行 ID 升序）。
     *
     * @param projectId 项目 ID
     *
     * @return 状态投影列表（无行时为空列表，永不 {@code null}）
     */
    List<SandboxStateView> sandboxStatesOf(long projectId);
}
