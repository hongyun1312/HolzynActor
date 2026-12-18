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

package com.holzyn.actor.app.common;

import com.holzyn.actor.ai.langchain4j.DynamicEmbeddingModelFactory;
import com.holzyn.actor.ai.langchain4j.VectorStoreService;
import com.holzyn.actor.ai.spring.AiSpringChatGateway;
import com.holzyn.actor.ai.spring.DynamicChatModelFactory;
import dev.langchain4j.model.embedding.EmbeddingModel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * Start-up report for the AI integration layer, which combines the Spring AI section with an
 * appended LangChain4j section. The console should show Spring AI and LangChain4j startup
 * progress much like the Spring Boot banner, without the ASCII art, so only the version lines
 * remain, directly below the ":: Spring Boot ::" line.
 *
 * The version lines live in backend/src/main/resources/banner.txt, which keeps the native
 * Spring Boot ASCII art and the Spring Boot line and appends the Spring AI line
 * (v${spring-ai.version}) and the LangChain4j line (v${langchain4j.version}). The placeholders
 * resolve from spring-ai.version and langchain4j.version in application.yml and stay in step
 * with backend/pom.xml. LangChain4j ships no banner of its own, since the jar was inspected and
 * contains no banner resource, so it follows the same layout of a version line plus a summary
 * section.
 *
 * This component logs a summary of the AI integration layer once startup completes: for Spring
 * AI the model factory cache size, the chat gateway in both non-streaming and streaming forms,
 * the observation advisor, and the routing switch, and for LangChain4j the embedding model
 * factory, the vector store service, and the outstanding work on the retrieval side. The output
 * reaches both the console and the log file, so that the readiness of the AI layer is visible at
 * a glance.
 *
 * Versions inside the summary come from the package implementation version when available and
 * otherwise fall back to the constants below, which stay in step with spring-ai.version and
 * langchain4j.version in backend/pom.xml.
 */
@Slf4j
@Component
@Order(1)
@RequiredArgsConstructor
public class SpringAiStartupReporter implements ApplicationRunner {

    /** Fallback Spring AI version, kept in sync with spring-ai.version in backend/pom.xml. */
    private static final String SPRING_AI_VERSION_FALLBACK = "2.0.1";

    /** Fallback LangChain4j version, kept in sync with langchain4j.version in backend/pom.xml. */
    private static final String LANGCHAIN4J_VERSION_FALLBACK = "1.19.0";

    /** Dynamic model factory whose cache state is observable. */
    private final DynamicChatModelFactory chatModelFactory;

    /**
     * Spring AI chat gateway.
     *
     * The concrete type is used instead of the AiGateway contract because this class inspects the
     * internal state of the gateway at startup, namely the model cache, the concurrency gate, and
     * the vector store, rather than performing business calls. More importantly, ArchUnit R01,
     * which forbids common from depending on ai, is a frozen rule and the frozen store records
     * violations by text: replacing a single type in the signature with the contract turns a
     * frozen entry into a new violation and effectively adds debt to the store out of nowhere.
 * The dependency disappears only when moves this class into ops.
     */
    private final AiSpringChatGateway chatGateway;

    /** LangChain4j dynamic embedding model factory. */
    private final DynamicEmbeddingModelFactory embeddingModelFactory;

    /** LangChain4j vector store service. */
    private final VectorStoreService vectorStoreService;

    /**
     * Logs the AI integration layer summary after startup. The version lines are already written
     * by banner.txt within the startup banner.
     */
    @Override
    public void run(ApplicationArguments args) {
        try {
            printSummary();
        } catch (Exception e) {
            // A failed report does not affect startup: the output is purely informational.
            log.warn("[SpringAI] 初始化报告输出失败（不影响启动）: {}", e.getMessage());
        }
    }

    /**
     * Logs the AI integration layer summary through log.info, so that it reaches both the console
     * and the log file.
     *
     * The Spring AI section covers the dynamic model factory, the chat gateway that business code
     * injects directly, and the observation advisor; the LangChain4j section covers the dynamic
     * embedding model factory, the vector store service, and the direct retrieval path.
     */
    private void printSummary() {
        log.info("[SpringAI] ==============================================================");
        log.info("[SpringAI] AI 接入层初始化完成（Spring AI v{} / LangChain4j v{}）",
                resolveSpringAiVersion(), resolveLangChain4jVersion());
        log.info("[SpringAI]   · 动态模型工厂 DynamicChatModelFactory 就绪（缓存模型 {} 个，providerId 键 + 配置快照惰性失效）",
                chatModelFactory == null ? 0 : chatModelFactory.cachedCount());
        log.info("[SpringAI]   · 对话网关 AiGateway 就绪（非流式 chatCompletion / chatCompletionJson + 流式 chatCompletionStream + 语义缓存[非流式]，网关主体记账）");
        log.info("[SpringAI]   · 观测 Advisor HolzynTraceAdvisor 已挂载（CallAdvisor/StreamAdvisor 观测 + DeepSeek/OpenAI 缓存命中双兼容用量解析）");
        log.info("[SpringAI]   · 调用入口：业务方直接注入 AiGateway（M5 起旧 OpenAiCompatibleProvider / AiProviderRouter 兼容壳已物理删除，0 引用）");
        log.info("[SpringAI]   · LangChain4j embedding 工厂 DynamicEmbeddingModelFactory 就绪（缓存模型 {} 个）",
                embeddingModelFactory == null ? 0 : embeddingModelFactory.cachedCount());
        log.info("[SpringAI]   · LangChain4j 向量库 VectorStoreService 已挂载（data/vector-store/<project>/embeddings.json，懒加载 + 原子写 + 损坏兜底 + docId 索引）");
        log.info("[SpringAI]   · RAG 检索侧直连 RagSearchService（M5 起无 A/B 开关：query 向量化 + 向量库相似度 + 双粒度合并 + 文本降级兜底）");
        log.info("[SpringAI] ==============================================================");
    }

    /**
     * Resolves the Spring AI version from the package implementation version and falls back to
     * the constant. The result is never null or blank.
     */
    private static String resolveSpringAiVersion() {
        try {
            String v = OpenAiChatModel.class.getPackage() == null ? null
                    : OpenAiChatModel.class.getPackage().getImplementationVersion();
            if (v != null && !v.isBlank()) {
                return v;
            }
        } catch (Exception ignored) {
            // Package version resolution can fail under some class loaders; fall back to the
            // constant.
        }
        return SPRING_AI_VERSION_FALLBACK;
    }

    /**
     * Resolves the LangChain4j version from the package implementation version and falls back to
     * the constant. The result is never null or blank.
     */
    private static String resolveLangChain4jVersion() {
        try {
            String v = EmbeddingModel.class.getPackage() == null ? null
                    : EmbeddingModel.class.getPackage().getImplementationVersion();
            if (v != null && !v.isBlank()) {
                return v;
            }
        } catch (Exception ignored) {
            // Package version resolution can fail under some class loaders; fall back to the
            // constant.
        }
        return LANGCHAIN4J_VERSION_FALLBACK;
    }
}
