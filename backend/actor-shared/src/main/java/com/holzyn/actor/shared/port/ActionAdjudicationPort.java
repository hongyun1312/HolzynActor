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

import com.holzyn.actor.shared.contract.FrozenApi;


/**
 * 行动裁决执行契约（剩余次批：agent 的 5 个执行入口不再直连 {@code ActionAdjudicationService}）。
 *
 * <p><b>谁提供</b>：{@code world} 插件（{@code ActionAdjudicationService}：执行前裁决 + 门控执行）。
 * <b>谁消费</b>：agent 的行动执行入口——{@code AgentRuntime}、容器的 {@code WorldTickScheduler}
 * （R4a-A2 前是 agent 的 {@code EngineScheduler}）、
 * {@code InterruptRecoveryService}、{@code WaitPlanService}、{@code NpcInitiativeService}。</p>
 *
 * <p><b>为什么只有一个方法</b>：五个消费点做的都是同一件事——「把已生成计划的执行交给裁决门」。
 * 裁决内部（上下文装配、判定模型、效果落地、失败回滚）全部属于 world，agent 不需要看见；
 * 把 {@code adjudicateBeforeExecute} / {@code buildContext} 也搬进契约，等于让 agent 也能
 * 自己拼一次裁决，那是「同一判定两个入口」的开始。</p>
 *
 * <p><b>为什么返回 {@code void}</b>：执行结果已经由裁决服务自己落库/发布事件（计划状态、世界事件、
 * 编年史）。调用方在迁移前也不读返回值——它们只关心「这一步有没有抛异常」。
 * 返回一个「执行结果」只会诱使调用方去解释它，而解释权属于 world。</p>
 *
 * <p><b>事务边界</b>：实现<b>自带事务</b>（裁决+执行是独立意图，且内部含 AI 调用，
 * 不能并入调用方事务——§8.1.1）。本端口不要求调用方开事务。</p>
 */
@FrozenApi(since = "1.2.0", owner = "world", status = FrozenApi.Status.DRAFT,
        note = "agent 的 5 个执行入口收口；裁决细节不外泄")
public interface ActionAdjudicationPort {

    /**
     * 门控执行计划（裁决开关关闭时直接执行，开启时先裁决再执行）。
     *
     * @param planId 行动计划 ID
     */
    void executeGated(long planId);
}
