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

package com.holzyn.actor.app.wiring;

import com.holzyn.actor.ai.langchain4j.DynamicEmbeddingModelFactory;
import com.holzyn.actor.domain.debug.service.AiCallTrace;
import com.holzyn.actor.domain.debug.service.AiCallTraceService;
import com.holzyn.actor.domain.settings.service.ModelApiService;
import com.holzyn.actor.shared.dto.ai.AiChatRequest;
import com.holzyn.actor.shared.dto.ai.AiProviderConfig;
import com.holzyn.actor.shared.dto.ai.AiUsageRecord;
import com.holzyn.actor.shared.port.ai.EmbeddingPort;
import com.holzyn.actor.shared.port.UsageMeter;
import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.output.Response;
import lombok.extern.slf4j.Slf4j;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Transitional implementation of EmbeddingPort that moves the sixty lines of LangChain4j calls out of
 * MemoryVectorService into this class.
 *
 * The per-text cache moved here as well, because its key is the provider id, the model name, and the text, and the
 * provider and model name can only be read on the side that can resolve the configuration. Keeping the cache in
 * the memory module would mean resolving the configuration there, passing it in, and letting the contract carry
 * two extra parameters while each consumer, memory, knowledge, and assistant, built its own cache. Here, one call
 * hits a cache shared by all three.
 *
 * A failure only warns instead of throwing, because vectors are an optional enhancement and a missing provider is
 * the normal state of a default installation.
 *
 * The configuration keys stay holzyn.actor.memory.vector.*. Both switches historically belong to the memory
 * module, and renaming them would break the existing yml files and validation tests. Moving to the implementation
 * side changes only who reads them, not what they are called, until decides which domain owns them.
 */
@Slf4j
public class EmbeddingPortAdapter implements EmbeddingPort {

    /** Resolves the embedding provider, preferring the user level and falling back to the project default. */
    private final ModelApiService modelApiService;

    /** Dynamic embedding model factory that rebuilds lazily when the configuration changes. */
    private final DynamicEmbeddingModelFactory embeddingModelFactory;

    /** AI call tracing for scene=embedding. */
    private final AiCallTraceService aiCallTraceService;

    /** Usage accounting. */
    private final UsageMeter usageMeter;

    /** Switch for reusing the vector of identical text. */
    private final boolean textCacheEnabled;

    /** Capacity bound of the reuse cache; the whole cache is cleared once the bound is exceeded. */
    private final int textCacheMax;

    /** Cache from text to vector, keyed by provider id, model, and text. */
    private final Map<String, float[]> textVectorCache = new ConcurrentHashMap<>();

    /** Number of reuse hits. */
    private final AtomicLong textCacheHits = new AtomicLong();

    /** Number of real embedding calls. */
    private final AtomicLong embedCalls = new AtomicLong();

    /**
     * Creates the adapter with the model API service, the dynamic embedding model factory, the trace service, the
     * usage meter, the text reuse switch, and the reuse cache bound.
     */
    public EmbeddingPortAdapter(ModelApiService modelApiService,
                                DynamicEmbeddingModelFactory embeddingModelFactory,
                                AiCallTraceService aiCallTraceService,
                                UsageMeter usageMeter,
                                boolean textCacheEnabled,
                                int textCacheMax) {
        this.modelApiService = modelApiService;
        this.embeddingModelFactory = embeddingModelFactory;
        this.aiCallTraceService = aiCallTraceService;
        this.usageMeter = usageMeter;
        this.textCacheEnabled = textCacheEnabled;
        this.textCacheMax = textCacheMax;
    }

    @Override
    public float[] embed(Long userId, Long projectId, String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        Long uid = userId == null ? 1L : userId;
        try {
            AiProviderConfig cfg = modelApiService.resolveEmbeddingProvider(uid, projectId);
            if (cfg == null) {
                return null;
            }
            // 1. Text reuse: the same provider, model, and text reuse the stored vector and skip the
            // embedding call entirely.
            String cacheKey = textCacheEnabled ? (cfg.id() + "|" + cfg.model() + "|" + text) : null;
            if (cacheKey != null) {
                float[] cached = textVectorCache.get(cacheKey);
                if (cached != null) {
                    textCacheHits.incrementAndGet();
                    return cached;
                }
            }
            long startMs = System.currentTimeMillis();
            AiCallTrace trace = aiCallTraceService.beginScene(projectId, "embedding");
            try {
                trace.setBaseUrl(cfg.baseUrl());
                trace.setStream(false);
                EmbeddingModel model = embeddingModelFactory.get(cfg);
                Response<Embedding> resp = model.embed(text);
                Embedding emb = resp == null ? null : resp.content();
                if (emb == null || emb.vector() == null) {
                    throw new IllegalStateException("embedding 响应为空");
                }
                embedCalls.incrementAndGet();
                int prompt = resp.tokenUsage() == null || resp.tokenUsage().inputTokenCount() == null
                        ? 0 : resp.tokenUsage().inputTokenCount();
                trace.fillMessages(new AiChatRequest(null, List.of(
                        new AiChatRequest.ChatMessage("system",
                                "Embedding 供应商：" + cfg.baseUrl() + " 模型=" + cfg.model()),
                        new AiChatRequest.ChatMessage("user", text)), null, null));
                trace.markSuccess("向量化：维度 " + emb.dimension(), cfg.model(), prompt, 0, 0, 0, cfg.id());
                usageMeter.record(new AiUsageRecord(uid, projectId, null, null, cfg.model(), "embedding",
                        prompt, 0, 0, 0, (int) (System.currentTimeMillis() - startMs)));
                logAiCall(trace);
                // 2. Store the vector for reuse by identical text later; the whole cache is cleared at the
                // bound to prevent unbounded growth.
                if (cacheKey != null) {
                    if (textVectorCache.size() >= Math.max(1, textCacheMax)) {
                        textVectorCache.clear();
                    }
                    textVectorCache.put(cacheKey, emb.vector());
                }
                return emb.vector();
            } catch (Exception e) {
                trace.markFailure(e);
                logAiCall(trace);
                log.warn("[向量化] embedding 失败（零阻断，调用方回退纯文本）: project={} : {}",
                        projectId, e.getMessage());
                return null;
            } finally {
                aiCallTraceService.end(trace);
            }
        } catch (Exception e) {
            log.warn("[向量化] embedding 调用异常（零阻断）: project={} : {}", projectId, e.getMessage());
            return null;
        }
    }

    /**
     * Writes the live log line under the same rule as KnowledgeVectorizerService.
     */
    private void logAiCall(AiCallTrace trace) {
        String status = trace.isDegraded() ? "degraded" : trace.getStatus();
        String err = trace.getErrorMessage() == null ? "" : " 错误=" + trace.getErrorMessage();
        log.info("[AI调用] scene=embedding project={} model={} 状态={} tokens={}/{} 耗时={}ms{}",
                trace.getProjectId(), trace.getModel() == null ? "-" : trace.getModel(), status,
                trace.getTokenIn(), trace.getTokenOut(), trace.getDurationMs(), err);
    }

    /**
     * Returns the number of cache hits, one of the two observability values of the former
     * MemoryVectorService.vectorStats.
     *
     * It is deliberately kept out of the contract because no production code reads it and only a diagnostic page
     * does. Its final shape can be decided once a second reader appears.
     */
    public long textCacheHits() {
        return textCacheHits.get();
    }

    /**
     * Returns the number of real embedding calls made.
     */
    public long embedCalls() {
        return embedCalls.get();
    }
}
