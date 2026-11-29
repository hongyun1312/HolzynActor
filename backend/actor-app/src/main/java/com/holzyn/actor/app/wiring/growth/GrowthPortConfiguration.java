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

package com.holzyn.actor.app.wiring.growth;

import com.holzyn.actor.domain.growth.plugin.AttentionPortAdapter;
import com.holzyn.actor.domain.growth.plugin.GrowthCompliancePortAdapter;
import com.holzyn.actor.domain.growth.plugin.GrowthLifecyclePortAdapter;
import com.holzyn.actor.domain.growth.plugin.GrowthLineagePortAdapter;
import com.holzyn.actor.domain.growth.plugin.GrowthRuntimePortAdapter;
import com.holzyn.actor.domain.growth.plugin.GrowthSpacePortAdapter;
import com.holzyn.actor.domain.growth.plugin.PersonaPortAdapter;
import com.holzyn.actor.app.wiring.SpaceDecisionPortAdapter;

import com.holzyn.actor.shared.port.DecisionGatePort;
import com.holzyn.actor.domain.growth.attention.AttentionLevelProvider;
import com.holzyn.actor.domain.growth.attention.CognitiveAttentionService;
import com.holzyn.actor.domain.growth.config.GrowthProperties;
import com.holzyn.actor.domain.growth.evolution.PersonalityShiftService;
import com.holzyn.actor.domain.growth.guard.GrowthGuardService;
import com.holzyn.actor.domain.growth.infant.InfantBehaviorService;
import com.holzyn.actor.domain.growth.lineage.ActorGrowthLineageRepository;
import com.holzyn.actor.domain.growth.lineage.FamilyGenesisService;
import com.holzyn.actor.domain.growth.lod.BrainTierService;
import com.holzyn.actor.domain.growth.mask.MaskService;
import com.holzyn.actor.domain.growth.metrics.GrowthMetricsService;
import com.holzyn.actor.domain.growth.persona.PersonaBootstrapService;
import com.holzyn.actor.domain.growth.persona.service.PersonaRevisionService;
import com.holzyn.actor.domain.growth.persona.PersonaSchemaValidator;
import com.holzyn.actor.domain.growth.persona.service.PersonaService;
import com.holzyn.actor.domain.growth.romance.MarriageService;
import com.holzyn.actor.domain.growth.space.GrowthSpaceService;
import com.holzyn.actor.domain.growth.space.SocialGatheringService;
import com.holzyn.actor.domain.growth.space.SpaceTriggerJudge;
import com.holzyn.actor.domain.growth.stage.DevelopmentalStageService;
import com.holzyn.actor.domain.growth.stage.GrowthGateService;
import com.holzyn.actor.domain.npc.profile.repository.ActorCharacterRepository;
import com.holzyn.actor.domain.npc.state.config.NpcStateProperties;
import com.holzyn.actor.domain.npc.state.repository.ActorNpcStateRepository;
import com.holzyn.actor.domain.npc.state.service.NpcActivityStateService;
import com.holzyn.actor.domain.npc.state.service.NpcStateService;
import com.holzyn.actor.shared.port.AttentionPort;
import com.holzyn.actor.shared.port.GrowthCompliancePort;
import com.holzyn.actor.shared.port.GrowthLifecyclePort;
import com.holzyn.actor.shared.port.GrowthLineagePort;
import com.holzyn.actor.shared.port.GrowthRuntimePort;
import com.holzyn.actor.shared.port.GrowthSpacePort;
import com.holzyn.actor.shared.port.PersonaPort;
import com.holzyn.actor.shared.port.SpatialQueryPort;
import com.holzyn.actor.shared.port.SpaceDecisionPort;
import com.holzyn.actor.shared.port.WorldClockReadPort;
import com.holzyn.actor.shared.port.WorldPerceptionPort;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * growth 侧端口的过渡装配。
 *
 * <p><b>为什么用 {@code @ConditionalOnMissingBean}</b>：B8 把 growth 搬成构件后，插件自己会提供
 * {@code PersonaPort} / {@code AttentionPort}。过渡装配必须能被静默替换，否则 R7 收口时要同时改两处
 * （删适配器 + 改装配），中间任何一次漏改都会变成「两个实现抢同一个端口」的启动期冲突。</p>
 */
@Configuration
public class GrowthPortConfiguration {

    /**
     * 人格档案端口（加宽到 npc 的建档/编辑/回滚/版本历史）。
     *
     * <p>三个协作者走 {@link ObjectProvider}：建档服务会调 AI、版本服务与校验器是可选增强，
     * 裁剪装配下端口仍要存在（缺省时返回 skipped / 空列表），否则 npc 的角色卡链路起不来。</p>
     *
     * @param personaService 人格档案领域服务
     *
     * @param bootstrapProvider 两段式建档服务（可能不存在）
     *
     * @param revisionProvider 版本快照服务（可能不存在）
     *
     * @param validatorProvider 结构化校验器（可能不存在）
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(PersonaPort.class)
    public PersonaPort personaPort(PersonaService personaService,
                                   ObjectProvider<PersonaBootstrapService> bootstrapProvider,
                                   ObjectProvider<PersonaRevisionService> revisionProvider,
                                   ObjectProvider<PersonaSchemaValidator> validatorProvider) {
        return new PersonaPortAdapter(personaService, bootstrapProvider, revisionProvider, validatorProvider);
    }

    /**
     * 谱系边读面 + 家族建档（读面； 补建档——世界初始化的第 ⑤ 步）。
     *
     * @param repositoryProvider 谱系仓储（可能不存在）
     *
     * @param familyGenesisProvider 家族建档服务（可能不存在）
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(GrowthLineagePort.class)
    public GrowthLineagePort growthLineagePort(ObjectProvider<ActorGrowthLineageRepository> repositoryProvider,
                                               ObjectProvider<FamilyGenesisService> familyGenesisProvider) {
        return new GrowthLineagePortAdapter(repositoryProvider, familyGenesisProvider);
    }

    /**
     * 成长域运行期开关投影（npc 的人群调度频率门控）。
     *
     * @param propertiesProvider 成长配置（可能不存在）
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(GrowthRuntimePort.class)
    public GrowthRuntimePort growthRuntimePort(ObjectProvider<GrowthProperties> propertiesProvider) {
        return new GrowthRuntimePortAdapter(propertiesProvider);
    }

    /**
     * 成长空间决策端口（普通 NPC 与人群调度的主决策路径）。
     *
     * <p>六个协作者走 {@link ObjectProvider}：空间服务是 AI 侧能力（会 fail-closed）、判定闸可能缺席、
     * 地图/时钟端口在裁剪装配下可能不在。端口缺席时返回 {@code null}（调用方回退程序化候选集），
     * 与 legacy 的 {@code if (growthSpaceService == null) return null} 同口径。</p>
     *
     * @param growthSpaceProvider 空间服务（可能不存在）
     *
     * @param socialGatheringProvider 社交聚集候选（可能不存在）
     *
     * @param decisionGateProvider 判定闸（可能不存在）
     *
     * @param characterRepositoryProvider 角色仓储（可能不存在）
     *
     * @param npcStateServiceProvider 状态服务（可能不存在）
     *
     * @param activityServiceProvider 作息运行态服务（可能不存在）
     *
     * @param statePropertiesProvider 状态配置（可能不存在）
     *
     * @param mapQueryProvider 地图查询端口（可能不存在）
     *
     * @param environmentProvider 环境上下文（可能不存在）
     *
     * @param clockProvider 世界时钟只读端口（可能不存在）
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(SpaceDecisionPort.class)
    public SpaceDecisionPort spaceDecisionPort(
            ObjectProvider<GrowthSpaceService> growthSpaceProvider,
            ObjectProvider<SocialGatheringService> socialGatheringProvider,
            ObjectProvider<DecisionGatePort> decisionGateProvider,
            ObjectProvider<ActorCharacterRepository> characterRepositoryProvider,
            ObjectProvider<NpcStateService> npcStateServiceProvider,
            ObjectProvider<NpcActivityStateService> activityServiceProvider,
            ObjectProvider<NpcStateProperties> statePropertiesProvider,
            ObjectProvider<SpatialQueryPort> mapQueryProvider,
            ObjectProvider<WorldPerceptionPort> environmentProvider,
            ObjectProvider<WorldClockReadPort> clockProvider,
            ObjectProvider<SpaceTriggerJudge> triggerJudgeProvider,
            ObjectProvider<ActorNpcStateRepository> stateRepositoryProvider,
            ObjectProvider<com.holzyn.actor.shared.port.MapQueryPort> sandboxProvider,
            com.holzyn.actor.shared.kernel.DeterministicRandom deterministicRandom) {
        return new SpaceDecisionPortAdapter(growthSpaceProvider, socialGatheringProvider, decisionGateProvider,
                characterRepositoryProvider, npcStateServiceProvider, activityServiceProvider,
                statePropertiesProvider, mapQueryProvider, environmentProvider, clockProvider,
                triggerJudgeProvider, stateRepositoryProvider, sandboxProvider, deterministicRandom);
    }

    /**
     * 认知注意力只读端口。
     *
     * @param growthProperties 成长配置（总开关 + 注意力子开关 + 两张配额表）
     *
     * @param attentionLevelProvider 注意力档位提供器
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(AttentionPort.class)
    public AttentionPort attentionPort(GrowthProperties growthProperties,
                                       AttentionLevelProvider attentionLevelProvider) {
        return new AttentionPortAdapter(growthProperties, attentionLevelProvider);
    }

    /**
     * 「此刻可发生空间」维护面（agent 四处不再直接持有 {@code GrowthSpaceService}）。
     *
     * @param growthSpaceProvider 空间服务（可能不存在）
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(GrowthSpacePort.class)
    public GrowthSpacePort growthSpacePort(ObjectProvider<GrowthSpaceService> growthSpaceProvider) {
        return new GrowthSpacePortAdapter(growthSpaceProvider);
    }

    /**
     * 成长合规（护栏 + 指标 + 面具；）。
     *
     * <p>四个协作者全走 {@link ObjectProvider}：护栏缺席时端口仍要存在并放行——
     * 缺省拦截会让一次装配漏项变成「所有人不能说话」。</p>
     *
     * @param guardProvider 护栏服务（可能不存在）
     *
     * @param metricsProvider 指标服务（可能不存在）
     *
     * @param maskProvider 面具服务（可能不存在）
     *
     * @param gateProvider 硬门控服务（可能不存在）
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(GrowthCompliancePort.class)
    public GrowthCompliancePort growthCompliancePort(ObjectProvider<GrowthGuardService> guardProvider,
                                                     ObjectProvider<GrowthMetricsService> metricsProvider,
                                                     ObjectProvider<MaskService> maskProvider,
                                                     ObjectProvider<GrowthGateService> gateProvider) {
        return new GrowthCompliancePortAdapter(guardProvider, metricsProvider, maskProvider, gateProvider);
    }

    /**
     * 成长生命周期调度（世界引擎六件维护收敛成一个端口）。
     *
     * @param attentionProvider 认知注意力（可能不存在）
     *
     * @param brainTierProvider 认知档位（可能不存在）
     *
     * @param infantProvider 婴儿行为（可能不存在）
     *
     * @param stageProvider 发育阶段（可能不存在）
     *
     * @param shiftProvider 人格演化（可能不存在）
     *
     * @param marriageProvider 婚育（可能不存在）
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(GrowthLifecyclePort.class)
    public GrowthLifecyclePort growthLifecyclePort(
            ObjectProvider<CognitiveAttentionService> attentionProvider,
            ObjectProvider<BrainTierService> brainTierProvider,
            ObjectProvider<InfantBehaviorService> infantProvider,
            ObjectProvider<DevelopmentalStageService> stageProvider,
            ObjectProvider<PersonalityShiftService> shiftProvider,
            ObjectProvider<MarriageService> marriageProvider) {
        return new GrowthLifecyclePortAdapter(attentionProvider, brainTierProvider, infantProvider,
                stageProvider, shiftProvider, marriageProvider);
    }
}
