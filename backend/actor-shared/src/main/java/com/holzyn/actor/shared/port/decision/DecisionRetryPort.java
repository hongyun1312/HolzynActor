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

package com.holzyn.actor.shared.port.decision;

import com.holzyn.actor.shared.contract.FrozenApi;
import com.holzyn.actor.shared.dto.decision.DecisionRetryJobView;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 决策重试作业队列契约（P154；P2a 世界推进端口化）。
 *
 * <p><b>为什么方法收 {@code jobId} 而不是 View</b>：{@code claim/mark*} 只需要定位行；收 View
 * 会让调用方以为可以传任意快照，实际实现仍要回表。{@code claim} 的原子性也只依赖 id。
 * 而 {@link #dueJobs} 必须回 View——世界引擎重跑决策要读原定时刻/角色/用户，不回传就得
 * 在 world 侧再查一次，或把 JPA 实体泄漏出去。</p>
 *
 * <p><b>为什么不暴露实体</b>：{@code ActorDecisionRetry} 带 JPA 注解与状态机列，穿过契约
 * 等于把 agent 的持久化模型钉进 world。视图只保留「重跑所需 + 日志可读」的列。</p>
 *
 * <p><b>事务</b>：实现不加 {@code @Transactional}；事务在提供方领域服务的方法上。适配器只是
 * 外部调用，Spring 代理正常生效。</p>
 *
 * <p><b>时间语义</b>：{@link LocalDateTime} 是墙钟（退避排程用），不是世界时间；保留它而不是
 * 改成 epoch 毫秒，避免与既有退避比较产生时区偏差。</p>
 */
@FrozenApi(since = "1.2.0", owner = "agent", status = FrozenApi.Status.DRAFT,
        note = "P154；决策重试作业队列，实体 ActorDecisionRetry 不出 agent")
public interface DecisionRetryPort {

    /**
     * 决策失败入队（同一决策点去重；容量满/开关关闭返回 false）。
     *
     * @param projectId 项目 ID
     *
     * @param characterId 角色 ID
     *
     * @param characterRef 统一角色引用（{@code npc:{id}}）
     *
     * @param userId 归属用户 ID（可空）
     *
     * @param gameSecond 原定决策时刻（游戏秒）
     *
     * @param reason 失败原因（可空）
     *
     * @return true=已入队（本时段暂无决策，等待补算）；false=未入队（调用方落缺失）
     */
    boolean enqueue(long projectId, long characterId, String characterRef,
                    Long userId, long gameSecond, String reason);

    /**
     * 回收崩溃残留的 RETRYING 作业（回 PENDING 并立即可重试）。
     *
     * @param projectId 项目 ID
     *
     * @param now 当前墙钟时刻
     */
    void reclaimStale(long projectId, LocalDateTime now);

    /**
     * 到点待重试作业（按退避到期升序）。
     *
     * @param projectId 项目 ID
     *
     * @param now 当前墙钟时刻
     *
     * @param limit 单轮上限（≤0=不限）
     *
     * @return 到点作业视图（永不 {@code null}）
     */
    List<DecisionRetryJobView> dueJobs(long projectId, LocalDateTime now, int limit);

    /**
     * 原子认领一个到期作业（PENDING→RETRYING）。
     *
     * @param jobId 作业 ID
     *
     * @param now 认领时刻
     *
     * @return true=认领成功（调用方负责执行与收口）；false=已被认领/已终态/行不存在
     */
    boolean claim(long jobId, LocalDateTime now);

    /**
     * 重试成功收口（作业 → SUCCEEDED）。
     *
     * @param jobId 作业 ID
     */
    void markSucceeded(long jobId);

    /**
     * 重试失败收口：递增尝试次数 → 指数退避重排或放弃。
     *
     * @param jobId 作业 ID
     *
     * @param error 失败原因
     *
     * @param now 当前墙钟时刻
     *
     * @param unlimited true=不限次数（最高档）；false=按次数上限
     *
     * @return true=继续重试；false=已放弃（调用方随后落显式缺失）
     */
    boolean markFailed(long jobId, String error, LocalDateTime now, boolean unlimited);

    /**
     * 主动放弃收口（角色已删除/已故等无需重试的情形）。
     *
     * @param jobId 作业 ID
     *
     * @param reason 放弃原因
     */
    void markAbandoned(long jobId, String reason);
}
