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
import com.holzyn.actor.shared.view.ActionDispatchReport;

/**
 * 到期行动派发契约（P5：容器不再认识角色引擎的计划/执行/激活三个端口）。
 *
 * <p><b>谁提供</b>：{@code world} 插件（{@code DueActionDispatchService}：找到了期计划 → 判暂停 →
 * 判激活 → 交裁决或按行执行）。<b>谁消费</b>：容器的 {@code WorldTickScheduler}（R4a-A2 起是
 * 全仓定时任务入口）。</p>
 *
 * <p><b>为什么要把这件事搬到 world</b>：迁移前容器自己扫 `actor_action_plan`、自己按角色解析项目、
 * 自己读时钟判暂停、自己判实时决策激活——这四件事的 owner 分别是 npc / npc / world / agent，
 * 却都写在容器里（路线图 B-05）。结果是一条负向承诺（「暂停/未激活的世界里角色不行动」）
 * 的实现细节散在三个引擎的端口语义里，任何一次契约收窄都可能把它改坏，而改坏的现场
 * 看起来完全正常：世界在冻结，只是角色还在动。</p>
 *
 * <p><b>为什么返回报告而不是 {@code void}</b>：容器从此看不见「扫到几条、跳过几条」，
 * 如果连计数都不回传，「到期计划静默消失」这类回归就只剩日志可查。报告只承载计数，
 * 不承载计划内容——计划仍是角色引擎的表，容器不该拿到行。</p>
 *
 * <p><b>事务边界</b>：实现<b>不开事务</b>（T2）；真正的写入在裁决/执行各自的入口里
 * （`ActionResolutionService` 的事务、`AgentActionService.execute` 的事务）。本端口不要求调用方开事务。</p>
 */
@FrozenApi(since = "1.2.0", owner = "world", status = FrozenApi.Status.DRAFT,
        note = "容器调度到点触发；到期计划的查找/暂停/激活/裁决/执行全部收在 world")
public interface WorldActionDispatchPort {

    /**
     * 派发一轮「到期的实时行动计划」（由容器定时触发，每 60 真实秒）。
     *
     * <p>实现口径（与迁移前容器逐条对齐）：只处理 {@code status=planned} 且 {@code planned_time <= now}
     * 的行（游戏时刻排程行由计划端口剔除）；世界暂停跳过；实时决策未激活跳过；
     * 裁决口可用则门控执行，否则按行执行本体；单条失败隔离。</p>
     *
     * @return 本轮计数报告（永不 {@code null}）
     */
    ActionDispatchReport dispatchDueRealTimePlans();
}
