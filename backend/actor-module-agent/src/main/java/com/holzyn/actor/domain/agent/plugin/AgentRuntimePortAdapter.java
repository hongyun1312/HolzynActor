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

import com.holzyn.actor.domain.agent.runtime.BudgetGuard;
import com.holzyn.actor.domain.agent.runtime.MicroMotionService;
import com.holzyn.actor.domain.agent.runtime.RealTimeDecisionService;
import com.holzyn.actor.shared.util.RunModes;
import com.holzyn.actor.domain.agent.runtime.StimulusType;
import com.holzyn.actor.support.tick.TickBarrier;
import com.holzyn.actor.shared.dto.character.NpcInnerStateView;
import com.holzyn.actor.shared.port.agent.AgentRuntimePort;
import com.holzyn.actor.shared.port.character.NpcStatePort;
import com.holzyn.actor.shared.port.world.WorldEngineConfigPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;

/**
 * 代理运行时端口的过渡实现（随 agent 构件收口）。
 *
 * <p><b>为什么每个协作者都走 {@link ObjectProvider}</b>：这四个组件在裁剪装配（单测、决策层
 * fail-closed、Unity 主导的纯大脑部署）下都可能不存在，而 npc 的状态推进会照常跑——
 * 历史行为就是「字段为空则整条通知链短路」，端口必须能回答同一个语义，而不是让状态模块起不来。</p>
 *
 * <p><b>为什么 {@code maybeMicroMotion} 要自己查一次状态行</b>：领域服务的入参是实体
 * （它要读需求/情绪/最近动作十几个列）。跨模块契约不能带 npc 的实体，而调用点传进来的
 * 状态行在方法返回后就不再被持有——按 {@code (projectId, npcRef)} 经 P02 {@link NpcStatePort}
 * 重读一次拿到的是同一行（调用点此时已完成 {@code save}），行为等价、代价是一次主键级查询。
 * 起不再注入 npc 仓储：本类要下沉进 agent 构件，只能看见 {@code shared.port}。</p>
 *
 * <p><b>为什么通知类方法吞异常</b>：它们挂在状态推进主链路上（衰减 → 保存 → 通知）。
 * 运行时内部失败只应让「这次不触发」，不能让一次需求推进整段回滚。</p>
 */
public class AgentRuntimePortAdapter implements AgentRuntimePort {

    private static final Logger log = LoggerFactory.getLogger(AgentRuntimePortAdapter.class);

    private final ObjectProvider<RealTimeDecisionService> realtimeProvider;

    private final ObjectProvider<MicroMotionService> microMotionProvider;

    private final ObjectProvider<TickBarrier> tickBarrierProvider;

    private final ObjectProvider<WorldEngineConfigPort> engineConfigPortProvider;

    private final ObjectProvider<BudgetGuard> budgetGuardProvider;

    private final ObjectProvider<NpcStatePort> statePortProvider;

    /**
     * 构造器。
     *
     * @param realtimeProvider 即时决策服务（可能不存在）
     *
     * @param microMotionProvider 生理小动作服务（可能不存在）
     *
     * @param tickBarrierProvider 窄 tick 屏障（可能不存在）
     *
     * @param engineConfigPortProvider 世界引擎配置契约（可能不存在）
     *
     * @param budgetGuardProvider AI 预算闸（可能不存在）
     *
     * @param statePortProvider 角色状态契约（可能不存在：只服务小动作重读）
     */
    public AgentRuntimePortAdapter(ObjectProvider<RealTimeDecisionService> realtimeProvider,
                                   ObjectProvider<MicroMotionService> microMotionProvider,
                                   ObjectProvider<TickBarrier> tickBarrierProvider,
                                   ObjectProvider<WorldEngineConfigPort> engineConfigPortProvider,
                                   ObjectProvider<BudgetGuard> budgetGuardProvider,
                                   ObjectProvider<NpcStatePort> statePortProvider) {
        this.realtimeProvider = realtimeProvider;
        this.microMotionProvider = microMotionProvider;
        this.tickBarrierProvider = tickBarrierProvider;
        this.engineConfigPortProvider = engineConfigPortProvider;
        this.budgetGuardProvider = budgetGuardProvider;
        this.statePortProvider = statePortProvider;
    }

    @Override
    public void onUrgencyRise(long projectId, String npcRef, int oldUrgency, int newUrgency, long gameSecond) {
        RealTimeDecisionService service = realtimeProvider.getIfAvailable();
        if (service == null) {
            return;
        }
        try {
            service.onStateUrgencyRise(projectId, npcRef, oldUrgency, newUrgency, gameSecond);
        } catch (Exception e) {
            log.warn("[状态] urgency 升档即时决策触发失败（隔离继续）: ref={} : {}", npcRef, e.getMessage());
        }
    }

    @Override
    public void onPhysiologicalUrge(long projectId, String npcRef, String stimulusText, long gameSecond) {
        RealTimeDecisionService service = realtimeProvider.getIfAvailable();
        if (service == null || stimulusText == null) {
            return;
        }
        try {
            service.onStimulus(projectId, npcRef, StimulusType.PHYSIOLOGICAL_URGE, stimulusText, gameSecond);
        } catch (Exception e) {
            log.warn("[状态] 生理危险区打断触发失败（隔离继续）: ref={} : {}", npcRef, e.getMessage());
        }
    }

    @Override
    public void maybeMicroMotion(long projectId, String npcRef, long gameSecond) {
        MicroMotionService service = microMotionProvider.getIfAvailable();
        NpcStatePort statePort = statePortProvider.getIfAvailable();
        if (service == null || statePort == null) {
            return;
        }
        try {
            NpcInnerStateView state = statePort.innerStateOf(projectId, npcRef);
            if (state == null) {
                return;
            }
            service.maybeMicroMotion(projectId, npcRef, state, gameSecond);
        } catch (Exception e) {
            log.debug("[状态] 小动作生成失败（静默）: ref={} : {}", npcRef, e.getMessage());
        }
    }

    @Override
    public boolean shouldDeferTick(long projectId) {
        TickBarrier barrier = tickBarrierProvider.getIfAvailable();
        return barrier != null && barrier.shouldDefer(projectId);
    }

    @Override
    public void deferToNextTick(long projectId, Runnable task) {
        TickBarrier barrier = tickBarrierProvider.getIfAvailable();
        if (barrier != null) {
            barrier.defer(projectId, task);
        }
    }

    @Override
    public void registerTick(long projectId) {
        TickBarrier barrier = tickBarrierProvider.getIfAvailable();
        if (barrier != null) {
            barrier.register(projectId);
        }
    }

    @Override
    public void completeTick(long projectId) {
        TickBarrier barrier = tickBarrierProvider.getIfAvailable();
        if (barrier != null) {
            barrier.complete(projectId);
        }
    }

    @Override
    public String runModeOf(long projectId) {
        WorldEngineConfigPort config = engineConfigPortProvider.getIfAvailable();
        return config == null ? RunModes.STANDARD : config.runModeOf(projectId);
    }

    @Override
    public boolean isUltimateRunMode(long projectId) {
        return RunModes.isUltimate(runModeOf(projectId));
    }

    @Override
    public boolean tryConsumeAiBudget(long projectId) {
        BudgetGuard guard = budgetGuardProvider.getIfAvailable();
        return guard != null && guard.tryConsume(projectId);
    }

    @Override
    public void beginAiBudgetWindow(long projectId, int budget) {
        BudgetGuard guard = budgetGuardProvider.getIfAvailable();
        if (guard != null) {
            guard.beginTick(projectId, budget);
        }
    }

    @Override
    public void endAiBudgetWindow(long projectId) {
        BudgetGuard guard = budgetGuardProvider.getIfAvailable();
        if (guard != null) {
            guard.endTick(projectId);
        }
    }

    @Override
    public int usedAiBudget(long projectId) {
        BudgetGuard guard = budgetGuardProvider.getIfAvailable();
        return guard == null ? 0 : guard.used(projectId);
    }

    @Override
    public void beginAiBatchWindow(long projectId, int budget) {
        BudgetGuard guard = budgetGuardProvider.getIfAvailable();
        if (guard != null) {
            guard.beginBatch(projectId, budget);
        }
    }

    @Override
    public void endAiBatchWindow(long projectId) {
        BudgetGuard guard = budgetGuardProvider.getIfAvailable();
        if (guard != null) {
            guard.endBatch(projectId);
        }
    }

    /**
     * 批次预算的消费入口（P5：批次窗口此前只有开/关，没有消费方法）。
     *
     * @param projectId 项目 ID
     *
     * @return true=批次额度已扣
     */
    @Override
    public boolean tryConsumeAiBatchBudget(long projectId) {
        BudgetGuard guard = budgetGuardProvider.getIfAvailable();
        return guard != null && guard.tryConsumeBatch(projectId);
    }
}
