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

import com.holzyn.actor.domain.agent.runtime.AgentRuntime;
import com.holzyn.actor.domain.agent.runtime.AgentTrigger;
import com.holzyn.actor.domain.agent.runtime.DecisionContext;
import com.holzyn.actor.shared.dto.agent.EngineDecisionCommand;
import com.holzyn.actor.shared.port.agent.AgentDecisionPort;

/**
 * 世界 tick 到点决策端口的过渡实现（P151； 随 agent 构件收口）。
 *
 * <p><b>为什么 trigger 结果被丢弃</b>：{@code AgentRuntime.trigger} 返回的 {@code AgentResult}
 * 世界引擎当前不使用——推进是否成功由「有没有抛异常」判定，动作/事件/台账都在决策链内部落库。
 * 端口因此收窄成 {@code void}；将来若世界侧要读结果，再加返回 DTO，而不是把领域结果类型透出去。</p>
 *
 * <p><b>为什么 reason 写死在这里</b>：本端口只服务「世界引擎每游戏小时决策机会」一个入口，
 * 触发源与理由是这个入口的定义，不是调用方的自由参数。写死可以避免调用方拼出
 * 「ENGINE_TICK + 手动触发理由」这种自相矛盾的组合。</p>
 *
 * <p><b>为什么 batch 标记直接委托静态方法</b>：标记是 thread-local，端口调用与决策执行必须在
 * 同一线程；适配器不加锁、不切线程、不缓存，只是把调用转给运行时。任何包装（例如异步执行）
 * 都会让标记落在一个没有任务执行的线程上。</p>
 */
public class AgentDecisionPortAdapter implements AgentDecisionPort {

    /** 世界引擎每小时决策的固定理由（与迁移前调用点逐字一致，台账/日志口径不变）。 */
    static final String ENGINE_TICK_REASON = "世界引擎每游戏小时决策机会";

    private final AgentRuntime agentRuntime;

    /**
     * 构造器。
     *
     * @param agentRuntime 智能体运行时（必需：世界引擎原构造器就要求它，缺失应启动失败）
     */
    public AgentDecisionPortAdapter(AgentRuntime agentRuntime) {
        this.agentRuntime = agentRuntime;
    }

    @Override
    public void triggerEngineTick(EngineDecisionCommand command) {
        if (command == null) {
            return;
        }
        DecisionContext context = DecisionContext.builder()
                .projectId(command.projectId())
                .userId(command.userId())
                .gameSecond(command.gameSecond())
                .situation(command.situation())
                .retry(command.retry())
                .reason(ENGINE_TICK_REASON)
                .build();
        agentRuntime.trigger(AgentTrigger.ENGINE_TICK, command.characterRef(), context);
    }

    @Override
    public void markBatchDispatch() {
        AgentRuntime.markBatchDispatch();
    }

    @Override
    public void clearBatchDispatch() {
        AgentRuntime.clearBatchDispatch();
    }
}
