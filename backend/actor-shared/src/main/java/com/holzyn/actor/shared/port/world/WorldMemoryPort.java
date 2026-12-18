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

package com.holzyn.actor.shared.port.world;

import com.holzyn.actor.shared.dto.world.WorldMemoryRouteCandidate;

import java.util.List;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 世界记忆契约（{@code WorldMemoryService} 的只读段 + 一次巩固写）。
 *
 * <p><b>为什么段渲染（segment）也进契约</b>：记忆注入要的是「世界近闻」「世界动态」两段<b>已排版</b>
 * 的文本，而不是实体列表。让调用方自己拿实体再排版，等于把世界记忆的排版规则复制到记忆模块——
 * 那两段话的措辞与裁剪口径属于 world 域（它知道哪些事算「近闻」）。</p>
 *
 * <p><b>为什么 {@code consolidateWorldMemory} 在同一个端口</b>：它是同一批世界记忆数据的唯一写入口
 * （AGENTS §8.1.4 单一写入口）。读与写分开成两个端口会让「谁负责写」在装配里看起来像两件事，
 * 而实际上必须是同一个实现。</p>
 */
@FrozenApi(since = "1.2.0", owner = "world", status = FrozenApi.Status.DRAFT,
        note = "R3-B2b；世界记忆段渲染 + 巩固写入口")
public interface WorldMemoryPort {

    /**
     * 「世界近闻」段（编年史节选）。
     *
     * @param projectId 项目 ID
     *
     * @param budgetTokens token 预算（{@code <=0} 表示不限）
     *
     * @return 段文本；无内容返回空串（永不 {@code null}）
     */
    String recentChronicleSegment(long projectId, int budgetTokens);

    /**
     * 「世界动态」段（实体状态，按角色所在地/关系网过滤）。
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 角色引用
     *
     * @param budgetTokens token 预算（{@code <=0} 表示不限）
     *
     * @return 段文本；无内容返回空串（永不 {@code null}）
     */
    String entityDynamicsSegment(long projectId, String characterRef, int budgetTokens);

    /**
     * 世界记忆巩固（把当日世界事实沉淀进世界记忆）。
     *
     * @param projectId 项目 ID
     *
     * @param gameDay 当前游戏日
     *
     * @param gameSecond 当前游戏秒
     */
    void consolidateWorldMemory(long projectId, long gameDay, long gameSecond);

    /**
     * 写一条「世界诞生」编年史（{@code source=worldgen}，不进角色感知）。
     *
     * <p><b>为什么并入本端口而不是新开一个写端口</b>：它是同一张世界记忆表的写入，且语义与
     * {@link #consolidateWorldMemory} 同源（「世界层面的事实沉淀」）。分开两个端口会让
     * 「谁在写世界记忆」变成两个实现。</p>
     *
     * <p><b>幂等语义</b>：同一项目已存在 {@code source=worldgen} 的编年史时<b>不重复写</b>，
     * 返回 {@code false}。这条幂等由提供方保证——世界可能被重复「完整生成」（重跑流水线），
     * 编年史里出现两条「世界诞生」就是明显的数据错误。</p>
     *
     * @param projectId 项目 ID
     *
     * @param title 标题（如「世界「星陨」诞生」）
     *
     * @param content 正文
     *
     * @return true=本次确实写入；false=已存在（幂等跳过）或参数非法
     */
    boolean recordWorldGenChronicle(long projectId, String title, String content);

    /**
     * 双通道路由：记忆抽取结果里 {@code target=world/both} 的条目 → 世界记忆
     * （事件类进编年史、状态类进实体状态表）。
     *
     * <p><b>为什么路由判定必须留在提供方</b>：什么算「事件」、什么算「状态」、
     * 多重要才值得进编年史，都是世界记忆域的排版口径。让记忆模块自己判，就会出现
     * 两套「什么该进世界记忆」的标准——这正是双通道设计要避免的分叉。</p>
     *
     * <p><b>为什么入参用 {@link WorldMemoryRouteCandidate} 而不是世界的
     * {@code RouteCandidate}</b>：后者是 world 内部模型的嵌套类型，跨模块引用它等于把实现
 * 细节写进调用方的 import 表（的清理目标）。两者字段一一对应，适配器逐条搬运。</p>
     *
     * <p><b>为什么是 {@code void}</b>：路由失败由提供方自己记 warn（写世界记忆是旁路增强，
     * 不该让一次抽取的整体结果因路由失败而丢弃）。调用方也不需要知道路由了几条。</p>
     *
     * <p><b>事务边界</b>：实现<b>不开事务</b>（§5.4 T2）；写入落在调用方事务里。</p>
     *
     * @param userId 用户 ID
     *
     * @param projectId 项目 ID
     *
     * @param gameDay 当前游戏日（可空：由实现按世界时钟取）
     *
     * @param candidates 候选条目（空列表时实现应零成本返回）
     */
    void routeFromExtraction(Long userId, Long projectId, Long gameDay,
                             List<WorldMemoryRouteCandidate> candidates);
}
