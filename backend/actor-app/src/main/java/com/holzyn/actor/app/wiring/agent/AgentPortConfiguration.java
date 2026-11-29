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

package com.holzyn.actor.app.wiring.agent;

import com.holzyn.actor.domain.agent.plugin.ActionExecutionPortAdapter;
import com.holzyn.actor.domain.agent.plugin.ActionResolutionPortAdapter;
import com.holzyn.actor.domain.agent.plugin.AgentActionTriggerPortAdapter;
import com.holzyn.actor.domain.agent.plugin.AgentBrainPortAdapter;
import com.holzyn.actor.domain.agent.plugin.AgentContextPortAdapter;
import com.holzyn.actor.domain.agent.plugin.AgentDecisionPortAdapter;
import com.holzyn.actor.domain.agent.plugin.AgentRelationPortAdapter;
import com.holzyn.actor.domain.agent.plugin.AgentRuntimePortAdapter;
import com.holzyn.actor.domain.agent.plugin.CharacterRelationPortAdapter;
import com.holzyn.actor.domain.agent.plugin.DecisionLedgerPortAdapter;
import com.holzyn.actor.domain.agent.plugin.DecisionRetryPortAdapter;
import com.holzyn.actor.domain.agent.plugin.EvolutionPlayPortAdapter;
import com.holzyn.actor.domain.agent.plugin.NpcArrivalPortAdapter;
import com.holzyn.actor.domain.agent.plugin.PerceptionTextPortAdapter;
import com.holzyn.actor.domain.agent.plugin.RoleplayChatPortAdapter;
import com.holzyn.actor.domain.agent.plugin.StimulusPortAdapter;

import com.holzyn.actor.domain.agent.action.service.AgentActionService;
import com.holzyn.actor.domain.agent.context.AiContextInjector;
import com.holzyn.actor.domain.agent.initiative.service.NpcInitiativeService;
import com.holzyn.actor.domain.agent.learning.service.RelationDynamicsService;
import com.holzyn.actor.domain.agent.perception.PerceptionService;
import com.holzyn.actor.domain.agent.roleplay.service.RoleplayService;
import com.holzyn.actor.domain.agent.runtime.AgentRuntime;
import com.holzyn.actor.domain.agent.runtime.EnvironmentStimulusService;
import com.holzyn.actor.domain.agent.runtime.RealTimeDecisionService;
import com.holzyn.actor.domain.agent.runtime.service.DecisionLedgerService;
import com.holzyn.actor.domain.agent.runtime.service.DecisionRetryService;
import com.holzyn.actor.shared.port.ActionExecutionPort;
import com.holzyn.actor.shared.port.ActionResolutionPort;
import com.holzyn.actor.shared.port.MemoryPort;
import com.holzyn.actor.shared.port.AgentActionTriggerPort;
import com.holzyn.actor.shared.port.AgentBrainPort;
import com.holzyn.actor.shared.port.AgentContextPort;
import com.holzyn.actor.shared.port.AgentDecisionPort;
import com.holzyn.actor.shared.port.AgentRelationPort;
import com.holzyn.actor.shared.port.AgentRuntimePort;
import com.holzyn.actor.shared.port.CharacterRelationPort;
import com.holzyn.actor.shared.port.DecisionLedgerPort;
import com.holzyn.actor.shared.port.DecisionRetryPort;
import com.holzyn.actor.shared.port.EvolutionPlayPort;
import com.holzyn.actor.shared.port.NpcArrivalPort;
import com.holzyn.actor.shared.port.PerceptionTextPort;
import com.holzyn.actor.shared.port.RoleplayChatPort;
import com.holzyn.actor.shared.port.StimulusPort;
import com.holzyn.actor.shared.port.WorldEngineConfigPort;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.ObjectMapper;

/**
 * agent 侧端口的过渡装配。
 *
 * <p>{@code RealTimeDecisionService} 走 {@link ObjectProvider}：它是 agent 的运行时门面，装配期
 * 可能因决策层 fail-closed（未配置模型/开关）而不存在。缺了它时端口实现仍要能被构造出来——
 * 由调用方（Unity 感知通道）在投递时兜住异常，而不是让整个 Unity 插件起不来。</p>
 *
 * <p>{@code EnvironmentStimulusService} 同样走 {@link ObjectProvider}：它在本类里只是
 * {@link StimulusPort} 的一个可选协作者（Unity 上报天气时的帧 diff）。而「世界帧 → 环境刺激」
 * 那条挂钩已不再需要适配器——{@code EnvironmentStimulusService} 自身实现了
 * {@code EnvironmentStimulusPort}，帧 JSON 的解析由 world 侧的 {@code WorldFramePort} 承担。</p>
 */
@Configuration
public class AgentPortConfiguration {

    /**
     * 外部感知刺激端口。
     *
     * @param realTimeDecisionServiceProvider 即时决策服务（可能不存在）
     *
     * @param environmentStimulusServiceProvider 环境刺激服务（可能不存在）
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(StimulusPort.class)
    public StimulusPort stimulusPort(ObjectProvider<RealTimeDecisionService> realTimeDecisionServiceProvider,
                                     ObjectProvider<EnvironmentStimulusService> environmentStimulusServiceProvider) {
        return new StimulusPortAdapter(realTimeDecisionServiceProvider.getIfAvailable(),
                environmentStimulusServiceProvider.getIfAvailable());
    }

    /**
     * 世界视角提示词前缀端口（第三批：world 的 7 个 AI 服务收口）。
     *
     * <p>注入器走 {@link ObjectProvider}：它读世界索引/角色/近期事件，而世界侧 AI 服务在它下游，
     * 构造注入会在装配阶段连成环。</p>
     *
     * @param injectorProvider 上下文注入器（可能不存在）
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(AgentContextPort.class)
    public AgentContextPort agentContextPort(ObjectProvider<AiContextInjector> injectorProvider) {
        return new AgentContextPortAdapter(injectorProvider);
    }

    /**
     * NPC 到达通知端口（沙盘到达 → 实时决策刺激③ + 主动性到达回调）。
     *
     * @param realtimeDecisionProvider 实时决策服务（可能不存在）
     *
     * @param initiativeProvider 主动性 NPC 服务（可能不存在）
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(NpcArrivalPort.class)
    public NpcArrivalPort npcArrivalPort(ObjectProvider<RealTimeDecisionService> realtimeDecisionProvider,
                                         ObjectProvider<NpcInitiativeService> initiativeProvider) {
        return new NpcArrivalPortAdapter(realtimeDecisionProvider, initiativeProvider);
    }

    /**
     * 行动执行端口（world 裁决/效果层的执行入口；P4 收窄为「只执行行动本体」）。
     *
     * <p>行动组件走 {@link ObjectProvider}：装配受决策/fail-closed 开关影响，缺席时端口
     * 仍要存在，由 {@code available()} 回答「能不能执行」（与迁移前 {@code == null} 同义）。</p>
     *
     * @param agentActionServiceProvider 行动组件（可能不存在）
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(ActionExecutionPort.class)
    public ActionExecutionPort actionExecutionPort(ObjectProvider<AgentActionService> agentActionServiceProvider) {
        return new ActionExecutionPortAdapter(agentActionServiceProvider);
    }

    /**
     * 行动结论回送端口（P4/P165：世界裁决的「没成」回到角色记忆）。
     *
     * <p>记忆端口走 {@link ObjectProvider}：记忆实现在
     * {@code holzyn.actor.plugins.memory.implementation} 二选一，写错值时两个实现都不装配且
     * 启动即失败（{@code MemoryImplementationGuard}）。适配器自身必须能被构造出来，
     * 否则世界侧的结论回送会把 agent 插件拖垮。</p>
     *
     * @param memoryProvider 记忆写入端口（可能不存在）
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(ActionResolutionPort.class)
    public ActionResolutionPort actionResolutionPort(ObjectProvider<MemoryPort> memoryProvider) {
        return new ActionResolutionPortAdapter(memoryProvider);
    }

    /**
     * 角色关系动态端口（world 效果层 {@code relation.delta}）。
     *
     * @param relationDynamicsService 关系动态学服务
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(CharacterRelationPort.class)
    public CharacterRelationPort characterRelationPort(RelationDynamicsService relationDynamicsService) {
        return new CharacterRelationPortAdapter(relationDynamicsService);
    }

    /**
     * 演化 AI 编排端口（世界演化播放循环）。
     *
     * @param roleplayService 角色扮演组件
     *
     * @param objectMapper JSON 映射器
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(EvolutionPlayPort.class)
    public EvolutionPlayPort evolutionPlayPort(RoleplayService roleplayService, ObjectMapper objectMapper) {
        return new EvolutionPlayPortAdapter(roleplayService, objectMapper);
    }

    /**
     * 手动触发行动端口（沙盘干预「让他去做点什么」）。
     *
     * <p>运行时走 {@link ObjectProvider}：沙盘干预是调试/演示能力，不该成为整机启动的必需依赖；
     * 缺席时适配器返回「未生成计划」的摘要，调用方无需区分。</p>
     *
     * @param agentRuntimeProvider 智能体运行时（可能不存在：决策层 fail-closed 时）
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(AgentActionTriggerPort.class)
    public AgentActionTriggerPort agentActionTriggerPort(ObjectProvider<AgentRuntime> agentRuntimeProvider) {
        return new AgentActionTriggerPortAdapter(agentRuntimeProvider);
    }

    /**
     * 角色扮演发言端口（沙盘插话的唯一入口）。
     *
     * <p>服务走 {@link ObjectProvider}：插话发生在用户点击时，装配期只要拿到端口即可；
     * 真正缺席时适配器抛「未装配」，不让界面显示一条并不存在的消息。</p>
     *
     * @param roleplayServiceProvider 角色扮演组件（可能不存在）
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(RoleplayChatPort.class)
    public RoleplayChatPort roleplayChatPort(ObjectProvider<RoleplayService> roleplayServiceProvider) {
        return new RoleplayChatPortAdapter(roleplayServiceProvider);
    }

    /**
     * 代理运行时端口（npc 状态推进的四类运行时副作用）。
     *
     * <p>六个协作者全部走 {@link ObjectProvider}：即时决策/小动作/屏障/引擎/预算闸在裁剪装配
     * 与判定层 fail-closed 下都可能缺席，而 npc 的状态推进必须照常跑。</p>
     *
     * @param realtimeProvider 即时决策服务（可能不存在）
     *
     * @param microMotionProvider 生理小动作服务（可能不存在）
     *
     * @param tickBarrierProvider 窄 tick 屏障（可能不存在）
     *
     * @param engineRepositoryProvider 世界引擎仓储（可能不存在）
     *
     * @param budgetGuardProvider AI 预算闸（可能不存在）
     *
     * @param statePortProvider 角色状态契约（可能不存在）
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(AgentRuntimePort.class)
    public AgentRuntimePort agentRuntimePort(
            ObjectProvider<RealTimeDecisionService> realtimeProvider,
            ObjectProvider<com.holzyn.actor.domain.agent.runtime.MicroMotionService> microMotionProvider,
            ObjectProvider<com.holzyn.actor.support.tick.TickBarrier> tickBarrierProvider,
            ObjectProvider<WorldEngineConfigPort> engineConfigPortProvider,
            ObjectProvider<com.holzyn.actor.domain.agent.runtime.BudgetGuard> budgetGuardProvider,
            ObjectProvider<com.holzyn.actor.shared.port.NpcStatePort> statePortProvider) {
        return new AgentRuntimePortAdapter(realtimeProvider, microMotionProvider, tickBarrierProvider,
                engineConfigPortProvider, budgetGuardProvider, statePortProvider);
    }

    /**
     * 世界 tick 到点决策端口（P151；P2a 世界推进端口化）。
     *
     * <p>运行时是<b>必需</b>依赖：世界引擎迁移前的构造器就要求 {@code AgentRuntime}，改端口后
     * 仍应在缺失时启动失败，不能把 fail-fast 变成静默 no-op。</p>
     *
     * @param agentRuntime 智能体运行时
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(AgentDecisionPort.class)
    public AgentDecisionPort agentDecisionPort(AgentRuntime agentRuntime) {
        return new AgentDecisionPortAdapter(agentRuntime);
    }

    /**
     * 决策用感知文本端口（P152；P2a 世界推进端口化）。
     *
     * <p>感知服务是<b>必需</b>依赖：世界引擎迁移前就要求它；且这条路径有沙盘副作用，
     * 缺失时静默返回空串会让决策看到的世界失真。</p>
     *
     * @param perceptionService 感知服务
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(PerceptionTextPort.class)
    public PerceptionTextPort perceptionTextPort(PerceptionService perceptionService) {
        return new PerceptionTextPortAdapter(perceptionService);
    }

    /**
     * 决策台账端口（P153；P2a 世界推进端口化）。
     *
     * <p>台账服务走 {@link ObjectProvider}：世界引擎原本就是 {@code required=false} 字段，
     * 台账是观测旁路，缺席时世界仍要推进。</p>
     *
     * @param ledgerProvider 决策台账服务（可能不存在）
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(DecisionLedgerPort.class)
    public DecisionLedgerPort decisionLedgerPort(ObjectProvider<DecisionLedgerService> ledgerProvider) {
        return new DecisionLedgerPortAdapter(ledgerProvider);
    }

    /**
     * 决策重试端口（P154；P2a 世界推进端口化）。
     *
     * <p>重试服务走 {@link ObjectProvider}：缺席时退回「失败直接落缺失」的止血行为。</p>
     *
     * @param retryProvider 决策重试服务（可能不存在）
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(DecisionRetryPort.class)
    public DecisionRetryPort decisionRetryPort(ObjectProvider<DecisionRetryService> retryProvider) {
        return new DecisionRetryPortAdapter(retryProvider);
    }

    /**
     * 决策策略链端口（npc 的普通居民/人群行动决策）。
     *
     * @param routerProvider 策略链路由（可能不存在）
     *
     * @param brainProfileProvider 脑力档位服务（可能不存在）
     *
     * @param characterRepositoryProvider 角色仓储（可能不存在）
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(AgentBrainPort.class)
    public AgentBrainPort agentBrainPort(
            ObjectProvider<com.holzyn.actor.domain.agent.brain.strategy.BrainStrategyRouter> routerProvider,
            ObjectProvider<com.holzyn.actor.domain.agent.brain.service.BrainProfileService> brainProfileProvider,
            ObjectProvider<com.holzyn.actor.shared.port.CharacterQueryPort>
                    characterRepositoryProvider) {
        return new AgentBrainPortAdapter(routerProvider, brainProfileProvider, characterRepositoryProvider);
    }

    /**
     * 关系动力学端口（npc 的关系状态口径与人工改关系事件）。
     *
     * @param dynamicsProvider 关系动力学服务（可能不存在）
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(AgentRelationPort.class)
    public AgentRelationPort agentRelationPort(
            ObjectProvider<RelationDynamicsService> dynamicsProvider) {
        return new AgentRelationPortAdapter(dynamicsProvider);
    }
}
