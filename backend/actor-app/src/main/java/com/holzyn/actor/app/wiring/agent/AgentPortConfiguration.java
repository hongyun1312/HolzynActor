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
import com.holzyn.actor.shared.port.agent.ActionExecutionPort;
import com.holzyn.actor.shared.port.agent.ActionResolutionPort;
import com.holzyn.actor.shared.port.memory.MemoryPort;
import com.holzyn.actor.shared.port.agent.AgentActionTriggerPort;
import com.holzyn.actor.shared.port.agent.AgentBrainPort;
import com.holzyn.actor.shared.port.agent.AgentContextPort;
import com.holzyn.actor.shared.port.agent.AgentDecisionPort;
import com.holzyn.actor.shared.port.agent.AgentRelationPort;
import com.holzyn.actor.shared.port.agent.AgentRuntimePort;
import com.holzyn.actor.shared.port.character.CharacterRelationPort;
import com.holzyn.actor.shared.port.decision.DecisionLedgerPort;
import com.holzyn.actor.shared.port.decision.DecisionRetryPort;
import com.holzyn.actor.shared.port.world.EvolutionPlayPort;
import com.holzyn.actor.shared.port.map.NpcArrivalPort;
import com.holzyn.actor.shared.port.agent.PerceptionTextPort;
import com.holzyn.actor.shared.port.dialogue.RoleplayChatPort;
import com.holzyn.actor.shared.port.agent.StimulusPort;
import com.holzyn.actor.shared.port.world.WorldEngineConfigPort;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.ObjectMapper;

/**
 * Transitional assembly of the agent side ports.
 *
 * RealTimeDecisionService is resolved through an ObjectProvider because it is the runtime facade of agent and may be
 * absent during assembly when the decision layer fails closed through missing model configuration or a disabled switch.
 * The port implementation must still be constructible without it, so the caller, which is the perception channel of
 * Unity, handles the exception at delivery time rather than preventing the whole Unity plugin from starting.
 *
 * EnvironmentStimulusService is resolved the same way because it is only an optional collaborator of StimulusPort here,
 * used for the frame difference when Unity reports weather. The hook from world frames to environment stimuli no longer
 * needs an adapter: EnvironmentStimulusService implements EnvironmentStimulusPort itself, and parsing of the frame JSON
 * belongs to WorldFramePort on the world side.
 */
@Configuration
public class AgentPortConfiguration {

    /**
     * External perception stimulus port, backed by the optional real-time decision service and environment stimulus
     * service.
     */
    @Bean
    @ConditionalOnMissingBean(StimulusPort.class)
    public StimulusPort stimulusPort(ObjectProvider<RealTimeDecisionService> realTimeDecisionServiceProvider,
                                     ObjectProvider<EnvironmentStimulusService> environmentStimulusServiceProvider) {
        return new StimulusPortAdapter(realTimeDecisionServiceProvider.getIfAvailable(),
                environmentStimulusServiceProvider.getIfAvailable());
    }

    /**
 * World view prompt prefix port (third batch), which collects the seven AI services of world.
     *
     * The injector is resolved through an ObjectProvider because it reads the world index, the characters, and recent
     * events while the world AI services sit downstream of it, so constructor injection would close a cycle during
     * assembly.
     */
    @Bean
    @ConditionalOnMissingBean(AgentContextPort.class)
    public AgentContextPort agentContextPort(ObjectProvider<AiContextInjector> injectorProvider) {
        return new AgentContextPortAdapter(injectorProvider);
    }

    /**
 * NPC arrival notification port, which turns a sandbox arrival into stimulus three of real-time decision and
     * into the arrival callback of proactivity. Both providers may be absent.
     */
    @Bean
    @ConditionalOnMissingBean(NpcArrivalPort.class)
    public NpcArrivalPort npcArrivalPort(ObjectProvider<RealTimeDecisionService> realtimeDecisionProvider,
                                         ObjectProvider<NpcInitiativeService> initiativeProvider) {
        return new NpcArrivalPortAdapter(realtimeDecisionProvider, initiativeProvider);
    }

    /**
 * Action execution port, the execution entry point of the adjudication and effect layer in world, narrowed
     * by P4 to executing the action itself.
     *
     * The action component is resolved through an ObjectProvider because its assembly depends on the decision switches and
     * on fail-closed behaviour, and the port must still exist when it is absent, with available() answering whether
     * execution is possible, which means the same as the null check used before the migration.
     */
    @Bean
    @ConditionalOnMissingBean(ActionExecutionPort.class)
    public ActionExecutionPort actionExecutionPort(ObjectProvider<AgentActionService> agentActionServiceProvider) {
        return new ActionExecutionPortAdapter(agentActionServiceProvider);
    }

    /**
     * Action outcome feedback port (P4 and P165), which carries a failed world adjudication back into character memory.
     *
     * The memory port is resolved through an ObjectProvider because the memory implementation is selected by
     * holzyn.actor.plugins.memory.implementation, and a wrong value assembles neither implementation and fails at startup
     * through MemoryImplementationGuard. The adapter itself must remain constructible, otherwise the feedback path on the
     * world side would drag the agent plugin down.
     */
    @Bean
    @ConditionalOnMissingBean(ActionResolutionPort.class)
    public ActionResolutionPort actionResolutionPort(ObjectProvider<MemoryPort> memoryProvider) {
        return new ActionResolutionPortAdapter(memoryProvider);
    }

    /**
 * Character relation dynamics port, used by the relation.delta effect of the world effect layer.
     */
    @Bean
    @ConditionalOnMissingBean(CharacterRelationPort.class)
    public CharacterRelationPort characterRelationPort(RelationDynamicsService relationDynamicsService) {
        return new CharacterRelationPortAdapter(relationDynamicsService);
    }

    /**
 * Evolution AI orchestration port, used by the world evolution playback loop.
     */
    @Bean
    @ConditionalOnMissingBean(EvolutionPlayPort.class)
    public EvolutionPlayPort evolutionPlayPort(RoleplayService roleplayService, ObjectMapper objectMapper) {
        return new EvolutionPlayPortAdapter(roleplayService, objectMapper);
    }

    /**
 * Manual action trigger port, which supports the sandbox intervention that tells a character to do
     * something.
     *
     * The runtime is resolved through an ObjectProvider because sandbox intervention is a debugging and demonstration
     * capability and should not become a required dependency of the whole application. When it is absent the adapter
     * returns a summary stating that no plan was produced, which the caller does not have to distinguish.
     */
    @Bean
    @ConditionalOnMissingBean(AgentActionTriggerPort.class)
    public AgentActionTriggerPort agentActionTriggerPort(ObjectProvider<AgentRuntime> agentRuntimeProvider) {
        return new AgentActionTriggerPortAdapter(agentRuntimeProvider);
    }

    /**
 * Roleplay speech port, the only entry point for sandbox interjections.
     *
     * The service is resolved through an ObjectProvider because an interjection happens on a user click and only the port
     * is needed at assembly time; when the service really is absent the adapter reports that it is not assembled rather
     * than letting the interface display a message that does not exist.
     */
    @Bean
    @ConditionalOnMissingBean(RoleplayChatPort.class)
    public RoleplayChatPort roleplayChatPort(ObjectProvider<RoleplayService> roleplayServiceProvider) {
        return new RoleplayChatPortAdapter(roleplayServiceProvider);
    }

    /**
 * Agent runtime port, covering the four kinds of runtime side effects of npc state advancement.
     *
     * All collaborators are resolved through ObjectProviders because real-time decision, micro motion, the tick barrier,
     * the engine configuration, the budget guard, and the state port may all be absent in trimmed assemblies and while
     * the decision layer fails closed, whereas npc state advancement must keep running.
     */
    @Bean
    @ConditionalOnMissingBean(AgentRuntimePort.class)
    public AgentRuntimePort agentRuntimePort(
            ObjectProvider<RealTimeDecisionService> realtimeProvider,
            ObjectProvider<com.holzyn.actor.domain.agent.runtime.MicroMotionService> microMotionProvider,
            ObjectProvider<com.holzyn.actor.support.tick.TickBarrier> tickBarrierProvider,
            ObjectProvider<WorldEngineConfigPort> engineConfigPortProvider,
            ObjectProvider<com.holzyn.actor.domain.agent.runtime.BudgetGuard> budgetGuardProvider,
            ObjectProvider<com.holzyn.actor.shared.port.character.NpcStatePort> statePortProvider) {
        return new AgentRuntimePortAdapter(realtimeProvider, microMotionProvider, tickBarrierProvider,
                engineConfigPortProvider, budgetGuardProvider, statePortProvider);
    }

    /**
     * World tick due decision port (P151, ported as part of the P2a world advancement work).
     *
     * The runtime is a required dependency because the world engine required AgentRuntime in its constructor before the
     * migration, and after porting it must still fail at startup when the dependency is missing, so fail-fast must not
     * become a silent no-op.
     */
    @Bean
    @ConditionalOnMissingBean(AgentDecisionPort.class)
    public AgentDecisionPort agentDecisionPort(AgentRuntime agentRuntime) {
        return new AgentDecisionPortAdapter(agentRuntime);
    }

    /**
     * Perception text port used for decisions (P152, ported as part of the P2a world advancement work).
     *
     * The perception service is a required dependency because the world engine required it before the migration and
     * because this path has sandbox side effects, so silently returning an empty string would distort the world the
     * decision sees.
     */
    @Bean
    @ConditionalOnMissingBean(PerceptionTextPort.class)
    public PerceptionTextPort perceptionTextPort(PerceptionService perceptionService) {
        return new PerceptionTextPortAdapter(perceptionService);
    }

    /**
     * Decision ledger port (P153, ported as part of the P2a world advancement work).
     *
     * The ledger service is resolved through an ObjectProvider because the world engine originally held it as a
     * required=false field, and because the ledger is an observability bypass, the world must keep advancing without it.
     */
    @Bean
    @ConditionalOnMissingBean(DecisionLedgerPort.class)
    public DecisionLedgerPort decisionLedgerPort(ObjectProvider<DecisionLedgerService> ledgerProvider) {
        return new DecisionLedgerPortAdapter(ledgerProvider);
    }

    /**
     * Decision retry port (P154, ported as part of the P2a world advancement work). The retry service is resolved through
     * an ObjectProvider, and an absent service falls back to recording a failure as a miss immediately.
     */
    @Bean
    @ConditionalOnMissingBean(DecisionRetryPort.class)
    public DecisionRetryPort decisionRetryPort(ObjectProvider<DecisionRetryService> retryProvider) {
        return new DecisionRetryPortAdapter(retryProvider);
    }

    /**
 * Decision strategy chain port, which serves the ordinary resident and crowd action decisions of npc. Every
     * provider may be absent.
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
 * Relation dynamics port, which provides the relation state semantics of npc and the manual relation change
     * event.
     */
    @Bean
    @ConditionalOnMissingBean(AgentRelationPort.class)
    public AgentRelationPort agentRelationPort(
            ObjectProvider<RelationDynamicsService> dynamicsProvider) {
        return new AgentRelationPortAdapter(dynamicsProvider);
    }
}
