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

package com.holzyn.actor.shared.port.agent;

import com.holzyn.actor.shared.dto.agent.ActionPlanView;
import com.holzyn.actor.shared.contract.FrozenApi;
import com.holzyn.actor.shared.port.character.CombatPort;

/**
 * 行动计划执行契约（world 裁决层执行入口收口）。
 *
 * <p><b>为什么入参是计划 ID</b>：计划表属于 npc，世界侧只需要「这条计划打算做什么」。
 * 传实体会让裁决层能改状态机字段，也把 npc 的类型钉在世界的签名上；传 ID 之后，
 * 取行与执行都在计划表的属主侧完成（与 {@link ActionPlanPort#actionPlanOf} 同一口径）。</p>
 *
 * <p><b>P4 收窄：这里只剩「行动本体」</b>。旧版还带 {@code executeWithVerdictById(planId, verdictJson)}
 * 与 {@code markEffectFailed(planId, index)}——前者把世界裁决的结论以 JSON 塞进角色侧，
 * 由角色侧写 {@code verdict/reason_code/effects_json} 并发「未成」事件；后者让角色侧替世界
 * 写 {@code EFFECT_FAILED:{i}}。<b>于是同一条行动有两个结论写者</b>：装了效果服务时由世界写，
 * 没装时由角色写，而且「效果被跳过」时计划仍写着 success（行为可失败/部分成功无从谈起，
 * 见路线图 B-08）。P4 把结论、失败事件、效果落地全部收回 world 的
 * {@code ActionResolutionService}（单一出口、单一事务），本端口只回答一件事：
 * <b>把这条计划的行动本体执行掉</b>（改行踪/活动、写行动流水、发行动事件、沉淀经历记忆）。</p>
 *
 * <p><b>为什么 {@code available()} 仍在契约里</b>：执行服务可因装配条件（决策/行动层开关）缺席，
 * 而调用方必须据此<b>整段跳过</b>——只跳过执行却继续落效果，会让「没发生的行动」产生后果。
 * 与 {@code CombatPort#enabled()} 同一口径：能力由提供方回答，调用方不得靠 {@code null} 猜。</p>
 *
 * <p><b>事务语义</b>：实现方自带事务（行动本体是一组必须同时成立的写入）；调用方（world 的
 * 效果结算）在自己的事务里调用时按 Spring 语义加入，不另开事务。</p>
 */
@FrozenApi(since = "1.2.0", owner = "agent", status = FrozenApi.Status.DRAFT,
        note = "第 141 次：world 裁决/效果层不再直连 AgentActionService；"
                + "第 158 次（R4a-A2）：补 executePlan(行) 作为定时执行的入口，默认实现回落 executeById；"
                + "第 177 次（P4）：删 executeWithVerdictById/markEffectFailed——结论与失败事件归 world")
public interface ActionExecutionPort {

    /**
     * 执行侧是否可用。
     *
     * @return true=可执行
     */
    boolean available();

    /**
     * 按 ID 执行计划（原 {@code AgentActionService#execute} 的透传语义）。
     *
     * <p><b>调用方</b>：world 裁决出口（效果结算事务内）与裁决开关关闭时的透传路径。
     * 计划不存在时实现静默返回（计划可能已被清理）。</p>
     *
     * @param planId 行动计划 ID
     */
    void executeById(long planId);

    /**
 * 按<b>已取到的计划行</b>执行（定时扫描路径）。
     *
     * <p><b>为什么要这一条，而不是让调度器只传 ID</b>：到期扫描本来就把行读出来了
     * （{@code ActionPlanPort.dueRealTimePlans} 返回 {@code ActionPlanView}），再让提供方按 ID
     * 回表读一次，等于同一行在一个 tick 里读两遍，且第二遍可能读到「扫描之后被改过」的行——
     * 「扫到什么就执行什么」才是定时器的语义。迁移前 {@code EngineScheduler} 传给
     * {@code AgentActionService#execute} 的也是这个视图，这里保住的是同一条路径。</p>
     *
     * <p><b>为什么给默认实现</b>：本方法是<b>性能/时序</b>优化，不是新的能力要求。
     * 任何只会按 ID 执行的实现（含测试桩）仍然正确，只是多读一次库；强制实现反而会逼着
     * 每个实现方复制一段「按 ID 回表」的代码。默认实现只在缺少计划 ID 时静默返回——
     * 没有 ID 的行本来就无法定位，抛异常会把「脏行」升级成「整轮定时任务失败」。</p>
     *
     * @param plan 行动计划行（可空；空或 {@code planId} 为空时静默返回）
     */
    default void executePlan(ActionPlanView plan) {
        if (plan == null || plan.planId() == null) {
            return;
        }
        executeById(plan.planId());
    }
}
