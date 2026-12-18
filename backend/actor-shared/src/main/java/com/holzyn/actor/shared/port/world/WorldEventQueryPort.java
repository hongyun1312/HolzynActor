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

import com.holzyn.actor.shared.dto.world.WorldEventQuery;
import com.holzyn.actor.shared.dto.world.WorldEventView;

import com.holzyn.actor.shared.port.project.ProjectPort;
import java.util.List;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 世界事件只读查询契约（剩余次批；P08 的读侧补齐）。
 *
 * <p><b>谁提供</b>：{@code world} 插件（{@code actor_event} 表）。<b>谁消费</b>：agent（感知的
 * 「可见近期事件」、即时决策的刺激来源、调试事件流、成长侧的最近事件扫描）、growth（注意力与
 * 脑档位的事件回看）、ops（全局搜索与调试概览）、world 自身的因果树与时间线。</p>
 *
 * <p><b>为什么与 {@link WorldEventPublishPort} 分开</b>：写入口只能有一个（§8.1.4 单一写入口），
 * 读口可以有多个消费者。合并会让「谁有权写事件」与「谁有权读事件」变成同一个审批，
 * 而读侧的真实消费者有九个。这也和 {@link EventLogPort} 的分工一致：那个端口是<b>记忆视角</b>
 * 的「某人最近参与了什么」，本端口是<b>世界视角</b>的「按条件查事件」——两者的过滤语义不同，
 * 前者按角色 ref 折叠、后者保留完整过滤面。</p>
 *
 * <p><b>为什么返回视图列表而不是实体</b>：见 {@link WorldEventView} 类注释。事件是<b>只读历史</b>，
 * 没有任何消费者需要改它；把实体交出去只会让某个消费者在别的事务里 flush 出一行脏数据。</p>
 *
 * <p><b>事务语义</b>：只读、不开事务（§5.4 T2）。实现可在调用方事务内执行，也可自行短读。</p>
 */
@FrozenApi(since = "1.2.0", owner = "world", status = FrozenApi.Status.DRAFT,
        note = "P08 读侧；与写侧的 WorldEventPublishPort 分离，消费者含 agent/growth/ops/world 自身")
public interface WorldEventQueryPort {

    /**
     * 按条件查询项目事件（id 倒序，{@code limit} 截断）。
     *
     * @param projectId 项目 ID
     *
     * @param query 查询条件（{@code null}=最近 100 条）
     *
     * @return 事件视图列表（可能为空，永不 {@code null}）
     */
    List<WorldEventView> query(long projectId, WorldEventQuery query);

    /**
     * 跨项目查询最近事件（id 倒序）。
     *
     * <p><b>为什么需要一条不带 projectId 的读法</b>：调试事件流（{@code /api/debug/events/stream}）
     * 是<b>全局观测面</b>——它不按项目过滤，新连接要立刻看到「整个库最近发生了什么」。
     * 让调用方遍历 {@code ProjectPort.allProjectIds()} 再逐个查，既是 N 次查询，也会在
     * 「项目被删、事件还在」时漏行。本方法是唯一合法的跨项目读口，消费方仅限 ops 的调试面。</p>
     *
     * @param limit 条数上限（≤0 由实现取默认值）
     *
     * @return 事件视图列表（可能为空，永不 {@code null}）
     */
    List<WorldEventView> recentAcrossProjects(int limit);

    /**
     * 按幂等键查一条事件（{@code project_id + source_key} 唯一）。
     *
     * <p><b>谁用</b>：行动决策在发布事件后按 {@code plan:{planId}} 回查事件 ID 并回填到计划上——
     * 幂等键就是「这条计划的事件」的唯一标识，按 ID 查不到（发布开关关闭时事件压根没写）。</p>
     *
     * @param projectId 项目 ID
     *
     * @param sourceKey 幂等键
     *
     * @return 事件视图；不存在返回 {@code null}
     */
    WorldEventView bySourceKey(long projectId, String sourceKey);

    /**
     * 某角色参与的事件（按 id 倒序）。
     *
     * <p><b>与 {@link EventLogPort#recentEventsOf} 的分工</b>：那个端口是记忆视角的「最近参与」，
     * 只给条数与摘要；本方法给完整视图且不截断语义——关系动态要按 {@code game_hour} 回看
     * 「上次互动」，成长侧要按重要度筛表观遗传窗口，两者都需要原始字段。</p>
     *
     * @param projectId 项目 ID
     *
     * @param characterId 角色 ID（落 {@code character_id} 兼容列）
     *
     * @param characterRef 角色 ref（{@code special:{id}} / {@code crowd:{id}}，落 {@code character_ids}）
     *
     * @return 事件视图列表（可能为空，永不 {@code null}）
     */
    List<WorldEventView> byCharacterRef(long projectId, long characterId, String characterRef);

    /**
     * 某角色参与的事件条数。
     *
     * <p><b>谁用</b>：MUSE 策略切换的「经历丰富度」——事件条数与情景记忆条数一起决定
     * 该角色该不该换思考档位。只要计数，不要行。</p>
     *
     * @param projectId 项目 ID
     *
     * @param characterId 角色 ID
     *
     * @param characterRef 角色 ref
     *
     * @return 条数（≥0）
     */
    long countByCharacterRef(long projectId, long characterId, String characterRef);

    /**
     * 关键词搜索事件（标题 / 正文 / 地点名）。
     *
     * @param projectId 项目 ID
     *
     * @param keyword 关键词（非空；空白由实现返回空列表）
     *
     * @param limit 条数上限（≤0 由实现取默认值）
     *
     * @return 事件视图列表（可能为空，永不 {@code null}）
     */
    List<WorldEventView> search(long projectId, String keyword, int limit);
}
