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

package com.holzyn.actor.app.wiring.gate;

import com.holzyn.actor.domain.agent.plugin.DecisionActivationPortAdapter;
import com.holzyn.actor.ai.decision.plugin.DecisionGatePortAdapter;
import com.holzyn.actor.domain.project.plugin.WorldGatePortAdapter;

import com.holzyn.actor.ai.decision.gate.DecisionGate;
import com.holzyn.actor.domain.agent.runtime.RealtimeDecisionActivationService;
import com.holzyn.actor.domain.worldstore.WorldGate;
import com.holzyn.actor.shared.port.decision.DecisionActivationPort;
import com.holzyn.actor.shared.port.decision.DecisionGatePort;
import com.holzyn.actor.shared.port.project.WorldGatePort;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Transitional assembly of the two gates (slice 3).
 *
 * Both beans live in one class because they are two stages of the same concern: whether the world datasource is
 * mounted, and whether this project is running. Keeping them together makes it obvious in the code that both gates are
 * easy to replace through @ConditionalOnMissingBean with a plugin's own implementation, even though they are not part
 * of one business chain.
 */
@Configuration
public class GatePortConfiguration {

    /**
     * World mount gate port, backed by the legacy gate implementation.
     */
    @Bean
    @ConditionalOnMissingBean(WorldGatePort.class)
    public WorldGatePort worldGatePort(WorldGate worldGate) {
        return new WorldGatePortAdapter(worldGate);
    }

    /**
     * World runtime activation port, backed by the legacy activation decision.
     */
    @Bean
    @ConditionalOnMissingBean(DecisionActivationPort.class)
    public DecisionActivationPort decisionActivationPort(
            RealtimeDecisionActivationService activationService) {
        return new DecisionActivationPortAdapter(activationService);
    }

    /**
 * Choice port of the decision layer, which answers the single-choice question about crowd actions.
     *
     * The decision gate itself is resolved through an ObjectProvider because the decision layer fails closed when model
     * configuration is missing while the port still has to exist: enabled() then returns false and choice() reports
     * nothing adopted, so the npc state chain can still start.
     *
     * The willingness gate, the negotiation judge, and the deterministic random source that is the single origin of
 * sampling are optional for the same reason.
     */
    @Bean
    @ConditionalOnMissingBean(DecisionGatePort.class)
    public DecisionGatePort decisionGatePort(ObjectProvider<DecisionGate> gateProvider,
                                             ObjectProvider<com.holzyn.actor.ai.decision.social.SocialWillingnessGate>
                                                     willingnessProvider,
                                             ObjectProvider<com.holzyn.actor.ai.decision.gate.NegotiateJudge>
                                                     negotiateProvider,
                                             com.holzyn.actor.shared.kernel.DeterministicRandom
                                                     deterministicRandom) {
        return new DecisionGatePortAdapter(gateProvider, willingnessProvider, negotiateProvider, deterministicRandom);
    }
}
