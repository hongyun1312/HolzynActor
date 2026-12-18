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

package com.holzyn.actor.domain.agent.plugin;

import com.holzyn.actor.domain.agent.action.service.AgentActionService;
import com.holzyn.actor.shared.dto.agent.ActionPlanView;
import com.holzyn.actor.shared.port.agent.ActionExecutionPort;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;

/**
 * {@link ActionExecutionPort} 的实现：世界裁决层 → 行动组件（；P4 收窄）。
 *
 * <p><b>为什么服务走 {@link ObjectProvider} 而不是构造注入</b>：行动组件的装配受决策/fail-closed
 * 开关影响，缺席时端口仍必须存在（世界侧的裁决链不能因为「行动层没装」而整体起不来）。
 * 缺席时 {@link #available()} 返回 false，调用方据此整段跳过——与迁移前的
 * {@code if (agentActionService == null) return;} 完全同义。</p>
 *
 * <p><b>P4：裁决结论不再经过本端口</b>。旧版在这里把世界传来的 verdict JSON 反序列化成
 * {@code ActionVerdictView} 再交给行动组件，由行动组件写 {@code verdict/reason_code/effects_json}
 * 并发「未成」事件——一次跨边界调用里塞了「执行」与「写结论」两件事，而结论属于世界。
 * 现在结论由世界的 {@code ActionResolutionService} 在同一个事务里写，本适配器只做一件事：
 * 把计划 ID / 计划行交给行动组件执行行动本体（改行踪/活动、写行动流水、发行动事件、沉淀记忆）。
 * 因此这里<b>不再需要 ObjectMapper</b>，也<b>不能</b>再出现任何 {@code verdict} 形状的入参。</p>
 */
@Slf4j
public class ActionExecutionPortAdapter implements ActionExecutionPort {

    private final ObjectProvider<AgentActionService> agentActionServiceProvider;

    /**
     * 构造。
     *
     * @param agentActionServiceProvider 行动组件（可能不存在）
     */
    public ActionExecutionPortAdapter(ObjectProvider<AgentActionService> agentActionServiceProvider) {
        this.agentActionServiceProvider = agentActionServiceProvider;
    }

    @Override
    public boolean available() {
        return agentActionServiceProvider.getIfAvailable() != null;
    }

    @Override
    public void executeById(long planId) {
        AgentActionService service = agentActionServiceProvider.getIfAvailable();
        if (service == null) {
            return;
        }
        service.executeById(planId);
    }

    /**
 * 按已取到的计划行执行（定时扫描路径）。
     *
     * <p><b>为什么覆盖默认实现</b>：默认实现会按 ID 回表再读一次，而本口径下行动组件
     * 本来就有「按视图执行」的入口（{@code AgentActionService#execute(ActionPlanView)}）。
     * 覆盖之后，定时器「扫到什么就执行什么」的时序与迁移前的
     * {@code EngineScheduler → agentActionService.execute(view)} 完全一致；
     * 保留默认实现的意义是「只会按 ID 执行的实现（含测试桩）依然正确」，不是让这里也回表。</p>
     *
     * @param plan 行动计划行
     */
    @Override
    public void executePlan(ActionPlanView plan) {
        if (plan == null) {
            return;
        }
        AgentActionService service = agentActionServiceProvider.getIfAvailable();
        if (service == null) {
            log.debug("[执行端口] 行动组件未装配，定时执行跳过: plan={}", plan.planId());
            return;
        }
        service.execute(plan);
    }
}
