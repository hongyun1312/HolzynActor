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

package com.holzyn.actor.app.wiring.npc;

import com.holzyn.actor.domain.npc.plugin.ActionLogPortAdapter;
import com.holzyn.actor.domain.npc.plugin.ActionPlanCommandPortAdapter;
import com.holzyn.actor.app.wiring.ActionPlanPortAdapter;
import com.holzyn.actor.domain.npc.plugin.AgentProfilePortAdapter;
import com.holzyn.actor.domain.npc.plugin.CharacterCommandPortAdapter;
import com.holzyn.actor.domain.npc.plugin.CharacterEdgePortAdapter;
import com.holzyn.actor.domain.npc.plugin.CharacterGoalPortAdapter;
import com.holzyn.actor.domain.npc.plugin.CharacterQueryPortAdapter;
import com.holzyn.actor.domain.npc.plugin.CharacterSeedPortAdapter;
import com.holzyn.actor.domain.npc.plugin.CombatPortAdapter;
import com.holzyn.actor.domain.npc.plugin.CrowdDrivePortAdapter;
import com.holzyn.actor.domain.npc.plugin.CrowdProvisionPortAdapter;
import com.holzyn.actor.domain.npc.plugin.CrowdRuntimePortAdapter;
import com.holzyn.actor.domain.npc.plugin.InterruptRecordPortAdapter;
import com.holzyn.actor.domain.npc.plugin.NpcActivityPortAdapter;
import com.holzyn.actor.domain.npc.plugin.NpcDiagnosticsPortAdapter;
import com.holzyn.actor.domain.npc.plugin.NpcStatePortAdapter;
import com.holzyn.actor.domain.npc.plugin.PhysioPortAdapter;
import com.holzyn.actor.domain.npc.plugin.RelationProvisionPortAdapter;

import com.holzyn.actor.domain.combat.service.CombatService;
import com.holzyn.actor.domain.crowd.repository.ActorCrowdRuntimeRepository;
import com.holzyn.actor.domain.npc.action.repository.ActorActionLogRepository;
import com.holzyn.actor.domain.character.service.CharacterService;
import com.holzyn.actor.domain.npc.goal.repository.ActorActionPlanRepository;
import com.holzyn.actor.domain.npc.goal.repository.ActorCharacterGoalRepository;
import com.holzyn.actor.domain.npc.goal.repository.ActorInterruptRecordRepository;
import com.holzyn.actor.domain.npc.physio.PhysioNeedService;
import com.holzyn.actor.domain.npc.player.PlayerCharacterService;
import com.holzyn.actor.domain.npc.profile.repository.ActorAgentProfileRepository;
import com.holzyn.actor.domain.npc.profile.repository.ActorCharacterRepository;
import com.holzyn.actor.domain.npc.profile.service.NpcTypeResolver;
import com.holzyn.actor.domain.npc.relation.repository.ActorCharacterRelationRepository;
import com.holzyn.actor.domain.npc.state.repository.ActorNpcStateRepository;
import com.holzyn.actor.domain.npc.state.service.NpcActivityStateService;
import com.holzyn.actor.domain.npc.state.service.NpcStateService;
import com.holzyn.actor.shared.port.ActionLogPort;
import com.holzyn.actor.shared.port.ActionPlanCommandPort;
import com.holzyn.actor.shared.port.ActionPlanPort;
import com.holzyn.actor.shared.port.CharacterCommandPort;
import com.holzyn.actor.shared.port.CharacterEdgePort;
import com.holzyn.actor.shared.port.CharacterGoalPort;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import com.holzyn.actor.shared.port.CombatPort;
import com.holzyn.actor.shared.port.NpcActivityPort;
import com.holzyn.actor.shared.port.NpcDiagnosticsPort;
import com.holzyn.actor.shared.port.NpcStatePort;
import com.holzyn.actor.shared.port.PhysioPort;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * npc 侧三个只读端口的过渡装配。
 *
 * <p><b>为什么三个 {@code @Bean} 放在一起</b>：它们都由 npc 构件最终提供，且互相之间有隐含的
 * 「同一批表」关系（角色/目标/关系/生理）。分成三个配置类只会让「npc 插件提供哪些端口」
 * 这件事在装配层散成三处。</p>
 *
 * <p><b>{@code NpcTypeResolver} / {@code PhysioNeedService} 走 {@link ObjectProvider}</b>：
 * 两者都是「可缺省能力」（解析器依赖缓存、生理服务依赖身体表），缺了要退化成
 * 「按特殊型处理 / 一律不危险」，而不是让整个记忆插件起不来。
 * {@code @Bean} 方法的位置参数是必需依赖，所以只能用 ObjectProvider 取。</p>
 */
@Configuration
public class NpcPortConfiguration {

    /**
     * 角色只读查询端口。
     *
     * @param characterRepository 角色仓储
     *
     * @param agentProfileRepository 代理档案仓储
     *
     * @param goalRepository 长期目标仓储
     *
     * @param relationRepository 关系仓储
     *
     * @param npcTypeResolverProvider NPC 类型解析器（可能不存在）
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(CharacterQueryPort.class)
    public CharacterQueryPort characterQueryPort(ActorCharacterRepository characterRepository,
                                                 ActorAgentProfileRepository agentProfileRepository,
                                                 ActorCharacterGoalRepository goalRepository,
                                                 ActorCharacterRelationRepository relationRepository,
                                                 ObjectProvider<NpcTypeResolver> npcTypeResolverProvider,
                                                 ObjectProvider<com.holzyn.actor.domain.character.service
                                                         .CharacterService> characterServiceProvider) {
        return new CharacterQueryPortAdapter(characterRepository, agentProfileRepository, goalRepository,
                relationRepository, npcTypeResolverProvider.getIfAvailable(), characterServiceProvider);
    }

    /**
     * 行动计划端口（写面： {@code schedule.plan} 效果收口）。
     *
     * <p>行动运行时走 {@link ObjectProvider}：它与裁决链成环（见适配器注释），
     * 由适配器在调用时惰性取用。</p>
     *
     * @param planRepository 行动计划仓储
     *
     * @param agentRuntimeProvider 行动运行时（可能不存在）
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(ActionPlanPort.class)
    public ActionPlanPort actionPlanPort(ActorActionPlanRepository planRepository,
                                         ObjectProvider<com.holzyn.actor.domain.agent.runtime.AgentRuntime>
                                                 agentRuntimeProvider) {
        return new ActionPlanPortAdapter(planRepository, agentRuntimeProvider);
    }

    /**
     * 生理危险判定端口。
     *
     * @param physioNeedServiceProvider 生理需求服务（可能不存在）
     *
     * @param characterRepository 角色仓储
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(PhysioPort.class)
    public PhysioPort physioPort(ObjectProvider<PhysioNeedService> physioNeedServiceProvider,
                                 ActorCharacterRepository characterRepository) {
        return new PhysioPortAdapter(physioNeedServiceProvider.getIfAvailable(), characterRepository);
    }

    /**
     * 角色落库端口（worldgen 生成角色的写入面）。
     *
     * @param characterRepository 角色档案仓储
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(com.holzyn.actor.shared.port.CharacterSeedPort.class)
    public com.holzyn.actor.shared.port.CharacterSeedPort characterSeedPort(
            ActorCharacterRepository characterRepository) {
        return new CharacterSeedPortAdapter(characterRepository);
    }

    /**
     * 角色状态端口（world 侧状态读写收口）。
     *
     * <p>两个服务都走 {@link ObjectProvider}——它们挂在决策策略链上，直接构造注入会与
     * world 服务接成启动期 Bean 环（见适配器类注释）。</p>
     *
     * @param stateServiceProvider 状态服务（可能不存在）
     *
     * @param activityStateServiceProvider 活动状态服务（可能不存在）
     *
     * @param statePropertiesProvider 状态配置（可能不存在；只为读事件重要度阈值）
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(NpcStatePort.class)
    public NpcStatePort npcStatePort(ObjectProvider<NpcStateService> stateServiceProvider,
                                     ObjectProvider<NpcActivityStateService> activityStateServiceProvider,
                                     ObjectProvider<com.holzyn.actor.domain.npc.state.config.NpcStateProperties>
                                             statePropertiesProvider,
                                     ActorNpcStateRepository stateRepository) {
        return new NpcStatePortAdapter(stateServiceProvider, activityStateServiceProvider, statePropertiesProvider,
                stateRepository);
    }

    /**
     * 角色种子目标写入端口（growth 档案 ⑤ 维 → 目标表）。
     *
     * @param goalRepository 目标行仓储
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(CharacterGoalPort.class)
    public CharacterGoalPort characterGoalPort(ActorCharacterGoalRepository goalRepository) {
        return new CharacterGoalPortAdapter(goalRepository);
    }

    /**
     * 角色关系边写入端口（growth 的建边/升级/终止）。
     *
     * <p>两个仓储都是普通构造注入：关系表与档案表都不挂在任何开关后面，也不回跳成长域，
     * 不存在 Bean 环。</p>
     *
     * @param relationRepository 关系行仓储
     *
     * @param characterRepository 角色档案仓储（补姓名快照）
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(CharacterEdgePort.class)
    public CharacterEdgePort characterEdgePort(ActorCharacterRelationRepository relationRepository,
                                               ActorCharacterRepository characterRepository) {
        return new CharacterEdgePortAdapter(relationRepository, characterRepository);
    }

    /**
     * 角色写入端口（对话回写的玩家角色行；扩 project 的建档与角色卡两条写入面）。
     *
     * <p>玩家角色服务走 {@link ObjectProvider}：它挂在 world-loop 开关后面，开关关着时不存在，
     * 适配器据此返回 null（调用方按「事件不含玩家」继续）。另外两个门面（建档 / 角色卡）是普通
     * 构造注入——它们无开关、无环。</p>
     *
     * <p><b> 更正（2026-11-17）：角色卡门面并非「无环」。</b>契约化后实测出现真实 Bean 环
     * {@code personaService → characterCommandPort → characterCardService → personaPort → personaService}
     * ——{@code PersonaService}（growth）经本端口回写角色档案，而 {@code CharacterCardService}（npc）
     * 又要读人格档案。构造器注入无法用代理绕过，只能在注入点声明 {@code @Lazy} 让 Spring 注入代理，
     * 把「建 Bean」与「用 Bean」解耦。不加则整个上下文起不来（实测
     * {@code ApplicationContextSmokeTest} 报 {@code Requested bean is currently in creation}）。
     * 口径对齐 AGENTS §8.1.5：跨模块回指一律 {@code @Lazy}。</p>
     *
     * @param playerCharacterServiceProvider 玩家角色服务（可能不存在）
     *
     * @param characterRepository 角色档案仓储（启动期位置补齐）
     *
     * @param characterService 角色建档门面
     *
     * @param characterCardService 角色卡生成门面（{@code @Lazy}，理由见方法说明）
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(CharacterCommandPort.class)
    public CharacterCommandPort characterCommandPort(
            ObjectProvider<PlayerCharacterService> playerCharacterServiceProvider,
            ActorCharacterRepository characterRepository,
            com.holzyn.actor.domain.character.service.CharacterService characterService,
            @org.springframework.context.annotation.Lazy
            com.holzyn.actor.domain.character.service.CharacterCardService characterCardService) {
        return new CharacterCommandPortAdapter(playerCharacterServiceProvider.getIfAvailable(),
                characterRepository, characterService, characterCardService);
    }

    /**
     * 行动计划写入端口（效果结算的 {@code effects_json} 回写）。
     *
     * @param planRepository 行动计划仓储
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(ActionPlanCommandPort.class)
    public ActionPlanCommandPort actionPlanCommandPort(ActorActionPlanRepository planRepository) {
        return new ActionPlanCommandPortAdapter(planRepository);
    }

    /**
     * 行动日志只读端口（世界时间线）。
     *
     * @param logRepository 行动日志仓储
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(ActionLogPort.class)
    public ActionLogPort actionLogPort(ActorActionLogRepository logRepository) {
        return new ActionLogPortAdapter(logRepository);
    }

    /**
     * 智能体脑力配置端口（agent 侧决策准入与反思节奏收口）。
     *
     * @param profileRepository 脑力配置行仓储
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(com.holzyn.actor.shared.port.AgentProfilePort.class)
    public com.holzyn.actor.shared.port.AgentProfilePort agentProfilePort(
            ActorAgentProfileRepository profileRepository) {
        return new AgentProfilePortAdapter(profileRepository);
    }

    /**
     * 打断记录端口（agent 侧打断快照存取收口）。
     *
     * @param interruptRepository 打断记录仓储
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(com.holzyn.actor.shared.port.InterruptRecordPort.class)
    public com.holzyn.actor.shared.port.InterruptRecordPort interruptRecordPort(
            ActorInterruptRecordRepository interruptRepository) {
        return new InterruptRecordPortAdapter(interruptRepository);
    }

    /**
     * 战斗结算端口（世界 {@code combat.strike} 的唯一入口）。
     *
     * <p>服务走 {@link ObjectProvider}：战斗域可能整体未装配（无装备/损耗配置），
     * 适配器据此返回 {@code enabled()=false}，世界侧走「降级跳过」。</p>
     *
     * @param combatServiceProvider 战斗服务（可能不存在）
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(CombatPort.class)
    public CombatPort combatPort(ObjectProvider<CombatService> combatServiceProvider) {
        return new CombatPortAdapter(combatServiceProvider.getIfAvailable());
    }

    /**
     * 普通居民供给端口（project 世界初始化第 ③ 步入边收口）。
     *
     * @param ordinaryNpcService 普通居民服务
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(com.holzyn.actor.shared.port.CrowdProvisionPort.class)
    public com.holzyn.actor.shared.port.CrowdProvisionPort crowdProvisionPort(
            com.holzyn.actor.domain.crowd.service.OrdinaryNpcService ordinaryNpcService) {
        return new CrowdProvisionPortAdapter(ordinaryNpcService);
    }

    /**
     * 关系拓扑供给端口（project 世界初始化第 ④ 步入边收口）。
     *
     * @param relationService 角色关系服务
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(com.holzyn.actor.shared.port.RelationProvisionPort.class)
    public com.holzyn.actor.shared.port.RelationProvisionPort relationProvisionPort(
            com.holzyn.actor.domain.character.service.CharacterRelationService relationService) {
        return new RelationProvisionPortAdapter(relationService);
    }

    /**
     * 活动状态语义端口（沙盘的「行动文本 → 活动状态 → 移动状态」唯一判定）。
     *
     * <p>服务走 {@link ObjectProvider}：地图侧（布局/生成/移动）不该因为「沙盘状态同步」
     * 起不来；适配器在服务缺席时返回空快照，两张静态映射表仍可用。</p>
     *
     * @param activityStateServiceProvider 活动状态服务（可能不存在）
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(NpcActivityPort.class)
    public NpcActivityPort npcActivityPort(ObjectProvider<NpcActivityStateService>
                                                   activityStateServiceProvider) {
        return new NpcActivityPortAdapter(activityStateServiceProvider);
    }

    /**
     * 人群驱动判定端口（agent 入边批次；P113）。
     *
     * <p>四条 drive 与人群 AI 门控都挂在 {@code NpcStateService} 上，走 {@link ObjectProvider}
     * 是因为它与 agent 的判定链成环（判定链要问 drive，drive 又发事件回到 agent）。</p>
     *
     * @param stateServiceProvider npc 运行态服务（可能不存在）
     *
     * @param characterRepository 角色仓储（drive 的入参是实体）
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(com.holzyn.actor.shared.port.CrowdDrivePort.class)
    public com.holzyn.actor.shared.port.CrowdDrivePort crowdDrivePort(
            ObjectProvider<NpcStateService> stateServiceProvider,
            ActorCharacterRepository characterRepository,
            com.holzyn.actor.shared.kernel.DeterministicRandom deterministicRandom) {
        return new CrowdDrivePortAdapter(stateServiceProvider, characterRepository, deterministicRandom);
    }

    /**
     * NPC 诊断只读端口（入边批次：ops 的调试/开发/评估/可观测五个包的入边收口）。
     *
     * <p>六个仓储都是普通构造注入：本端口只读，不挂在任何开关或策略链后面，
     * 不存在「能力可缺省」的情形——缺一个仓储，调试台就该起不来（那说明装配本身错了）。</p>
     *
     * @param characterRepository 角色档案仓储
     *
     * @param stateRepository 角色运行态仓储
     *
     * @param goalRepository 角色目标仓储
     *
     * @param agentProfileRepository 脑力档案仓储
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(NpcDiagnosticsPort.class)
    public NpcDiagnosticsPort npcDiagnosticsPort(ActorCharacterRepository characterRepository,
                                                 ActorNpcStateRepository stateRepository,
                                                 ActorCharacterGoalRepository goalRepository,
                                                 ActorAgentProfileRepository agentProfileRepository) {
        return new NpcDiagnosticsPortAdapter(characterRepository, stateRepository, goalRepository,
                agentProfileRepository);
    }

    /**
     * 人群调度运行时端口（入边批次：dialogue 的上下文环境摘要 + ops 的总览开关）。
     *
     * <p>只持有一个仓储，普通构造注入：{@code actor_crowd_runtime} 是「项目一行」的表，
     * 没有开关、也不会缺席（缺了就是一个还没初始化人群调度的项目，适配器返回 false/空串）。</p>
     *
     * @param crowdRuntimeRepository 人群运行时仓储
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(com.holzyn.actor.shared.port.CrowdRuntimePort.class)
    public com.holzyn.actor.shared.port.CrowdRuntimePort crowdRuntimePort(
            ActorCrowdRuntimeRepository crowdRuntimeRepository,
            ObjectProvider<com.holzyn.actor.domain.crowd.service.OrdinaryNpcService>
                    ordinaryNpcServiceProvider) {
        return new CrowdRuntimePortAdapter(crowdRuntimeRepository, ordinaryNpcServiceProvider);
    }
}
