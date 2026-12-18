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

import com.holzyn.actor.domain.growth.plugin.GrowthDebugPortAdapter;

import com.holzyn.actor.domain.growth.genetic.OffspringGenerator;
import com.holzyn.actor.domain.growth.legacy.LegacyService;
import com.holzyn.actor.domain.growth.romance.MarriageService;
import com.holzyn.actor.shared.port.growth.GrowthDebugPort;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Transitional assembly of the growth domain debug port (inbound batch, P109).
 *
 * A separate configuration class is used instead of adding these beans to NpcPortConfiguration because that class
 * assembles ports provided by the npc artifact, while this class assembles a port provided by the growth artifact.
 * Splitting configuration by provider means that the whole file moves with growth during and no bean has to be
 * extracted from another module's configuration.
 *
 * All four dependencies use plain constructor injection because the three growth facades have no switch and no cycle,
 * since they are not part of the decision strategy chain, and the character repository is a JPA repository that exists
 * at startup.
 */
@Configuration
public class GrowthDebugPortConfiguration {

    /**
 * Debug trigger port of the growth domain, which collects the three test operations of the
     * developer console, backed by the marriage service, the legacy transfer service, the offspring generator, and the
     * character profile projection that looks characters up by reference.
     */
    @Bean
    @ConditionalOnMissingBean(GrowthDebugPort.class)
    public GrowthDebugPort growthDebugPort(MarriageService marriageService,
                                           LegacyService legacyService,
                                           OffspringGenerator offspringGenerator,
                                           com.holzyn.actor.shared.port.character.NpcDiagnosticsPort diagnosticsPort) {
        return new GrowthDebugPortAdapter(marriageService, legacyService, offspringGenerator,
                diagnosticsPort);
    }
}
