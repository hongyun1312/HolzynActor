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

package com.holzyn.actor.shared.port;

import com.holzyn.actor.shared.dto.FamilyGenesisView;
import com.holzyn.actor.shared.dto.LineageEdgeView;

import java.util.List;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 谱系边读面（P96；）。
 *
 * <p><b>谁提供</b>：growth（{@code actor_growth_lineage} 的唯一写者）。<b>谁消费</b>：npc 的关系拓扑
 * （家族维：亲子与婚姻边求连通分量，再按姓氏给「某某一族」）。</p>
 *
 * <p><b>为什么只给「项目内全部边」</b>：家族维要的是连通分量，任何按角色过滤的查询都拿不到
 * 分量（A-B、B-C 两条边，只查 A 会漏掉 C）。提供方按项目一次取全，消费方自己并查集——
 * 这正是「过滤规则属于消费方」的既有裁定。</p>
 */
@FrozenApi(since = "1.2.0", owner = "growth", status = FrozenApi.Status.DRAFT,
        note = "P96；B7 为 npc 的关系拓扑收口，替代直接注入 ActorGrowthLineageRepository")
public interface GrowthLineagePort {

    /**
     * 项目内全部谱系边（按主键升序）。
     *
     * @param projectId 项目 ID
     *
     * @return 谱系边列表（无数据返回空列表，永不 {@code null}）
     */
    List<LineageEdgeView> edgesOfProject(long projectId);

    /**
     * 家族与基因建档（幂等； 补：世界初始化流程的第 ⑤ 步）。
     *
     * <p><b>为什么挂在谱系契约上</b>：建档做的四件事（补性别/年龄/阶段、按姓氏聚类、
     * 落婚姻与亲子边、建基因档案）写的是同一批表——{@code actor_growth_lineage} 与
     * {@code actor_growth_genome}，正是本契约的主人。单开一个「初始化契约」会让
     * 同一批表有两个出口。</p>
     *
     * <p><b>为什么收 {@code userId} 且允许为 {@code null}</b>：建档里有一段 AI 精修
     * （档案补齐），启动路径没有登录态。传 {@code null} 表示「不调模型、只走程序化」，
     * 与 {@code FamilyBackfillRunner} 的启动口径一致。</p>
     *
     * <p><b>为什么不开事务</b>：本方法内部有 AI 调用，必须由提供方自己保证「AI 在事务外」
     * （§8.1 不变量 1）。</p>
     *
     * @param userId 操作用户 ID（可空：启动/后台路径不调 AI）
     *
     * @param projectId 项目 ID
     *
     * @param gameSecond 当前游戏秒（可空：提供方按世界时钟取）
     *
     * @return 建档计数；服务未装配或无角色时返回 {@link FamilyGenesisView#EMPTY}
     */
    FamilyGenesisView ensureFamily(Long userId, long projectId, Long gameSecond);
}
