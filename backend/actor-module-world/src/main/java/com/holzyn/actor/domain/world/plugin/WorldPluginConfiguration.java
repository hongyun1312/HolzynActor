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

package com.holzyn.actor.domain.world.plugin;

import com.holzyn.actor.domain.world.config.EnvironmentProperties;
import com.holzyn.actor.domain.world.engine.WorldEngine;
import com.holzyn.actor.domain.world.engine.plugin.WorldAdvancePortAdapter;
import com.holzyn.actor.domain.world.dialog.service.DialogWorldService;
import com.holzyn.actor.domain.world.repository.ActorEventRepository;
import com.holzyn.actor.domain.world.repository.ActorEvolutionTurnRepository;
import com.holzyn.actor.domain.world.repository.ActorMesoGroupRepository;
import com.holzyn.actor.domain.world.repository.ActorMesoMembershipRepository;
import com.holzyn.actor.domain.world.repository.ActorSceneRepository;
import com.holzyn.actor.domain.world.repository.ActorStoryPlanRepository;
import com.holzyn.actor.domain.world.repository.ActorWorldChronicleRepository;
import com.holzyn.actor.domain.world.repository.ActorWorldEntityRepository;
import com.holzyn.actor.domain.world.repository.ActorWorldFrameRepository;
import com.holzyn.actor.domain.world.repository.ActorWorldSettingRepository;
import com.holzyn.actor.domain.world.repository.WorldLocationRepository;
import com.holzyn.actor.domain.world.service.BehaviorDiversityService;
import com.holzyn.actor.domain.world.service.EnvironmentContextService;
import com.holzyn.actor.domain.world.service.InfoDiffusionService;
import com.holzyn.actor.domain.world.service.InfoPerceptionService;
import com.holzyn.actor.domain.world.service.LocationNormalizationService;
import com.holzyn.actor.domain.world.service.MacroContextService;
import com.holzyn.actor.domain.world.service.MacroLedgerService;
import com.holzyn.actor.domain.world.service.MacroScheduler;
import com.holzyn.actor.domain.world.service.MacroStateService;
import com.holzyn.actor.domain.world.service.MesoCoordinationService;
import com.holzyn.actor.domain.world.service.MesoDirectiveRouter;
import com.holzyn.actor.domain.world.service.StoryAtmosphereService;
import com.holzyn.actor.domain.world.service.TimelineService;
import com.holzyn.actor.domain.world.service.WeatherSwitchService;
import com.holzyn.actor.domain.world.service.WorldClockService;
import com.holzyn.actor.domain.world.service.WorldCommonKnowledgeService;
import com.holzyn.actor.domain.world.service.WorldFrameService;
import com.holzyn.actor.domain.world.service.WorldGraphQueryService;
import com.holzyn.actor.domain.world.service.WorldLocationService;
import com.holzyn.actor.domain.world.service.WorldMemoryService;
import com.holzyn.actor.domain.world.service.WorldOutlookService;
import com.holzyn.actor.domain.world.service.WorldModeService;
import com.holzyn.actor.domain.world.view.WorldViewService;
import com.holzyn.actor.shared.port.agent.ActionAdjudicationPort;
import com.holzyn.actor.shared.port.world.EventLogPort;
import com.holzyn.actor.shared.port.world.LocationQueryPort;
import com.holzyn.actor.shared.port.world.WorldActionDispatchPort;
import com.holzyn.actor.shared.port.world.WorldAdvancePort;
import com.holzyn.actor.shared.port.world.WorldChroniclePort;
import com.holzyn.actor.shared.port.world.WorldDialogPort;
import com.holzyn.actor.shared.port.world.WorldEnvironmentPort;
import com.holzyn.actor.shared.port.world.WorldEntityPort;
import com.holzyn.actor.shared.port.world.WorldEvolutionPort;
import com.holzyn.actor.shared.port.world.WorldFramePort;
import com.holzyn.actor.shared.port.world.WorldGraphPort;
import com.holzyn.actor.shared.port.world.WorldMacroLedgerPort;
import com.holzyn.actor.shared.port.world.WorldLoopPolicyPort;
import com.holzyn.actor.shared.port.world.WorldMemoryPort;
import com.holzyn.actor.shared.port.world.WorldMesoPort;
import com.holzyn.actor.shared.port.world.WorldPerceptionPort;
import com.holzyn.actor.shared.port.world.WorldRuntimePort;
import com.holzyn.actor.shared.port.worldgen.WorldSeedPort;
import com.holzyn.actor.shared.port.world.WorldSettingPort;
import com.holzyn.actor.shared.port.world.WorldTimelinePort;
import com.holzyn.actor.shared.port.world.WorldTickPort;
import com.holzyn.actor.shared.port.world.WorldViewPort;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.ObjectMapper;

/**
 * world 插件内部的端口实现装配（剩余次批：从 {@code transition.world} 整体搬入世界域）。
 *
 * <p><b>为什么搬</b>：这九个端口的实现只使用世界域自身的仓储与服务，放在 legacy 的
 * {@code transition} 包里会让「legacy → world」的入边永久存在一条编译依赖，
 * 与「world 插件可独立装配」的判据冲突。搬进插件后，legacy 只剩
 * {@code WorldRuntimePort}（推进引擎在 agent 域）与 {@code WorldEventPublishPort}
 * （事件总线待本轮事件组搬家）两条过渡实现。</p>
 *
 * <p><b>为什么仍然用 {@code @Bean} 而不是 {@code @Component}</b>：{@link ConditionalOnMissingBean}
 * 是测试替换端口的唯一手段（大量 legacy 单测用 {@code @MockBean} 覆盖端口），改成组件扫描
 * 会与测试里的 mock 抢装配顺序。</p>
 */
@Configuration
public class WorldPluginConfiguration {

    /**
     * 世界推进运行时端口（外部时钟上报驱动； 剩余次批随实现搬入世界构件）。
     *
     * <p>引擎通过 {@link WorldAdvancePort} 契约反向看见（legacy 提供实现），
     * 装配期只传 {@code ObjectProvider}，不取值——引擎构造链会绕回本端口。</p>
     *
     * @param worldClockService 世界时钟服务
     *
     * @param worldAdvancePortProvider 世界推进引擎端口（按需取）
     *
     * @param macroSchedulerProvider 宏观调度器（按需取；D41 关库前排空在途 tick 用）
     *
     * @param worldEngineProvider 世界引擎（按需取；D41 关库前排空扇出/跨日异步任务用）
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(WorldRuntimePort.class)
    public WorldRuntimePort worldRuntimePort(WorldClockService worldClockService,
                                             ObjectProvider<WorldAdvancePort> worldAdvancePortProvider,
                                             ObjectProvider<MacroScheduler> macroSchedulerProvider,
                                             ObjectProvider<com.holzyn.actor.domain.world.engine.WorldEngine>
                                                     worldEngineProvider) {
        return new WorldRuntimePortAdapter(worldClockService, worldAdvancePortProvider,
                macroSchedulerProvider, worldEngineProvider);
    }

    /**
     * 世界单轮推进端口（P2b：实现随 WorldEngine 搬入 world）。
     *
     * @param worldEngine 世界引擎
     *
     * @param objectMapper JSON 映射器
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(WorldAdvancePort.class)
    public WorldAdvancePort worldAdvancePort(WorldEngine worldEngine, ObjectMapper objectMapper) {
        return new WorldAdvancePortAdapter(worldEngine, objectMapper);
    }

    /**
     * 世界事件只读端口。
     *
     * @param eventRepository 世界事件仓储
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(EventLogPort.class)
    public EventLogPort eventLogPort(ActorEventRepository eventRepository) {
        return new EventLogPortAdapter(eventRepository);
    }

    /**
     * 世界记忆端口。
     *
     * @param worldMemoryServiceProvider 世界记忆服务（可能不存在）
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(WorldMemoryPort.class)
    public WorldMemoryPort worldMemoryPort(ObjectProvider<WorldMemoryService> worldMemoryServiceProvider) {
        return new WorldMemoryPortAdapter(worldMemoryServiceProvider.getIfAvailable());
    }

    /**
     * 世界环境端口（Unity 环境上报的天气覆盖）。
     *
     * <p>{@code EnvironmentContextService} 走 {@link ObjectProvider}：未配置 AI 的部署里
     * 润色预生成整条链路关闭，天气上报本身仍须工作。</p>
     *
     * @param frameRepository 世界帧仓储
     *
     * @param environmentContextServiceProvider 环境上下文服务（可能不存在）
     *
     * @param storyAtmosphereServiceProvider 故事氛围服务（可能不存在）
     *
     * @param weatherSwitchServiceProvider 天气切换服务（可能不存在： 沙盘干预的天气切换走本端口）
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(WorldEnvironmentPort.class)
    public WorldEnvironmentPort worldEnvironmentPort(ActorWorldFrameRepository frameRepository,
                                                     ObjectProvider<EnvironmentContextService> environmentContextServiceProvider,
                                                     ObjectProvider<StoryAtmosphereService> storyAtmosphereServiceProvider,
                                                     ObjectProvider<WeatherSwitchService> weatherSwitchServiceProvider) {
        return new WorldEnvironmentPortAdapter(frameRepository,
                environmentContextServiceProvider.getIfAvailable(),
                storyAtmosphereServiceProvider.getIfAvailable(),
                weatherSwitchServiceProvider.getIfAvailable());
    }

    /**
     * 世界编年史写入端口（剩余次批：agent 决策台账不再直连编年史实体/仓储）。
     *
     * @param chronicleRepository 编年史仓储
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(WorldChroniclePort.class)
    public WorldChroniclePort worldChroniclePort(ActorWorldChronicleRepository chronicleRepository) {
        return new WorldChroniclePortAdapter(chronicleRepository);
    }

    /**
     * 世界循环策略只读端口（剩余次批：agent 主动性调度不再直连配置类）。
     *
     * @param propertiesProvider 世界循环配置（可能不存在）
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(WorldLoopPolicyPort.class)
    public WorldLoopPolicyPort worldLoopPolicyPort(
            ObjectProvider<com.holzyn.actor.domain.world.config.WorldLoopProperties> propertiesProvider) {
        return new WorldLoopPolicyPortAdapter(propertiesProvider.getIfAvailable());
    }

    /**
     * 行动裁决执行端口（剩余次批：agent 的 5 个执行入口不再直连裁决服务）。
     *
     * @param adjudicationServiceProvider 裁决服务（可能不存在）
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(ActionAdjudicationPort.class)
    public ActionAdjudicationPort actionAdjudicationPort(
            ObjectProvider<com.holzyn.actor.domain.world.adjudicate.service.ActionAdjudicationService> adjudicationServiceProvider) {
        return new ActionAdjudicationPortAdapter(adjudicationServiceProvider.getIfAvailable());
    }

    /**
     * 世界心跳挂钩端口（剩余次批：{@code WorldEngine} 不再直连 5 个世界定时任务）。
     *
     * @param macroSchedulerProvider 宏观调度（可能不存在）
     *
     * @param infoDiffusionServiceProvider 信息扩散（可能不存在）
     *
     * @param factSweepServiceProvider 事实清扫（可能不存在）
     *
     * @param worldFrameServiceProvider 世界帧生成（可能不存在）
     *
     * @param worldMemoryServiceProvider 世界记忆提炼（可能不存在）
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(WorldTickPort.class)
    public WorldTickPort worldTickPort(ObjectProvider<MacroScheduler> macroSchedulerProvider,
                                       ObjectProvider<InfoDiffusionService> infoDiffusionServiceProvider,
                                       ObjectProvider<com.holzyn.actor.domain.world.fact.service.FactSweepService> factSweepServiceProvider,
                                       ObjectProvider<WorldFrameService> worldFrameServiceProvider,
                                       ObjectProvider<WorldMemoryService> worldMemoryServiceProvider) {
        return new WorldTickPortAdapter(macroSchedulerProvider.getIfAvailable(),
                infoDiffusionServiceProvider.getIfAvailable(),
                factSweepServiceProvider.getIfAvailable(),
                worldFrameServiceProvider.getIfAvailable(),
                worldMemoryServiceProvider.getIfAvailable());
    }

    /**
     * 世界设定域门面端口（剩余次批：project 的世界初始化/失效联动不再直连三个世界服务）。
     *
     * @param worldModeServiceProvider 世界模式服务（可能不存在）
     *
     * @param macroStateServiceProvider 宏观状态服务（可能不存在）
     *
     * @param commonKnowledgeServiceProvider 世界常识库服务（可能不存在）
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(WorldSettingPort.class)
    public WorldSettingPort worldSettingPort(ObjectProvider<WorldModeService> worldModeServiceProvider,
                                             ObjectProvider<MacroStateService> macroStateServiceProvider,
                                             ObjectProvider<WorldCommonKnowledgeService> commonKnowledgeServiceProvider) {
        return new WorldSettingPortAdapter(worldModeServiceProvider.getIfAvailable(),
                macroStateServiceProvider.getIfAvailable(),
                commonKnowledgeServiceProvider.getIfAvailable());
    }

    /**
     * 世界时间线写入端口（剩余次批：沙盘/评估的手动事件注入不再直连时间线服务）。
     *
     * @param timelineServiceProvider 时间线服务（可能不存在）
     *
     * @param eventRepository 事件仓储（回读刚发布的事件视图）
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(WorldTimelinePort.class)
    public WorldTimelinePort worldTimelinePort(ObjectProvider<TimelineService> timelineServiceProvider,
                                               ActorEventRepository eventRepository) {
        return new WorldTimelinePortAdapter(timelineServiceProvider.getIfAvailable(), eventRepository);
    }

    /**
     * 世界图谱只读端口（剩余次批：assistant 只读工具不再直连图谱服务）。
     *
     * <p>图谱服务走 {@link ObjectProvider}：纯数据单测/裁剪上下文里它可能缺席，
     * 缺席时端口返回空列表或 {@code null}（只读增强，不阻断对话）。</p>
     *
     * @param graphQueryServiceProvider 图谱只读服务（可能不存在）
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(WorldGraphPort.class)
    public WorldGraphPort worldGraphPort(ObjectProvider<WorldGraphQueryService> graphQueryServiceProvider) {
        return new WorldGraphPortAdapter(graphQueryServiceProvider.getIfAvailable());
    }

    /**
     * 世界帧只读端口（剩余次批：环境刺激不再直连帧实体/仓储/解析器）。
     *
     * <p>读侧只有「当前生效帧」与「帧 JSON → 快照」两件事，写侧仍在
     * {@code WorldFrameService}。帧结构（{@code shared.dto.WorldFrameSnapshot}）已上收到契约层，
     * 因此这里返回的是结构而不是 JSON 文本。</p>
     *
     * @param frameRepository 世界帧仓储
     *
     * @param objectMapper JSON 映射器
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(WorldFramePort.class)
    public WorldFramePort worldFramePort(ActorWorldFrameRepository frameRepository, ObjectMapper objectMapper) {
        return new WorldFramePortAdapter(frameRepository, objectMapper);
    }

    /**
     * 世界种子数据端口（worldgen 落设定/地点/故事规划）。
     *
     * <p><b> 剩余次批：设定写入不再借道 {@code ProjectService}</b>——那是一次反向依赖
     * （world 提供的端口反过来调项目模块）。版本化覆盖、题材归一、状态置位随实现进 world，
     * 项目模块只保留归属校验与保存后动作（分类快照、知识同步）。</p>
     *
     * @param settingRepository 世界设定仓储
     *
     * @param locationRepository 地点仓储
     *
     * @param locationNormalizationService 地点归一服务
     *
     * @param storyPlanRepository 故事规划仓储
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(WorldSeedPort.class)
    public WorldSeedPort worldSeedPort(ActorWorldSettingRepository settingRepository,
                                       WorldLocationRepository locationRepository,
                                       LocationNormalizationService locationNormalizationService,
                                       ActorStoryPlanRepository storyPlanRepository,
                                       WorldLocationService worldLocationService) {
        return new WorldSeedPortAdapter(settingRepository, locationRepository,
                locationNormalizationService, storyPlanRepository, worldLocationService);
    }

    /**
     * 地点只读端口（37 个 legacy 文件直接持有 {@code WorldLocationRepository} 的收口）。
     *
     * <p>与 {@link #worldSeedPort} 同源不同向：写侧仍是后者，读侧只此一条。
     * 两者共用同一个仓库 Bean（无状态只读），不会产生第二份数据视图。</p>
     *
     * @param locationRepository 地点仓储
     *
     * @param locationNormalizationService 地点归一服务（读侧严格归一）
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(LocationQueryPort.class)
    public LocationQueryPort locationQueryPort(WorldLocationRepository locationRepository,
                                               LocationNormalizationService locationNormalizationService) {
        return new LocationQueryPortAdapter(locationRepository, locationNormalizationService);
    }

    /**
     * 对话世界回写端口（dialogue 的 4 个服务不再直连 {@code DialogWorldService}）。
     *
     * <p>服务走 {@link ObjectProvider}：未装配 world 的上下文里「对话回写」这条可选增强必须
     * 静默关闭，而不是把 dialogue 的回归绑在 world 的启动顺序上。</p>
     *
     * @param dialogWorldServiceProvider 对话回写服务（可能不存在）
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(WorldDialogPort.class)
    public WorldDialogPort worldDialogPort(ObjectProvider<DialogWorldService> dialogWorldServiceProvider,
                                           ObjectProvider<com.holzyn.actor.domain.world.dialog.service.DialogSituationBuffer> dialogSituationBufferProvider) {
        return new WorldDialogPortAdapter(dialogWorldServiceProvider.getIfAvailable(),
                dialogSituationBufferProvider.getIfAvailable());
    }

    /**
     * 中观组织只读端口（关系拓扑归属解析不再直连两张 meso 表）。
     *
     * @param groupRepository 中观组织仓储
     *
     * @param membershipRepository 中观成员关系仓储
     *
     * @param mesoCoordinationServiceProvider 中观协同服务（可能不存在）
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(WorldMesoPort.class)
    public WorldMesoPort worldMesoPort(ActorMesoGroupRepository groupRepository,
                                       ActorMesoMembershipRepository membershipRepository,
                                       ObjectProvider<MesoCoordinationService> mesoCoordinationServiceProvider) {
        return new WorldMesoPortAdapter(groupRepository, membershipRepository,
                mesoCoordinationServiceProvider.getIfAvailable());
    }

    /**
     * 世界感知与环境只读端口（npc 状态驱动的【世界动态】段与天气门控）。
     *
     * @param infoPerceptionServiceProvider 信息感知服务（可能不存在）
     *
     * @param environmentContextServiceProvider 环境上下文服务（可能不存在）
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(WorldPerceptionPort.class)
    public WorldPerceptionPort worldPerceptionPort(ObjectProvider<InfoPerceptionService> infoPerceptionServiceProvider,
                                                   ObjectProvider<EnvironmentContextService> environmentContextServiceProvider,
                                                   ObjectProvider<MacroStateService> macroStateServiceProvider,
                                                   ObjectProvider<WorldOutlookService> worldOutlookServiceProvider,
                                                   ObjectProvider<EnvironmentProperties> environmentPropertiesProvider,
                                                   ObjectProvider<BehaviorDiversityService> behaviorDiversityServiceProvider,
                                                   ObjectProvider<MacroContextService> macroContextServiceProvider,
                                                   ObjectProvider<MesoDirectiveRouter> mesoDirectiveRouterProvider) {
        return new WorldPerceptionPortAdapter(infoPerceptionServiceProvider.getIfAvailable(),
                environmentContextServiceProvider.getIfAvailable(),
                macroStateServiceProvider.getIfAvailable(),
                worldOutlookServiceProvider.getIfAvailable(),
                environmentPropertiesProvider.getIfAvailable(),
                behaviorDiversityServiceProvider.getIfAvailable(),
                macroContextServiceProvider.getIfAvailable(),
                mesoDirectiveRouterProvider.getIfAvailable());
    }

    /**
     * 世界视图端口（P3 / P164）：CE 看世界的唯一入口（同 tick 同版本）。
     *
     * <p>与 {@code worldPerceptionPort} 并存不是重复：那个端口按角色渲染（世界动态/组织处境），
     * 本端口只出人人相同的四项（时间/环境/宏观/生计）。两者共用同一个环境/宏观服务，不产生第二份口径。</p>
     *
     * @param worldViewServiceProvider 视图组装服务（可空：裁剪上下文里可能缺席）
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(WorldViewPort.class)
    public WorldViewPort worldViewPort(ObjectProvider<WorldViewService> worldViewServiceProvider) {
        return new WorldViewPortAdapter(worldViewServiceProvider.getIfAvailable());
    }

    /**
     * 到期行动派发端口（P5 / P167）：容器的世界定时任务不再直连角色引擎的计划/执行/激活端口。
     *
     * @param dispatchServiceProvider 派发领域服务（可空：裁剪上下文里可能缺席）
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(WorldActionDispatchPort.class)
    public WorldActionDispatchPort worldActionDispatchPort(
            ObjectProvider<com.holzyn.actor.domain.world.dispatch.service.DueActionDispatchService> dispatchServiceProvider) {
        return new WorldActionDispatchPortAdapter(dispatchServiceProvider.getIfAvailable());
    }

    /**
     * 宏观社会演化入账端口（普通居民调度不再直连 {@code MacroLedgerService}）。
     *
     * @param macroLedgerServiceProvider 宏观入账服务（可能不存在）
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(WorldMacroLedgerPort.class)
    public WorldMacroLedgerPort worldMacroLedgerPort(ObjectProvider<MacroLedgerService> macroLedgerServiceProvider) {
        return new WorldMacroLedgerPortAdapter(macroLedgerServiceProvider.getIfAvailable());
    }

    /**
     * 世界实体只读端口（上下文注入与时间性审计不再直连 {@code actor_world_entity}）。
     *
     * @param entityRepository 世界实体仓储
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(WorldEntityPort.class)
    public WorldEntityPort worldEntityPort(ActorWorldEntityRepository entityRepository) {
        return new WorldEntityPortAdapter(entityRepository);
    }

    /**
     * 世界演化读写端口（扮演层不再直连 {@code actor_scene} / {@code actor_evolution_turn}）。
     *
     * @param sceneRepository 演化场景仓储
     *
     * @param turnRepository 演化拍仓储
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(WorldEvolutionPort.class)
    public WorldEvolutionPort worldEvolutionPort(ActorSceneRepository sceneRepository,
                                                 ActorEvolutionTurnRepository turnRepository) {
        return new WorldEvolutionPortAdapter(sceneRepository, turnRepository);
    }
}
