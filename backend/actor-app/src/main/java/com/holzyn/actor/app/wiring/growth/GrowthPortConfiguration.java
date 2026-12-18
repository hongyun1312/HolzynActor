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

import com.holzyn.actor.shared.port.decision.DecisionGatePort;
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
import com.holzyn.actor.shared.port.growth.AttentionPort;
import com.holzyn.actor.shared.port.growth.GrowthCompliancePort;
import com.holzyn.actor.shared.port.growth.GrowthLifecyclePort;
import com.holzyn.actor.shared.port.growth.GrowthLineagePort;
import com.holzyn.actor.shared.port.growth.GrowthRuntimePort;
import com.holzyn.actor.shared.port.growth.GrowthSpacePort;
import com.holzyn.actor.shared.port.growth.PersonaPort;
import com.holzyn.actor.shared.port.map.SpatialQueryPort;
import com.holzyn.actor.shared.port.agent.SpaceDecisionPort;
import com.holzyn.actor.shared.port.world.WorldClockReadPort;
import com.holzyn.actor.shared.port.world.WorldPerceptionPort;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Transitional assembly of the growth side ports.
 *
 * @ConditionalOnMissingBean is used because turns growth into an artifact that provides PersonaPort and
 * AttentionPort itself. The transitional assembly must be replaceable silently, otherwise completing would require
 * changing two places, deleting the adapter and editing the assembly, and any forgotten edit in between would surface at
 * startup as two implementations competing for one port.
 */
@Configuration
public class GrowthPortConfiguration {

    /**
 * Persona profile port, widened to cover the creation, editing, rollback, and version history of npc
     * profiles.
     *
     * The three collaborators are resolved through ObjectProviders because the bootstrap service calls AI and the
     * revision service and validator are optional enhancements, while the port still has to exist in trimmed
     * assemblies: it then reports skipped or an empty list, and the character card chain of npc can still start.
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
 * Lineage edge read side together with family creation (for the read side, for creation, which is step
     * five of world initialization). Both providers may be absent.
     */
    @Bean
    @ConditionalOnMissingBean(GrowthLineagePort.class)
    public GrowthLineagePort growthLineagePort(ObjectProvider<ActorGrowthLineageRepository> repositoryProvider,
                                               ObjectProvider<FamilyGenesisService> familyGenesisProvider) {
        return new GrowthLineagePortAdapter(repositoryProvider, familyGenesisProvider);
    }

    /**
 * Runtime switch projection of the growth domain, which gates the crowd scheduling frequency of npc.
     */
    @Bean
    @ConditionalOnMissingBean(GrowthRuntimePort.class)
    public GrowthRuntimePort growthRuntimePort(ObjectProvider<GrowthProperties> propertiesProvider) {
        return new GrowthRuntimePortAdapter(propertiesProvider);
    }

    /**
 * Growth space decision port, the main decision path for ordinary NPCs and crowd scheduling.
     *
     * The collaborators are resolved through ObjectProviders because the space service is an AI side capability that
     * fails closed, the decision gate may be absent, and the map and clock ports may be missing from trimmed
     * assemblies. When the port cannot act it returns null so that the caller falls back to the programmatic candidate
     * set, matching the legacy check for a null space service.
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
            ObjectProvider<com.holzyn.actor.shared.port.map.MapQueryPort> sandboxProvider,
            com.holzyn.actor.shared.kernel.DeterministicRandom deterministicRandom) {
        return new SpaceDecisionPortAdapter(growthSpaceProvider, socialGatheringProvider, decisionGateProvider,
                characterRepositoryProvider, npcStateServiceProvider, activityServiceProvider,
                statePropertiesProvider, mapQueryProvider, environmentProvider, clockProvider,
                triggerJudgeProvider, stateRepositoryProvider, sandboxProvider, deterministicRandom);
    }

    /**
     * Read-only cognitive attention port, configured by the growth properties with their master switch, attention
     * sub-switch, and two quota tables, and served by the attention level provider.
     */
    @Bean
    @ConditionalOnMissingBean(AttentionPort.class)
    public AttentionPort attentionPort(GrowthProperties growthProperties,
                                       AttentionLevelProvider attentionLevelProvider) {
        return new AttentionPortAdapter(growthProperties, attentionLevelProvider);
    }

    /**
 * Maintenance side of the spaces that can happen right now, which keeps the four places in agent 
     * holding GrowthSpaceService directly.
     */
    @Bean
    @ConditionalOnMissingBean(GrowthSpacePort.class)
    public GrowthSpacePort growthSpacePort(ObjectProvider<GrowthSpaceService> growthSpaceProvider) {
        return new GrowthSpacePortAdapter(growthSpaceProvider);
    }

    /**
 * Growth compliance, meaning the guard, the metrics, and the masks.
     *
     * All four collaborators are resolved through ObjectProviders because the port must still exist and allow traffic
     * when a guard is absent: blocking by default would turn one missing assembly item into a situation where nobody
     * can speak.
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
 * Growth lifecycle scheduling, which folds the six maintenance duties of the world engine into one port.
     * Every collaborator may be absent.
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
