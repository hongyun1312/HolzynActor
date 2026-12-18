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

package com.holzyn.actor.app.wiring.knowledge;

import com.holzyn.actor.domain.agent.plugin.CharacterKnowledgePortAdapter;
import com.holzyn.actor.domain.agent.plugin.KnowledgeIngestPortAdapter;

import com.holzyn.actor.domain.knowledge.repository.ActorKnowledgeDocRepository;
import com.holzyn.actor.domain.knowledge.service.CharacterKnowledgeCardSyncService;
import com.holzyn.actor.shared.port.memory.CharacterKnowledgePort;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Transitional assembly of the knowledge contracts (P119, finalized when the knowledge artifact is completed 

 *
 * A separate package exists because the subpackages under transition are organized by provider, such as npc, memory,
 * and growth, and the provider of CharacterKnowledgePort is the knowledge domain, so folding it into any existing
 * subpackage would make it impossible to read who implements the contract. When completes the move, this package
 * goes to the knowledge artifact as a whole and the other packages are unaffected.
 */
@Configuration(proxyBeanMethods = false)
public class KnowledgePortConfiguration {

    /**
     * Character knowledge document port.
     *
     * Every dependency is resolved through an ObjectProvider because the knowledge document repository, the card sync
     * service, and the retrieval service may all be absent in trimmed assemblies such as unit tests or drills without
     * a vectorization environment. In that case the port degrades to reading nothing and writing as a no-op instead of
     * failing the whole context.
     */
    @Bean
    public CharacterKnowledgePort characterKnowledgePort(
            ObjectProvider<ActorKnowledgeDocRepository> docRepositoryProvider,
            ObjectProvider<CharacterKnowledgeCardSyncService> cardSyncProvider,
            ObjectProvider<com.holzyn.actor.domain.knowledge.service.KnowledgeRetrievalService>
                    retrievalServiceProvider) {
        return new CharacterKnowledgePortAdapter(docRepositoryProvider, cardSyncProvider,
                retrievalServiceProvider);
    }

    /**
 * Knowledge ingest port (P128) that loads world settings and character cards after a world is created or
     * a worldview is imported. Every dependency is optional and resolved through an ObjectProvider.
     */
    @Bean
    public com.holzyn.actor.shared.port.memory.KnowledgeIngestPort knowledgeIngestPort(
            ObjectProvider<com.holzyn.actor.domain.knowledge.service.WorldKnowledgeSyncService>
                    worldSyncProvider,
            ObjectProvider<CharacterKnowledgeCardSyncService> cardSyncProvider,
            ObjectProvider<com.holzyn.actor.domain.knowledge.service.KnowledgeService>
                    knowledgeServiceProvider) {
        return new KnowledgeIngestPortAdapter(worldSyncProvider, cardSyncProvider,
                knowledgeServiceProvider);
    }
}
