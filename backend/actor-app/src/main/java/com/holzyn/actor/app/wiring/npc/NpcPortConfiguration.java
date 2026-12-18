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
import com.holzyn.actor.domain.npc.plugin.CrowdRuntimePortAdapter;
import com.holzyn.actor.domain.npc.plugin.InterruptRecordPortAdapter;
import com.holzyn.actor.domain.npc.plugin.NpcActivityPortAdapter;
import com.holzyn.actor.domain.npc.plugin.NpcDiagnosticsPortAdapter;
import com.holzyn.actor.domain.npc.plugin.NpcProvisionAdapter;
import com.holzyn.actor.domain.npc.plugin.NpcStatePortAdapter;
import com.holzyn.actor.domain.npc.plugin.PhysioPortAdapter;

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
import com.holzyn.actor.shared.port.character.ActionLogPort;
import com.holzyn.actor.shared.port.character.ActionPlanCommandPort;
import com.holzyn.actor.shared.port.agent.ActionPlanPort;
import com.holzyn.actor.shared.port.character.CharacterCommandPort;
import com.holzyn.actor.shared.port.character.CharacterEdgePort;
import com.holzyn.actor.shared.port.character.CharacterGoalPort;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import com.holzyn.actor.shared.port.character.CombatPort;
import com.holzyn.actor.shared.port.character.NpcActivityPort;
import com.holzyn.actor.shared.port.character.NpcDiagnosticsPort;
import com.holzyn.actor.shared.port.character.NpcStatePort;
import com.holzyn.actor.shared.port.character.PhysioPort;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Transitional assembly of the npc side read-only ports.
 *
 * The beans live together because the npc artifact ultimately provides all of them and they implicitly share the same
 * tables for characters, goals, relations, and physiology. Splitting them into three configuration classes would scatter
 * the answer to which ports the npc plugin provides.
 *
 * NpcTypeResolver and PhysioNeedService are resolved through ObjectProviders because both are optional capabilities: the
 * resolver depends on a cache and the physiology service depends on the body table. When they are missing the port
 * degrades to treating every character as a special one and reporting no danger, rather than preventing the memory
 * plugin from starting. Positional parameters of a @Bean method are required dependencies, which is why ObjectProvider
 * is used.
 */
@Configuration
public class NpcPortConfiguration {

    /**
     * Read-only character query port, backed by the character repository, the agent profile repository, the long-term
     * goal repository, the relation repository, and the optional NPC type resolver and character service.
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
 * Action plan port, covering the write side that settles the schedule.plan effect introduced.
     *
     * The agent runtime is resolved through an ObjectProvider because it forms a cycle with the adjudication chain, as
     * the adapter explains, so the adapter obtains it lazily at call time.
     */
    @Bean
    @ConditionalOnMissingBean(ActionPlanPort.class)
    public ActionPlanPort actionPlanPort(ActorActionPlanRepository planRepository,
                                         ObjectProvider<com.holzyn.actor.domain.agent.runtime.AgentRuntime>
                                                 agentRuntimeProvider) {
        return new ActionPlanPortAdapter(planRepository, agentRuntimeProvider);
    }

    /**
     * Physiological danger port, backed by the optional physiological need service and the character repository.
     */
    @Bean
    @ConditionalOnMissingBean(PhysioPort.class)
    public PhysioPort physioPort(ObjectProvider<PhysioNeedService> physioNeedServiceProvider,
                                 ActorCharacterRepository characterRepository) {
        return new PhysioPortAdapter(physioNeedServiceProvider.getIfAvailable(), characterRepository);
    }

    /**
 * Character persistence port, which is the write side used by worldgen when it creates characters.
     */
    @Bean
    @ConditionalOnMissingBean(com.holzyn.actor.shared.port.character.CharacterSeedPort.class)
    public com.holzyn.actor.shared.port.character.CharacterSeedPort characterSeedPort(
            ActorCharacterRepository characterRepository) {
        return new CharacterSeedPortAdapter(characterRepository);
    }

    /**
 * Character state port, which collects the state reads and writes of the world side.
     *
     * Both services are resolved through ObjectProviders because they hang on the decision strategy chain, and
     * constructor injection would form a startup bean cycle with the world services, as the adapter class explains.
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
 * Seed goal write port, which maps the five profile dimensions of growth onto the goal table.
     */
    @Bean
    @ConditionalOnMissingBean(CharacterGoalPort.class)
    public CharacterGoalPort characterGoalPort(ActorCharacterGoalRepository goalRepository) {
        return new CharacterGoalPortAdapter(goalRepository);
    }

    /**
 * Character relation edge write port, covering creation, upgrade, and termination of edges in growth.
     *
     * Both repositories use plain constructor injection because neither the relation table nor the profile table sits
     * behind a switch and neither points back into the growth domain, so no bean cycle exists.
     */
    @Bean
    @ConditionalOnMissingBean(CharacterEdgePort.class)
    public CharacterEdgePort characterEdgePort(ActorCharacterRelationRepository relationRepository,
                                               ActorCharacterRepository characterRepository) {
        return new CharacterEdgePortAdapter(relationRepository, characterRepository);
    }

    /**
 * Character write port, which covers the player character rows written back by dialogue and the profile
 * creation and character card write sides of project.
     *
     * The player character service is resolved through an ObjectProvider because it sits behind the world-loop switch and
     * does not exist while that switch is off; the adapter then returns null and the caller continues as if the event
     * contained no player. The other two facades use plain constructor injection because they have no switch and no
     * cycle.
     *
 * Correction: the character card facade is not cycle-free after all. Once the contracts
     * were in place, a real bean cycle appeared through personaService, characterCommandPort, characterCardService, and
     * personaPort back to personaService, because PersonaService in growth writes the character profile back through this
     * port while CharacterCardService in npc reads the persona profile. Constructor injection cannot break that with a
     * proxy, so @Lazy is declared at the injection point to let Spring inject a proxy and decouple creating a bean from
     * using it. Without it the whole context fails to start, and ApplicationContextSmokeTest reported that the requested
     * bean is currently in creation. This follows AGENTS section 8.1.5: every cross-module back reference uses @Lazy.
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
 * Action plan write port, which writes effects_json back during effect settlement.
     */
    @Bean
    @ConditionalOnMissingBean(ActionPlanCommandPort.class)
    public ActionPlanCommandPort actionPlanCommandPort(ActorActionPlanRepository planRepository) {
        return new ActionPlanCommandPortAdapter(planRepository);
    }

    /**
 * Read-only action log port, which serves the world timeline.
     */
    @Bean
    @ConditionalOnMissingBean(ActionLogPort.class)
    public ActionLogPort actionLogPort(ActorActionLogRepository logRepository) {
        return new ActionLogPortAdapter(logRepository);
    }

    /**
 * Agent brain configuration port, which collects decision admission and reflection pacing on the
     * agent side.
     */
    @Bean
    @ConditionalOnMissingBean(com.holzyn.actor.shared.port.character.AgentProfilePort.class)
    public com.holzyn.actor.shared.port.character.AgentProfilePort agentProfilePort(
            ActorAgentProfileRepository profileRepository) {
        return new AgentProfilePortAdapter(profileRepository);
    }

    /**
 * Interrupt record port, which collects storing and reading interrupt snapshots on the agent
     * side.
     */
    @Bean
    @ConditionalOnMissingBean(com.holzyn.actor.shared.port.character.InterruptRecordPort.class)
    public com.holzyn.actor.shared.port.character.InterruptRecordPort interruptRecordPort(
            ActorInterruptRecordRepository interruptRepository) {
        return new InterruptRecordPortAdapter(interruptRepository);
    }

    /**
 * Combat resolution port, the single entry point of combat.strike in the world.
     *
     * The service is resolved through a provider because the combat domain may be entirely absent when no equipment or
     * wear configuration exists; the adapter then reports enabled() as false and the world side skips it.
     */
    @Bean
    @ConditionalOnMissingBean(CombatPort.class)
    public CombatPort combatPort(ObjectProvider<CombatService> combatServiceProvider) {
        return new CombatPortAdapter(combatServiceProvider.getIfAvailable());
    }

    /**
     * NPC population provisioning port, which collects the seeding steps of world initialization that live in the npc
     * module: field dictionary, resident drafts and rows, relation topology.
     */
    @Bean
    @ConditionalOnMissingBean(com.holzyn.actor.shared.port.character.NpcProvisionPort.class)
    public com.holzyn.actor.shared.port.character.NpcProvisionPort npcProvisionPort(
            com.holzyn.actor.domain.crowd.service.OrdinaryNpcService ordinaryNpcService,
            com.holzyn.actor.domain.character.service.CharacterRelationService relationService,
            com.holzyn.actor.domain.character.service.RelationConsistencyService consistencyService) {
        return new NpcProvisionAdapter(ordinaryNpcService,
                relationService, consistencyService);
    }

    /**
 * Activity state semantics port, the single decision from action text through activity state to
     * movement state in the sandbox.
     *
     * The service is resolved through a provider because the map side, which covers layout, generation, and movement,
     * should not fail to start merely because sandbox state synchronisation is missing. When the service is absent the
     * adapter returns an empty snapshot and the two static mapping tables remain usable.
     */
    @Bean
    @ConditionalOnMissingBean(NpcActivityPort.class)
    public NpcActivityPort npcActivityPort(ObjectProvider<NpcActivityStateService>
                                                   activityStateServiceProvider) {
        return new NpcActivityPortAdapter(activityStateServiceProvider);
    }

    /**
 * Crowd drive decision port (inbound batch, P113).
     *
     * The four drives and the crowd AI gate all hang on NpcStateService, which is resolved through a provider because it
     * forms a cycle with the adjudication chain of agent: the chain asks for drives, and drives emit events back into
     * agent.
     */
    @Bean
    @ConditionalOnMissingBean(com.holzyn.actor.shared.port.character.CrowdDrivePort.class)
    public com.holzyn.actor.shared.port.character.CrowdDrivePort crowdDrivePort(
            ObjectProvider<NpcStateService> stateServiceProvider,
            ActorCharacterRepository characterRepository,
            com.holzyn.actor.shared.kernel.DeterministicRandom deterministicRandom) {
        return new CrowdDrivePortAdapter(stateServiceProvider, characterRepository, deterministicRandom);
    }

    /**
 * Read-only NPC diagnostics port (inbound batch), which collects the inbound edges of the debug,
     * development, evaluation, observability, and ops packages.
     *
     * All repositories use plain constructor injection because this port is read-only and sits behind no switch or
     * strategy chain, so no capability is optional: a missing repository means the debug console should not start,
     * because that indicates the assembly itself is wrong.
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
 * Crowd scheduling runtime port (inbound batch), used by the dialogue context summary and the ops
     * overview switch.
     *
     * It holds one repository through plain constructor injection because actor_crowd_runtime is a one-row-per-project
     * table with no switch, and it can never be absent: a missing row means the project has not initialized crowd
     * scheduling yet, and the adapter then returns false or an empty string.
     */
    @Bean
    @ConditionalOnMissingBean(com.holzyn.actor.shared.port.character.CrowdRuntimePort.class)
    public com.holzyn.actor.shared.port.character.CrowdRuntimePort crowdRuntimePort(
            ActorCrowdRuntimeRepository crowdRuntimeRepository,
            ObjectProvider<com.holzyn.actor.domain.crowd.service.OrdinaryNpcService>
                    ordinaryNpcServiceProvider) {
        return new CrowdRuntimePortAdapter(crowdRuntimeRepository, ordinaryNpcServiceProvider);
    }
}
