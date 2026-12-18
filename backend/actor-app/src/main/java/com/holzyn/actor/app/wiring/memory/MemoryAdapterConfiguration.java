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

package com.holzyn.actor.app.wiring.memory;

import com.holzyn.actor.app.wiring.LegacyMemoryPortAdapter;
import com.holzyn.actor.domain.memory.plugin.MemoryImplementationGuard;
import com.holzyn.actor.domain.memory.plugin.MemoryQueryPortAdapter;
import com.holzyn.actor.domain.memory.plugin.WorkingMemoryPortAdapter;

import com.holzyn.actor.domain.memory.service.AgentMemoryService;
import com.holzyn.actor.domain.memory.service.L1FuzzificationService;
import com.holzyn.actor.shared.port.memory.MemoryPort;
import com.holzyn.actor.shared.port.memory.MemoryQueryPort;
import com.holzyn.actor.shared.port.memory.WorkingMemoryPort;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Assembly of the default implementation of the memory plugin.
 *
 * It pairs with com.holzyn.actor.memory.plugin.MemoryPluginConfiguration: both provide a bean of the same MemoryPort
 * type, and holzyn.actor.plugins.memory.implementation selects one of them, either legacy, which is the default and
 * behaves exactly as the current code does, or ephemeral, the in-process drill implementation.
 *
 * The choice must be exclusive rather than a decorator layer, because a decorator would keep both implementations alive
 * and the question of whether the world still runs without legacy could never be answered. Conditional assembly is a
 * hard switch: once switched, the six legacy tables, the extraction pipeline, and the consolidation AI calls never run
 * again, which is exactly the evidence requires.
 *
 * The configuration key is declared twice, here and in MemoryPluginConfiguration inside the plugin. Artifacts cannot
 * share the constant, because a plugin may not depend on legacy as the topology forbids it, and shared is the contract
 * layer, which must not remember an assembly key of a plugin. MemoryImplementationGuard cross-checks both constants
 * against the real Environment at startup, so a typo fails fast.
 */
@Configuration(proxyBeanMethods = false)
public class MemoryAdapterConfiguration {

    /** Same value as MemoryPluginConfiguration.IMPL_PROPERTY, because artifacts do not share configuration key constants. */
    static final String IMPL_PROPERTY = "holzyn.actor.plugins.memory.implementation";

    /** Value of the default implementation, the legacy bridge. */
    static final String IMPL_LEGACY = "legacy";

    /**
     * Default implementation, which forwards contract calls unchanged to AgentMemoryService, which has not been fully
     * migrated yet.
     *
     * matchIfMissing is true so that an unset key selects the legacy implementation and reproduces the runtime
 * behaviour that existed before bit for bit; forgetting the setting during the migration therefore never swaps
     * the memory backend silently. The optional collaborators supply L1 fuzzification for the overnight cleanup hook
 * of, L3 core memory for self-editing, archiving for evidence downgrade, and batch consolidation 
     * game-day boundaries, and any of them may be absent.
     */
    @Bean
    @ConditionalOnProperty(name = IMPL_PROPERTY, havingValue = IMPL_LEGACY, matchIfMissing = true)
    public MemoryPort legacyMemoryPort(AgentMemoryService agentMemoryService,
                                       ObjectProvider<L1FuzzificationService> fuzzificationProvider,
                                       ObjectProvider<com.holzyn.actor.domain.memory.service.CoreMemoryService>
                                               coreMemoryProvider,
                                       ObjectProvider<com.holzyn.actor.domain.memory.service.MemoryArchiveService>
                                               archiveProvider,
                                       ObjectProvider<com.holzyn.actor.domain.memory.service.MemoryConsolidationService>
                                               consolidationProvider) {
        return new LegacyMemoryPortAdapter(agentMemoryService, fuzzificationProvider.getIfAvailable(),
                coreMemoryProvider.getIfAvailable(), archiveProvider.getIfAvailable(),
                consolidationProvider.getIfAvailable());
    }

    /**
 * Read side of memory (P116), which serves the growth domain its personality shift evidence, the genetic
     * epigenetics input, and the possible space candidates.
     *
     * Conditional assembly is mandatory because the read side queries the legacy memory tables. With another memory
     * implementation those tables are no longer written, so the read side would return a frozen copy of old data while
     * the write side already uses other tables, which shows up as recently remembered facts that cannot be read back.
     * The bean is therefore assembled only when this implementation is selected, and matchIfMissing keeps the
     * historical behaviour of an unset key.
     */
    @Bean
    @ConditionalOnProperty(name = IMPL_PROPERTY, havingValue = IMPL_LEGACY, matchIfMissing = true)
    public MemoryQueryPort memoryQueryPort(com.holzyn.actor.domain.memory.repository.ActorMemoryRepository memoryRepository,
                                           com.holzyn.actor.domain.memory.repository.ActorCoreMemoryRepository coreMemoryRepository,
                                           AgentMemoryService agentMemoryService,
                                           ObjectProvider<com.holzyn.actor.domain.memory.service.CoreMemoryService>
                                                   coreMemoryProvider) {
        return new MemoryQueryPortAdapter(memoryRepository, coreMemoryRepository, agentMemoryService,
                coreMemoryProvider.getIfAvailable());
    }

    /**
 * Write side of working memory (P118), where the growth domain writes accepted perceptions into the
     * short-term layer after attention scoring and surprise detection.
     *
     * The working memory service is consumed through an ObjectProvider rather than by direct injection because it
     * belongs to the memory artifact and may be entirely absent in trimmed assemblies such as unit tests and plugin
     * drills, where constructor injection would fail this configuration class and take the whole memory port down with
     * it.
     *
     * The assembly is conditional for the same reason as the read side: working memory has its own table, and another
     * implementation must take it over, otherwise the L1 layer would end up with two write entry points.
     */
    @Bean
    @ConditionalOnProperty(name = IMPL_PROPERTY, havingValue = IMPL_LEGACY, matchIfMissing = true)
    public WorkingMemoryPort workingMemoryPort(
            ObjectProvider<com.holzyn.actor.domain.memory.service.MemoryWorkingService> workingProvider) {
        return new WorkingMemoryPortAdapter(workingProvider.getIfAvailable());
    }
}
