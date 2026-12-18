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

package com.holzyn.actor.app.wiring.ai;

import com.holzyn.actor.ai.decision.plugin.AiGuardPortAdapter;
import com.holzyn.actor.domain.agent.plugin.AiIntensityPortAdapter;
import com.holzyn.actor.domain.platform.plugin.AiProviderPortAdapter;
import com.holzyn.actor.ai.plugin.AiRoutePortAdapter;
import com.holzyn.actor.domain.ops.plugin.AiTracePortAdapter;
import com.holzyn.actor.domain.agent.plugin.ContextSegmentPortAdapter;
import com.holzyn.actor.app.wiring.DocsRagAdapter;
import com.holzyn.actor.app.wiring.EmbeddingPortAdapter;
import com.holzyn.actor.app.wiring.KnowledgeVectorAdapter;
import com.holzyn.actor.ai.plugin.ModelProbeAdapter;
import com.holzyn.actor.domain.agent.plugin.PromptMetricsPortAdapter;
import com.holzyn.actor.domain.agent.plugin.PromptPrefixPortAdapter;
import com.holzyn.actor.domain.platform.plugin.UsageMeterAdapter;

import com.holzyn.actor.ai.decision.gate.GuardSemanticJudge;
import com.holzyn.actor.ai.guard.GuardRailPolicy;
import com.holzyn.actor.ai.guard.GuardRailTracker;
import com.holzyn.actor.ai.langchain4j.DynamicEmbeddingModelFactory;
import com.holzyn.actor.ai.route.SceneRouter;
import com.holzyn.actor.domain.agent.context.AiContextInjector;
import com.holzyn.actor.domain.agent.prompt.PromptMetricsService;
import com.holzyn.actor.domain.agent.runtime.AiIntensityGate;
import com.holzyn.actor.shared.port.ai.AiGuardPort;
import com.holzyn.actor.shared.port.ai.AiIntensityPort;
import com.holzyn.actor.shared.port.platform.AiProviderPort;
import com.holzyn.actor.shared.port.ai.AiRoutePort;
import com.holzyn.actor.shared.port.ai.AiTracePort;
import com.holzyn.actor.shared.port.agent.ContextSegmentPort;
import com.holzyn.actor.shared.port.platform.DocsRagPort;
import com.holzyn.actor.shared.port.ai.EmbeddingPort;
import com.holzyn.actor.shared.port.memory.KnowledgeVectorPort;
import com.holzyn.actor.shared.port.platform.ModelProbePort;
import com.holzyn.actor.shared.port.platform.PromptMetricsPort;
import com.holzyn.actor.shared.port.platform.PromptPrefixPort;
import com.holzyn.actor.shared.port.UsageMeter;
import com.holzyn.actor.domain.debug.service.AiCallTraceService;
import com.holzyn.actor.domain.settings.service.ModelApiService;
import com.holzyn.actor.domain.usage.service.UsageLogService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Assembly of the AI side transitional adapters.
 *
 * These beans are the whole seam between infra-ai and legacy: the gateway knows only shared.port, while the real
 * implementations, namely provider resolution from the settings domain, usage accounting, guard rail decisions, call
 * tracing, the resident prefix, and metrics instrumentation, stay in their own domains and are wired here.
 *
 * Every bean is marked ConditionalOnMissingBean so that a module which later ships a real implementation, such as an ops
 * module with its own trace port, makes this adapter step aside without any change to the app assembly.
 */
@Configuration
public class AiPortConfiguration {

    /**
     * Provider configuration port, backed by the model API service of the settings domain.
     */
    @Bean
    @ConditionalOnMissingBean(AiProviderPort.class)
    public AiProviderPort aiProviderPort(ModelApiService modelApiService) {
        return new AiProviderPortAdapter(modelApiService);
    }

    /**
     * Usage metering port, backed by the usage log service.
     */
    @Bean
    @ConditionalOnMissingBean(UsageMeter.class)
    public UsageMeter aiUsageMeter(UsageLogService usageLogService) {
        return new UsageMeterAdapter(usageLogService);
    }

    /**
     * Guard rail port.
     *
     * The policy, the tracker, and the semantic judge are resolved through ObjectProviders because the guard rail is a
     * cross-cutting capability that can be switched off, and while it is off those beans may not exist at all. Since
     * positional parameters of a @Bean method are required dependencies, injecting them directly would turn a disabled
     * guard rail into an application that fails to start; an absent dependency degrades to an empty implementation.
     */
    @Bean
    @ConditionalOnMissingBean(AiGuardPort.class)
    public AiGuardPort aiGuardPort(ObjectProvider<GuardRailPolicy> policyProvider,
                                   ObjectProvider<GuardRailTracker> trackerProvider,
                                   ObjectProvider<GuardSemanticJudge> semanticJudgeProvider) {
        return new AiGuardPortAdapter(policyProvider.getIfAvailable(), trackerProvider.getIfAvailable(),
                semanticJudgeProvider.getIfAvailable());
    }

    /**
     * Resident stable prefix port.
     *
     * The injector is resolved through an ObjectProvider rather than injected directly because a potential bean cycle
     * exists between AiContextInjector and the gateway, and resolving it during construction would turn that cycle into
     * a startup failure.
     */
    @Bean
    @ConditionalOnMissingBean(PromptPrefixPort.class)
    public PromptPrefixPort promptPrefixPort(ObjectProvider<AiContextInjector> injectorProvider) {
        return new PromptPrefixPortAdapter(injectorProvider);
    }

    /**
     * Prompt engineering metrics port.
     *
     * The metrics service is absent from some assembly combinations, such as a lightweight gateway construction, and an
     * absent dependency degrades to a no-op implementation.
     */
    @Bean
    @ConditionalOnMissingBean(PromptMetricsPort.class)
    public PromptMetricsPort promptMetricsPort(ObjectProvider<PromptMetricsService> metricsProvider) {
        return new PromptMetricsPortAdapter(metricsProvider.getIfAvailable());
    }

    /**
     * Call tracing port, backed by the AI call trace service.
     */
    @Bean
    @ConditionalOnMissingBean(AiTracePort.class)
    public AiTracePort aiTracePort(AiCallTraceService service) {
        return new AiTracePortAdapter(service);
    }

    /**
     * Memory chain context segment port.
     *
     * The injector is resolved through an ObjectProvider because a potential bean cycle exists with the gateway and
     * positional injection would turn it into a startup failure; an absent dependency degrades to an empty string,
     * which is fail-open.
     */
    @Bean
    @ConditionalOnMissingBean(ContextSegmentPort.class)
    public ContextSegmentPort contextSegmentPort(ObjectProvider<AiContextInjector> injectorProvider) {
        return new ContextSegmentPortAdapter(injectorProvider.getIfAvailable());
    }

    /**
     * AI intensity gate port.
     *
     * The gate is an optional capability that allows AI unconditionally when it is not assembled, so it is resolved
     * through an ObjectProvider: positional parameters are required dependencies, and injecting it directly would turn a
     * missing gate configuration into an application that fails to start.
     */
    @Bean
    @ConditionalOnMissingBean(AiIntensityPort.class)
    public AiIntensityPort aiIntensityPort(ObjectProvider<AiIntensityGate> gateProvider) {
        return new AiIntensityPortAdapter(gateProvider.getIfAvailable());
    }

    /**
     * Text embedding port.
     *
     * The two reuse switches are read from configuration under the holzyn.actor.memory.vector.* keys, because the adapter
     * is created manually with new and Spring does not process its own @Value annotations. The values must therefore be
     * resolved in this @Bean method, otherwise the switches would appear to exist while always keeping their defaults.
     */
    @Bean
    @ConditionalOnMissingBean(EmbeddingPort.class)
    public EmbeddingPort embeddingPort(ModelApiService modelApiService,
                                       DynamicEmbeddingModelFactory embeddingModelFactory,
                                       AiCallTraceService traceService,
                                       UsageMeter usageMeter,
                                       @Value("${holzyn.actor.memory.vector.text-cache-enabled:true}")
                                       boolean textCacheEnabled,
                                       @Value("${holzyn.actor.memory.vector.text-cache-max:5000}") int textCacheMax) {
        return new EmbeddingPortAdapter(modelApiService, embeddingModelFactory, traceService, usageMeter,
                textCacheEnabled, textCacheMax);
    }

    /**
 * Scenario routing port, which rewrites sampling parameters of on-the-way interactions in the map
     * under the move_encounter scenario.
     *
     * The router is resolved through an ObjectProvider because in an offline deterministic context such as
     * mapgen.ai-enabled=false the routing configuration and the provider port may both be absent; the port then returns
     * its input unchanged, which is the same path as a disabled routing master switch.
     */
    @Bean
    @ConditionalOnMissingBean(AiRoutePort.class)
    public AiRoutePort aiRoutePort(ObjectProvider<SceneRouter> sceneRouterProvider) {
        return new AiRoutePortAdapter(sceneRouterProvider);
    }

    /**
 * Document vector retrieval port, which keeps the docs RAG of platform from reaching into the vector store
     * and the embedding factory.
     */
    @Bean
    @ConditionalOnMissingBean(DocsRagPort.class)
    public DocsRagPort docsRagPort(ModelApiService modelApiService,
                                   DynamicEmbeddingModelFactory embeddingModelFactory,
                                   com.holzyn.actor.ai.langchain4j.VectorStoreService vectorStoreService) {
        return new DocsRagAdapter(modelApiService, embeddingModelFactory, vectorStoreService);
    }

    /**
 * Model probe port, which lets the settings page test connectivity and fetch the model catalog without
     * importing ai.spring.*.
     *
     * Both ChatModelProbe and ModelCatalogClient are resolved through ObjectProviders because the probe components are a
     * settings page capability that may be absent from offline and test contexts, and positional injection would prevent
     * the application from starting.
     */
    @Bean
    @ConditionalOnMissingBean(ModelProbePort.class)
    public ModelProbePort modelProbePort(ObjectProvider<com.holzyn.actor.ai.spring.ChatModelProbe> probeProvider,
                                         ObjectProvider<com.holzyn.actor.ai.spring.ModelCatalogClient> catalogProvider) {
        return new ModelProbeAdapter(probeProvider.getIfAvailable(), catalogProvider.getIfAvailable());
    }

    /**
 * Knowledge base vector port, which keeps the agent knowledge base from reaching into ai.langchain4j.*.
     *
     * The batch size is read from configuration under the holzyn.actor.embedding.batch-size key, because the adapter is
     * created manually with new and Spring does not process its own @Value annotations.
     */
    @Bean
    @ConditionalOnMissingBean(KnowledgeVectorPort.class)
    public KnowledgeVectorPort knowledgeVectorPort(AiProviderPort providerPort,
                                                   DynamicEmbeddingModelFactory embeddingModelFactory,
                                                   com.holzyn.actor.ai.langchain4j.VectorStoreService vectorStoreService,
                                                   com.holzyn.actor.ai.langchain4j.RagSearchService ragSearchService,
                                                   AiCallTraceService traceService,
                                                   UsageMeter usageMeter,
                                                   @Value("${holzyn.actor.embedding.batch-size:10}") int batchSize) {
        return new KnowledgeVectorAdapter(providerPort, embeddingModelFactory, vectorStoreService,
                ragSearchService, traceService, usageMeter, batchSize);
    }
}
