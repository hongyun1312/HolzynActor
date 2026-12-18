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

import com.holzyn.actor.shared.dto.world.WorldFactCommand;
import com.holzyn.actor.shared.dto.world.WorldFactKnowledgeView;
import com.holzyn.actor.shared.dto.world.WorldFactView;

import java.util.List;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 世界事实读写契约（设计文档 §5.1 P09； 剩余次批落地）。
 *
 * <p><b>谁提供</b>：{@code world} 插件（{@code actor_world_fact} 的唯一写入口 + 读投影）。
 * <b>谁消费</b>：item（库存/设施事实）、craft（设施占用、制作产物）、equip（装备事实）、
 * market（货架事实）、agent（居民主动性契约/传闻）、ops（调试搜索）。</p>
 *
 * <p><b>为什么读写合在一个端口</b>：事实的写与读共享同一套语义（{@code fact_key} 唯一、
 * {@code status} 状态机、{@code version} 递增、幂等键）。拆成两个端口会让「写过的东西怎么读」
 * 变成两份实现约定；而事实不是事件那种「一次写、多方读」的高频流，读写同侧的收益大于拆分。</p>
 *
 * <p><b>为什么 {@code upsert}/{@code expire} 不返回结果</b>：实测 7 个调用点全部忽略返回值
 * （写失败各自 try/catch 降级）。返回一个没人读的视图只会让契约看起来像「能拿到写后状态」，
 * 而真正的读要走 {@link #byKey}，两处口径立刻分叉。</p>
 *
 * <p><b>事务边界</b>：写方法<b>不开事务</b>（§5.4 T2），落在调用方事务里——事实是业务动作的
 * 副作用，必须与动作同生共死（制作完工回滚了、设施占用事实却留着，就是幽灵占用）。</p>
 */
@FrozenApi(since = "1.2.0", owner = "world", status = FrozenApi.Status.DRAFT,
        note = "P09；actor_world_fact 的唯一写入口 + 读投影，authority 用字符串避免契约携带世界枚举")
public interface WorldFactPort {

    /**
     * 按稳定键取事实（同项目内唯一）。
     *
     * @param projectId 项目 ID
     *
     * @param factKey 稳定键
     *
     * @return 事实视图；不存在时 {@code null}
     */
    WorldFactView byKey(long projectId, String factKey);

    /**
     * 按 ID 取事实。
     *
     * @param factId 事实 ID
     *
     * @return 事实视图；不存在时 {@code null}
     */
    WorldFactView byId(long factId);

    /**
     * 按类型与状态取事实（按 ID 倒序）。
     *
     * @param projectId 项目 ID
     *
     * @param factType 事实类型
     *
     * @param status 状态（{@code active} / {@code expired} / {@code void}；空=不限）
     *
     * @param limit 最多返回条数（{@code <=0} 按 100 处理）
     *
     * @return 事实视图列表（无数据为空列表）
     */
    List<WorldFactView> byType(long projectId, String factType, String status, int limit);

    /**
     * 写入或更新一条事实（幂等键非空时同键只写一次）。
     *
     * @param command 事实内容
     */
    void upsert(WorldFactCommand command);

    /**
     * 让事实失效（{@code status=expired}，保留因果链）。
     *
     * @param command 事实内容（定位用 {@code projectId + factKey}）
     *
     * @param reason 失效原因（审计与日志用）
     */
    void expire(WorldFactCommand command, String reason);

    /**
     * 某角色是否知悉某事实。
     *
     * @param projectId 项目 ID
     *
     * @param factKey 稳定键
     *
     * @param ref 角色 ref
     *
     * @return true=知悉
     */
    boolean knows(long projectId, String factKey, String ref);

    /**
     * 某角色的事实知悉记录（按知悉时间倒序）。
     *
     * @param projectId 项目 ID
     *
     * @param knowerRef 知悉者 ref
     *
     * @param limit 最多返回条数（{@code <=0} 按 100 处理）
     *
     * @return 知悉记录列表（无数据为空列表）
     */
    List<WorldFactKnowledgeView> knowledgeOf(long projectId, String knowerRef, int limit);

    /**
     * 面向提示词的事实摘要（某角色可知的事实，最多若干行）。
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 角色 ref
     *
     * @param gameSecond 当前游戏秒
     *
     * @param maxLines 最多行数
     *
     * @return 摘要文本（无事实时返回空串）
     */
    String digestForPrompt(long projectId, String characterRef, long gameSecond, int maxLines);

    /**
     * 事实层的状态版本（某时刻的事实状态指纹，用于感知去重缓存）。
     *
     * @param projectId 项目 ID
     *
     * @param gameSecond 当前游戏秒
     *
     * @return 版本串（永不 {@code null}）
     */
    String stateVersion(long projectId, long gameSecond);

    /**
     * 每游戏小时的事实巡检（到期置 expired + 调用腐坏钩子）。
     *
     * @param projectId 项目 ID
     *
     * @param gameSecond 当前游戏秒（整点）
     */
    void sweepHourly(long projectId, long gameSecond);

    /**
     * 该角色是否有一条「待处理」的世界事实（临近到期）。
     *
     * <p><b>谁用</b>：agent 的脑策略让路判定——存在待处理事实时把本轮决策交给 AI 深思，
     * 而不是走空间/发展等快捷策略。判定口径（什么算「可行动」、窗口多长）属于世界事实域，
     * 调用方只需要一个布尔值。</p>
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 角色引用（{@code npc:{id}} / {@code char:{id}} 口径）
     *
     * @param gameSecond 基准游戏秒（{@code null}=由实现按世界时钟取）
     *
     * @return true=存在待处理事实
     */
    boolean hasActionableFact(long projectId, String characterRef, Long gameSecond);

    /**
     * 该角色最近一条「待处理」事实（用于决策情境的【待处理事实】段）。
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 角色引用（{@code npc:{id}} / {@code char:{id}} 口径）
     *
     * @param gameSecond 基准游戏秒（{@code null}=由实现按世界时钟取）
     *
     * @return 事实视图；无待处理事实时 {@code null}
     */
    WorldFactView nearestDueFact(long projectId, String characterRef, Long gameSecond);
}
