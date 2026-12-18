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

import com.holzyn.actor.shared.dto.map.SandboxNpcPosition;

import java.util.List;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 沙盘场景查询契约（P40）。
 *
 * <p><b>谁提供</b>：{@code map} 插件（{@code WorldSandboxStateService.overview} +
 * {@code ScenePlacementService.list}）。<b>谁消费</b>：unity（{@code /unity/init} 的
 * {@code scenes}/{@code placements}/{@code npcs} 三段）。</p>
 *
 * <p><b>为什么返回 JSON 而不是 {@code *View} record</b>：沙盘侧现有三个 VO
 * （{@code SandboxOverviewVO} / {@code SandboxSceneVO} / {@code SandboxStateVO} /
 * {@code ScenePlacementVO}）合计 <b>60+ 个字段</b>，其中 {@code layout} 是任意 JSON 树、
 * {@code SandboxStateVO} 还含 12 个生理/情绪列。这些字段<b>已经是 Unity 客户端的既有契约</b>
 * （客户端按字段名解析场景与摆放）。逐字段抄成 record 等于制造第二份形状：沙盘加一列，
 * 契约不跟就是静默丢字段；跟了就是每次加列都改冻结面。JSON 透传把「形状的唯一定义」留在
 * 提供方，消费方只做搬运——与 {@link SandboxSsePort} 的裁定同源。</p>
 *
 * <p><b>为什么拆成两个方法</b>：{@code overview} 是「场景 + 状态 + 计数」的一次性快照
 * （前端初始化要一次拿全），{@code placements} 是按场景分页的明细（一个场景可能有几百个摆放）。
 * 合成一个方法会让「只想取摆放」的调用方被迫拉全量状态。</p>
 *
 * <p><b>可选值语义</b>：项目无沙盘场景时 {@code overviewJson} 返回结构完整的空视图
 * （{@code scenes: []}、{@code counts: 0}），不是 {@code null}——「世界还没建沙盘」是正常状态。</p>
 */
@FrozenApi(since = "1.2.0", owner = "map", status = FrozenApi.Status.DRAFT,
        note = "P40；沙盘 VO 有 60+ 字段且是客户端既有 JSON 契约，故以 JSON 载体过契约")
public interface SandboxQueryPort {

    /**
     * 沙盘全量概览（场景列表 + NPC 状态 + 计数 + 摆放计数）。
     *
     * @param projectId 项目 ID
     *
     * @return 概览 JSON（与 {@code GET /sandbox/overview} 的 {@code data} 段同构，永不为 {@code null}）
     */
    String overviewJson(long projectId);

    /**
     * 指定场景的资产摆放列表（含资产名/GLB 路径，供引擎加载）。
     *
     * @param projectId 项目 ID
     *
     * @param sceneId 场景 ID
     *
     * @return 摆放数组 JSON（与 {@code GET /sandbox/scenes/{sceneId}/placements} 的 {@code data} 段同构，
     *         无摆放时为 {@code []}，永不为 {@code null}）
     */
    String placementsJson(long projectId, long sceneId);

    /**
     * 沙盘内各角色的坐标（只取定位所需列）。
     *
     * <p><b>为什么与 {@code overviewJson} 并存</b>：{@code overviewJson} 是「给客户端渲染」的快照
     * （12 个生理/情绪列 + 场景 + 计数），本方法是「给后端算几何」的投影。让消费方从 60+ 字段的
     * JSON 里再解析出两个坐标，等于把「坐标在哪个字段」变成字符串约定。</p>
     *
     * @param projectId 项目 ID
     *
     * @return 坐标列表（按状态行 ID 升序；无状态时为空列表，永不 {@code null}）
     */
    List<SandboxNpcPosition> npcPositionsOf(long projectId);

    /**
     * 首个沙盘场景的边长（{@code sceneSize}）。
     *
     * <p><b>为什么返回 {@code 0} 而不是默认值</b>：「没有场景时用多大」是消费方的推导策略
     * （world 用 500 兜底算派生坐标），不是沙盘的事实。契约给事实，策略留在调用方。</p>
     *
     * @param projectId 项目 ID
     *
     * @return 场景边长；无场景时返回 {@code 0}
     */
    int sceneSizeOf(long projectId);
}
