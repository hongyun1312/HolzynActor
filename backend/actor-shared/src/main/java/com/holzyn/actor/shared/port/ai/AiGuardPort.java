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

package com.holzyn.actor.shared.port.ai;

import com.holzyn.actor.shared.contract.FrozenApi;


/**
 * AI 护栏端口。
 *
 * <p>护栏（空输出/重复输出/超时判定 + 失败计数）住在判定层，网关只负责「问一句」和「记一笔」。
 * 端口刻意保持「判定方法返回 boolean、计数方法无返回值」的原语形状：
 * 把 {@code GuardRailPolicy.FailureKind} 搬进契约会连枚举一起冻结，
 * 而判定层的失败分类还会随模型供应商增加（超时/限流/内容策略/网络），枚举外泄就是每加一种都要改契约。</p>
 *
 * <p>允许实现为「永远 enabled=false」的空实现（未启用护栏时零成本）。</p>
 */
@FrozenApi(since = "1.2.0", owner = "infra-ai", status = FrozenApi.Status.DRAFT)
public interface AiGuardPort {

    /**
     * 护栏是否启用。
     *
     * @return true=需要做空输出/重复输出检查
     */
    boolean enabled();

    /**
     * 输出是否为空/过短。
     *
     * @param scene 场景
     *
     * @param content 模型输出
     *
     * @return true=判为空输出
     */
    boolean isBlankOutput(String scene, String content);

    /**
     * 输出是否与近期窗口内的历史输出重复。
     *
     * @param scene 场景
     *
     * @param traceId 当前 trace（可空）
     *
     * @param content 模型输出
     *
     * @return true=判为重复
     */
    boolean isDuplicate(String scene, String traceId, String content);

    /**
     * 语义复核：输出是否越界（空泛/复读/答非所问/违背任务要求）。
     *
     * <p>复核本身由判定层的决策模型做（{@code guard_semantic} 场景码，默认关）。
     * 返回 {@code false} 涵盖三种情况：复核未启用、决策模型放弃（低置信/升级）、复核自身异常——
     * 三者的历史语义都是「放行、零阻断」，所以契约只留二值，不把「为什么没判」外泄。</p>
     *
     * @param projectId 项目 ID（可空）
     *
     * @param scene 被复核的 AI 场景
     *
     * @param content 模型输出
     *
     * @return true=判为越界（调用方按失败处置）
     */
    boolean semanticCheck(Long projectId, String scene, String content);

    /**
     * 失败是否属于「可重试的超时」。
     *
     * @param error 异常（可空）
     *
     * @return true=超时类失败
     */
    boolean timedOut(Throwable error);

    /**
     * 计数：空输出。
     *
     * @param scene 场景
     */
    void recordBlankOutput(String scene);

    /**
     * 计数：重复输出。
     *
     * @param scene 场景
     */
    void recordDuplicate(String scene);

    /**
     * 计数：本次调用降级（程序化兜底）。
     *
     * @param scene 场景
     */
    void recordDegraded(String scene);

    /**
     * 计数：调用失败。
     *
     * @param scene 场景
     */
    void recordFailure(String scene);

    /**
     * 计数：调用超时。
     *
     * @param scene 场景
     */
    void recordTimeout(String scene);

    /**
     * 记录一条告警（供调试页/评估台展示）。
     *
     * @param scene 场景
     *
     * @param type 告警类型（blank_output / duplicate_guard / semantic_guard / timeout）
     *
     * @param message 告警文本
     */
    void alert(String scene, String type, String message);
}
