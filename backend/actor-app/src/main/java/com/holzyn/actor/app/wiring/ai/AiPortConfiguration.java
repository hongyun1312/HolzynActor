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
import com.holzyn.actor.shared.port.AiGuardPort;
import com.holzyn.actor.shared.port.AiIntensityPort;
import com.holzyn.actor.shared.port.AiProviderPort;
import com.holzyn.actor.shared.port.AiRoutePort;
import com.holzyn.actor.shared.port.AiTracePort;
import com.holzyn.actor.shared.port.ContextSegmentPort;
import com.holzyn.actor.shared.port.DocsRagPort;
import com.holzyn.actor.shared.port.EmbeddingPort;
import com.holzyn.actor.shared.port.KnowledgeVectorPort;
import com.holzyn.actor.shared.port.ModelProbePort;
import com.holzyn.actor.shared.port.PromptMetricsPort;
import com.holzyn.actor.shared.port.PromptPrefixPort;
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
 * AI 侧过渡适配器的装配。
 *
 * <p>六个 {@code @Bean} 就是 infra-ai 与 legacy 之间的全部接缝：网关只认 {@code shared.port}，
 * 真实实现（设置域解析、用量落账、护栏判定、调用追踪、常驻前缀、指标埋点）仍住在各自领域里，由这里接线。</p>
 *
 * <p>全部标 {@link ConditionalOnMissingBean}：任何模块以后自带真实实现（例如 ops 模块自建追踪端口）
 * 时，本适配器自动让位，不需要改 app 的装配。</p>
 */
@Configuration
public class AiPortConfiguration {

    /**
     * 供应商配置端口。
     *
     * @param modelApiService 设置域模型 API 服务
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(AiProviderPort.class)
    public AiProviderPort aiProviderPort(ModelApiService modelApiService) {
        return new AiProviderPortAdapter(modelApiService);
    }

    /**
     * 用量计量端口。
     *
     * @param usageLogService 用量日志服务
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(UsageMeter.class)
    public UsageMeter aiUsageMeter(UsageLogService usageLogService) {
        return new UsageMeterAdapter(usageLogService);
    }

    /**
     * 护栏端口。
     *
     * <p>policy/tracker 用 {@code ObjectProvider} 取：护栏是「可关闭的横切能力」，
     * 关掉时容器里可能根本没有这两个 Bean，而 {@code @Bean} 方法的位置参数是必需依赖，
     * 直接注入会从「护栏关闭」变成「应用起不来」。取不到就退化成空实现。</p>
     *
     * @param policyProvider 护栏策略（可能不存在）
     *
     * @param trackerProvider 护栏统计（可能不存在）
     *
     * @return 端口实现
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
     * 常驻稳定前缀端口。
     *
     * <p>取 {@code ObjectProvider} 而非直接注入：{@code AiContextInjector} 与网关之间存在潜在 Bean 环，
     * 构造期解析会把它变成启动期失败。
     *
     * @param injectorProvider 常驻前缀装配器（可能不存在）
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(PromptPrefixPort.class)
    public PromptPrefixPort promptPrefixPort(ObjectProvider<AiContextInjector> injectorProvider) {
        return new PromptPrefixPortAdapter(injectorProvider);
    }

    /**
     * Prompt 工程指标端口。
     *
     * <p>指标服务在某些装配组合里不存在（网关轻量构造），取不到就退化成无操作实现。
     *
     * @param metricsProvider 指标服务（可能不存在）
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(PromptMetricsPort.class)
    public PromptMetricsPort promptMetricsPort(ObjectProvider<PromptMetricsService> metricsProvider) {
        return new PromptMetricsPortAdapter(metricsProvider.getIfAvailable());
    }

    /**
     * 调用追踪端口。
     *
     * @param service 追踪服务
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(AiTracePort.class)
    public AiTracePort aiTracePort(AiCallTraceService service) {
        return new AiTracePortAdapter(service);
    }

    /**
     * 记忆链上下文段位端口。
     *
     * <p>装配器走 {@link ObjectProvider}：它与网关之间有潜在 Bean 环，位置参数直接注入会把它
     * 变成启动期失败；取不到就退化成空串（fail-open）。</p>
     *
     * @param injectorProvider 统一上下文注入器（可能不存在）
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(ContextSegmentPort.class)
    public ContextSegmentPort contextSegmentPort(ObjectProvider<AiContextInjector> injectorProvider) {
        return new ContextSegmentPortAdapter(injectorProvider.getIfAvailable());
    }

    /**
     * AI 强度闸门端口。
     *
     * <p>闸门本身是「可缺省能力」（未装配时一律允许 AI），所以走 {@link ObjectProvider}：
     * 位置参数是必需依赖，直接注入会让「闸门没配」变成「应用起不来」。</p>
     *
     * @param gateProvider 强度闸门（可能不存在）
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(AiIntensityPort.class)
    public AiIntensityPort aiIntensityPort(ObjectProvider<AiIntensityGate> gateProvider) {
        return new AiIntensityPortAdapter(gateProvider.getIfAvailable());
    }

    /**
     * 文本向量化端口。
     *
     * <p>两个复用开关从配置读进来（键名沿用 {@code holzyn.actor.memory.vector.*}）：
     * 适配器是手工 {@code new} 出来的对象，它自己的 {@code @Value} 不会被 Spring 处理——
     * 必须在这个 {@code @Bean} 方法上取值，否则开关「看起来有、实际恒为默认」。</p>
     *
     * @param modelApiService 设置域模型 API 服务
     *
     * @param embeddingModelFactory 动态 embedding 模型工厂
     *
     * @param traceService 调用追踪服务
     *
     * @param usageMeter 用量计量端口
     *
     * @param textCacheEnabled 同文本复用开关
     *
     * @param textCacheMax 复用缓存容量上限
     *
     * @return 端口实现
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
     * 场景路由端口（map 的途中交互按 {@code move_encounter} 场景改写采样参数）。
     *
     * <p>路由器走 {@link ObjectProvider}：离线确定性上下文（{@code mapgen.ai-enabled=false}）里
     * 路由配置与供应商端口可能整体不装配，此时端口退化为「原样返回」，与路由总开关关闭同一条路径。</p>
     *
     * @param sceneRouterProvider 场景路由器（可能不存在）
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(AiRoutePort.class)
    public AiRoutePort aiRoutePort(ObjectProvider<SceneRouter> sceneRouterProvider) {
        return new AiRoutePortAdapter(sceneRouterProvider);
    }

    /**
     * 文档向量检索端口（platform 的 docs RAG 不再直连向量库与 embedding 工厂）。
     *
     * @param modelApiService 设置域模型 API 服务（供应商解析）
     *
     * @param embeddingModelFactory 动态 embedding 模型工厂
     *
     * @param vectorStoreService 向量库
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(DocsRagPort.class)
    public DocsRagPort docsRagPort(ModelApiService modelApiService,
                                   DynamicEmbeddingModelFactory embeddingModelFactory,
                                   com.holzyn.actor.ai.langchain4j.VectorStoreService vectorStoreService) {
        return new DocsRagAdapter(modelApiService, embeddingModelFactory, vectorStoreService);
    }

    /**
     * 模型探测端口（设置页「测试连接 / 拉取模型目录」不再 import {@code ai.spring.*}）。
     *
     * <p>{@code ChatModelProbe} 与 {@code ModelCatalogClient} 都走 {@link ObjectProvider}：
     * 探测组件是「设置页能力」，离线/测试上下文里可能不存在，位置参数直接注入会让应用起不来。</p>
     *
     * @param probeProvider 连通性探测（可能不存在）
     *
     * @param catalogProvider 模型目录客户端（可能不存在）
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(ModelProbePort.class)
    public ModelProbePort modelProbePort(ObjectProvider<com.holzyn.actor.ai.spring.ChatModelProbe> probeProvider,
                                         ObjectProvider<com.holzyn.actor.ai.spring.ModelCatalogClient> catalogProvider) {
        return new ModelProbeAdapter(probeProvider.getIfAvailable(), catalogProvider.getIfAvailable());
    }

    /**
     * 知识库向量面端口（agent 的知识库不再直连 {@code ai.langchain4j.*}）。
     *
     * <p>批大小从配置读进来（键名沿用 {@code holzyn.actor.embedding.batch-size}）：
     * 适配器是手工 {@code new} 出来的对象，它自己的 {@code @Value} 不会被 Spring 处理。</p>
     *
     * @param providerPort 供应商解析端口
     *
     * @param embeddingModelFactory 动态 embedding 模型工厂
     *
     * @param vectorStoreService 向量库
     *
     * @param ragSearchService RAG 检索服务
     *
     * @param traceService 调用追踪服务
     *
     * @param usageMeter 用量计量端口
     *
     * @param batchSize 单批条数
     *
     * @return 端口实现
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
