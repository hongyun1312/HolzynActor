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

package com.holzyn.actor.shared.port.worldgen;

import com.holzyn.actor.shared.dto.worldgen.CastProgress;
import com.holzyn.actor.shared.contract.FrozenApi;
import com.holzyn.actor.shared.port.character.CharacterSeedPort;

/**
 * 角色阵容生成端口（P48）。
 *
 * <p><b>谁提供</b>：worldgen 插件（{@code worldgen_character_v1} 的创建 + 查询）。
 * <b>谁消费</b>：project（世界初始化第 3 步「生成角色」：先建任务，再轮询到终态）。</p>
 *
 * <p><b>为什么方向是 project → worldgen</b>：世界初始化是 project 的编排流程，但它需要的
 * 「角色阵容 + 逐角色深度档案」已经是 worldgen 的既有能力。反过来让 worldgen 认识
 * {@code WorldInitStep} 就是把两条独立流水线焊死（初始化有 6 步，角色生成只是其中一步）。</p>
 *
 * <p><b>为什么不复用 {@link CharacterSeedPort}</b>：那条契约是「把已经算好的角色写进库」，
 * 本契约是「让 AI 把角色算出来」。前者是数据写入，后者是长跑任务（分钟级、会产生 AI 费用），
 * 混在一个接口里会让「幂等 save」和「异步任务」共享同一个事务语义——两者恰好相反。</p>
 *
 * <p><b>事务边界</b>：两个方法都<b>不开事务</b>（§5.4 T2）。{@code start} 内部只写任务行并
 * 提交异步执行；{@code progressOf} 是纯读。</p>
 */
@FrozenApi(since = "1.2.0", owner = "worldgen", status = FrozenApi.Status.DRAFT,
        note = "P48；project 侧只建任务与读进度，节点语义留在 worldgen")
public interface WorldGenCastPort {

    /**
     * 创建并异步启动「角色阵容 + 深度档案」生成任务（不指定人数，规模由 AI 按世界观体量决定）。
     *
     * @param projectId 项目 ID
     *
     * @param worldviewOnly true=仅生成本项目已有世界观范围内的角色（初始化路径）；
     *                      false=完整生成（含世界观链路）
     *
     * @return 任务 ID；无可用实现返回 {@code null}
     */
    default Long startCharacterCast(long projectId, boolean worldviewOnly) {
        return startCharacterCast(projectId, worldviewOnly, 0);
    }

    /**
     * 创建并异步启动「角色阵容 + 深度档案」生成任务，并指定核心角色人数。
     *
     * <p>返回值 {@code null} 表示<b>当前没有可用实现</b>（例如插件未装配），调用方应把它当作
     * 「该步跳过」而不是失败——这条语义来自历史行为：世界初始化在缺少世界生成服务时
     * 只记录日志并继续，否则整个向导会卡在一个永远不可能成功的步骤上。</p>
     *
     * <p><b>{@code castCount} 的语义</b>：{@code <= 0} 表示不干预，由 AI 依据世界观体量自行决定；
     * 正数表示本世界的硬性规模要求，提供方会把它作为生成输入传给工作流。</p>
     *
     * @param projectId 项目 ID
     *
     * @param worldviewOnly true=仅生成本项目已有世界观范围内的角色（初始化路径）；
     *                      false=完整生成（含世界观链路）
     *
     * @param castCount 核心角色目标人数（{@code <= 0} 表示由 AI 决定）
     *
     * @return 任务 ID；无可用实现返回 {@code null}
     */
    Long startCharacterCast(long projectId, boolean worldviewOnly, int castCount);

    /**
     * 读取任务进度快照。
     *
     * @param taskId 任务 ID
     *
     * @return 进度快照；任务不存在返回 {@code null}
     */
    CastProgress progressOf(long taskId);
}
