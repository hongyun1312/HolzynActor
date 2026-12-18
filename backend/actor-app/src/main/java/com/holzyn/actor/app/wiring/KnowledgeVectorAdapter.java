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
import com.holzyn.actor.ai.langchain4j.RagSearchService;
import com.holzyn.actor.ai.langchain4j.VectorStoreService;
import com.holzyn.actor.domain.debug.service.AiCallTrace;
import com.holzyn.actor.domain.debug.service.AiCallTraceService;
import com.holzyn.actor.shared.dto.ai.AiChatRequest;
import com.holzyn.actor.shared.dto.ai.AiProviderConfig;
import com.holzyn.actor.shared.dto.ai.AiUsageRecord;
import com.holzyn.actor.shared.dto.memory.KnowledgeHit;
import com.holzyn.actor.shared.port.platform.AiProviderPort;
import com.holzyn.actor.shared.port.memory.KnowledgeVectorPort;
import com.holzyn.actor.shared.port.UsageMeter;
import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.output.Response;
import dev.langchain4j.model.output.TokenUsage;
import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Transitional implementation of KnowledgeVectorPort that carries the agent knowledge base into the
 * infra-ai vector store.
 *
 * It lives in the legacy tree because the implementation constructs the LangChain4j TextSegment and Embedding
 * types directly and calls EmbeddingModel.embedAll, and those types must not enter the contract. Once moves
 * the transition package into its proper place, this class becomes the plugin implementation of the infra-ai
 * artifact.
 *
 * Behaviour is equivalent to KnowledgeVectorizerService: resolving the provider, embedding in batches,
 * replacing by docId, and recording a separate scene=embedding trace together with usage accounting. One
 * difference remains: chunking stays with the caller, because KnowledgeChunker is document semantics that
 * belongs to the agent knowledge service, so this class receives chunks that are already split. The batch size
 * still comes from the same holzyn.actor.embedding.batch-size key.
 *
 * Auditing belongs here because this is the only place that knows the real token counts; recording them again
 * at the call site would count the same tokens twice in the usage table. The trace row is closed here as well,
 * and beginScene does not associate with the trace of the calling thread, matching the earlier
 * Router.embedding behaviour.
 *
 * Transactions: this class opens none (T2) and performs embedding AI calls, so callers must invoke it outside a
 * transaction.
 */
@Slf4j
public class KnowledgeVectorAdapter implements KnowledgeVectorPort {

    /** Default batch size, kept within the per-request input limit of the provider, which is at most 10 for models such as doubao-embedding. */
    private static final int DEFAULT_BATCH_SIZE = 10;

    private final AiProviderPort providerPort;

    private final DynamicEmbeddingModelFactory embeddingModelFactory;

    private final VectorStoreService vectorStoreService;

    private final RagSearchService ragSearchService;

    private final AiCallTraceService traceService;

    private final UsageMeter usageMeter;

    /** Maximum number of inputs per embedding batch, read from holzyn.actor.embedding.batch-size. */
    private final int batchSize;

    /**
     * Creates the adapter with the provider port, the dynamic embedding model factory, the vector store, the
     * RAG search service, the trace service, the usage meter, and the batch size, where a value of zero or less
     * means the default of 10.
     */
    public KnowledgeVectorAdapter(AiProviderPort providerPort,
                                  DynamicEmbeddingModelFactory embeddingModelFactory,
                                  VectorStoreService vectorStoreService,
                                  RagSearchService ragSearchService,
                                  AiCallTraceService traceService,
                                  UsageMeter usageMeter,
                                  int batchSize) {
        this.providerPort = providerPort;
        this.embeddingModelFactory = embeddingModelFactory;
        this.vectorStoreService = vectorStoreService;
        this.ragSearchService = ragSearchService;
        this.traceService = traceService;
        this.usageMeter = usageMeter;
        this.batchSize = batchSize;
    }

    @Override
    public boolean embeddingAvailable(Long userId, Long projectId) {
        return configOf(userId, projectId) != null;
    }

    @Override
    public int vectorize(Long userId, Long projectId, long docId, String title, Long characterId,
                         List<String> chunks) {
        if (chunks == null || chunks.isEmpty()) {
            return 0;
        }
        AiProviderConfig cfg = configOf(userId, projectId);
        if (cfg == null) {
            // No embedding provider is configured, so matching the earlier behaviour, no trace and no usage
            // are produced and retrieval degrades to keyword search.
            return 0;
        }
        long startMs = System.currentTimeMillis();
        // A separate scene=embedding trace under the same rule as the earlier Router.embedding: beginScene
        // does not associate the AiCallContext.
        AiCallTrace trace = traceService.beginScene(projectId, "embedding");
        try {
            trace.setBaseUrl(cfg.baseUrl());
            trace.setStream(false);
            EmbeddingModel model = embeddingModelFactory.get(cfg);
            List<TextSegment> segments = toSegments(projectId, docId, title, characterId, chunks);
            BatchResult batchResult = embedAllBatched(model, segments);
            List<Embedding> embeddings = batchResult.embeddings();
            int prompt = batchResult.inputTokens();
            vectorStoreService.addChunks(projectId, docId, title, characterId, segments, embeddings);
            trace.setInputSummary("embedding 供应商: " + cfg.baseUrl() + " 模型=" + cfg.model()
                    + "；输入" + segments.size() + "段文本（" + batchResult.batches() + " 批）");
            trace.fillMessages(new AiChatRequest(null, List.of(
                    new AiChatRequest.ChatMessage("system",
                            "Embedding 供应商：" + cfg.baseUrl() + " 模型=" + cfg.model()),
                    new AiChatRequest.ChatMessage("user", String.join("\n", chunks))), null, null));
            trace.markSuccess("已生成 " + embeddings.size() + " 条向量（维度 "
                            + (embeddings.isEmpty() ? 0 : embeddings.get(0).dimension()) + "）",
                    cfg.model(), prompt, 0, 0, 0, cfg.id());
            usageMeter.record(new AiUsageRecord(userId, projectId, null, null, cfg.model(),
                    "embedding", prompt, 0, 0, 0, (int) (System.currentTimeMillis() - startMs)));
            logAiCall(trace);
            return prompt;
        } catch (Exception e) {
            trace.markFailure(e);
            logAiCall(trace);
            log.warn("LangChain4j embedding 生成失败，降级文本检索（该文档无向量）: {}", e.getMessage());
            return 0;
        } finally {
            traceService.end(trace);
        }
    }

    @Override
    public int chunkCount(long projectId, long docId) {
        return vectorStoreService.docChunkCount(projectId, docId);
    }

    @Override
    public void removeDoc(long projectId, long docId) {
        vectorStoreService.removeDoc(projectId, docId);
    }

    @Override
    public List<KnowledgeHit> search(Long userId, long projectId, Long characterId, String query, int topK) {
        if (query == null || query.isBlank() || ragSearchService == null) {
            return List.of();
        }
        List<KnowledgeHit> hits = ragSearchService.search(userId, projectId, characterId, query, topK);
        return hits == null ? List.of() : hits;
    }

    /** Resolves the provider, returning null when no embedding model is configured. */
    private AiProviderConfig configOf(Long userId, Long projectId) {
        if (providerPort == null) {
            return null;
        }
        return providerPort.embeddingProvider(userId, projectId);
    }

    /** Batch embedding result, returned locally so that shared instance fields cannot cross-talk under concurrency. */
    private record BatchResult(List<Embedding> embeddings, int inputTokens, int batches) {
    }

    /**
     * Embeds the segments in batches and merges the results.
     *
     * A single embedAll call exceeds the per-request input limit of the provider on large documents, measured as
     * "Embeddings API input limit exceeded: max 10, got 82" for 82 chunks, so the segments are split by the
     * configured batch size and the vectors and usage accumulate in order. A failure in one batch degrades the
     * whole call, which leaves the semantics unchanged.
     */
    private BatchResult embedAllBatched(EmbeddingModel model, List<TextSegment> segments) {
        int size = this.batchSize > 0 ? this.batchSize : DEFAULT_BATCH_SIZE;
        List<Embedding> all = new ArrayList<>(segments.size());
        int totalInputTokens = 0;
        int batches = 0;
        for (int from = 0; from < segments.size(); from += size) {
            int to = Math.min(segments.size(), from + size);
            List<TextSegment> batch = segments.subList(from, to);
            Response<List<Embedding>> resp = model.embedAll(batch);
            List<Embedding> embs = resp.content();
            if (embs == null || embs.size() != batch.size()) {
                throw new IllegalStateException("embedding 响应数量与请求不一致（期望 " + batch.size()
                        + "，实际 " + (embs == null ? 0 : embs.size()) + "）");
            }
            all.addAll(embs);
            TokenUsage tu = resp.tokenUsage();
            int inputTokens = tu == null || tu.inputTokenCount() == null ? 0 : tu.inputTokenCount();
            int totalTokens = tu == null || tu.totalTokenCount() == null ? inputTokens : tu.totalTokenCount();
            totalInputTokens += totalTokens > 0 ? totalTokens : inputTokens;
            batches++;
        }
        return new BatchResult(all, totalInputTokens, batches);
    }

    /**
     * Converts chunk texts into TextSegments carrying the metadata projectId, characterId, docId, title, and
     * chunkIndex.
     */
    private static List<TextSegment> toSegments(Long projectId, Long docId, String title,
                                                Long characterId, List<String> chunks) {
        List<TextSegment> segments = new ArrayList<>(chunks.size());
        for (int i = 0; i < chunks.size(); i++) {
            Map<String, Object> meta = new HashMap<>();
            meta.put(VectorStoreService.META_PROJECT_ID, String.valueOf(projectId));
            if (characterId != null) {
                meta.put(VectorStoreService.META_CHARACTER_ID, String.valueOf(characterId));
            }
            meta.put(VectorStoreService.META_DOC_ID, String.valueOf(docId));
            meta.put(VectorStoreService.META_TITLE, title == null ? "" : title);
            meta.put(VectorStoreService.META_CHUNK_INDEX, i);
            segments.add(TextSegment.from(chunks.get(i), dev.langchain4j.data.document.Metadata.from(meta)));
        }
        return segments;
    }

    /**
     * Writes the live log line with the same INFO summary as the earlier Router.embedding: scene, project,
     * model, status, tokens, and elapsed time.
     */
    private void logAiCall(AiCallTrace trace) {
        String status = trace.isDegraded() ? "degraded" : trace.getStatus();
        String err = trace.getErrorMessage() == null ? "" : " 错误=" + trace.getErrorMessage();
        log.info("[AI调用] scene=embedding project={} char={} model={} 状态={} tokens={}/{} 耗时={}ms{}",
                trace.getProjectId(), trace.getCharacterId(),
                trace.getModel() == null ? "-" : trace.getModel(), status,
                trace.getTokenIn(), trace.getTokenOut(), trace.getDurationMs(), err);
    }
}
