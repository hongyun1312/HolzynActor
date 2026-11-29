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
import com.holzyn.actor.shared.dto.AiChatRequest;
import com.holzyn.actor.shared.dto.AiProviderConfig;
import com.holzyn.actor.shared.dto.AiUsageRecord;
import com.holzyn.actor.shared.dto.KnowledgeHit;
import com.holzyn.actor.shared.port.AiProviderPort;
import com.holzyn.actor.shared.port.KnowledgeVectorPort;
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
 * {@link KnowledgeVectorPort} 的过渡实现：agent 的知识库 → infra-ai 的向量库。
 *
 * <p><b>为什么住在 legacy</b>：实现要直接构造 LangChain4j 的 {@code TextSegment/Embedding} 并调用
 * {@code EmbeddingModel.embedAll}，这些类型不许进契约；R7 把 {@code transition} 包归位后，
 * 本类就是 infra-ai 构件的 {@code plugin/} 实现。</p>
 *
 * <p><b>行为等价</b>：与迁移前 {@code KnowledgeVectorizerService} 的「解析供应商 → 分批 embedAll →
 * 按 docId 替换 → scene=embedding 独立 trace + 用量记账」逐行同源。差异只有一处：
 * <b>分块留在调用方</b>（{@code KnowledgeChunker} 是文档语义，属 agent 的知识库服务），
 * 本类只接收分好的块；批大小仍读同一配置键 {@code holzyn.actor.embedding.batch-size}。</p>
 *
 * <p><b>为什么审计在这层</b>：真实 token 数只有这里知道；调用方再记一次就会让同一批 token
 * 在用量表里出现两次。追踪行同样在这里收口（{@code beginScene} 不关联调用线程的 trace，
 * 与旧 {@code Router.embedding} 口径一致）。</p>
 *
 * <p><b>事务</b>：本类不开事务（T2），且含 embedding AI 调用——调用方必须在事务外调用。</p>
 */
@Slf4j
public class KnowledgeVectorAdapter implements KnowledgeVectorPort {

    /** 单批默认条数（供应商单次 input 上限，如 doubao-embedding 单次≤10）。 */
    private static final int DEFAULT_BATCH_SIZE = 10;

    private final AiProviderPort providerPort;

    private final DynamicEmbeddingModelFactory embeddingModelFactory;

    private final VectorStoreService vectorStoreService;

    private final RagSearchService ragSearchService;

    private final AiCallTraceService traceService;

    private final UsageMeter usageMeter;

    /** embedding 单批最多 input 条数（{@code holzyn.actor.embedding.batch-size}）。 */
    private final int batchSize;

    /**
     * 构造。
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
     * @param batchSize 单批条数（{@code <=0} 按默认 10）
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
            // 未配置 embedding 供应商：与历史行为一致，不产生 trace/用量（检索退化为文本关键词）
            return 0;
        }
        long startMs = System.currentTimeMillis();
        // 独立 scene=embedding trace（与旧 Router.embedding 同口径：beginScene 不关联 AiCallContext）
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

    /** 供应商解析（未配置 embedding 模型时返回 null）。 */
    private AiProviderConfig configOf(Long userId, Long projectId) {
        if (providerPort == null) {
            return null;
        }
        return providerPort.embeddingProvider(userId, projectId);
    }

    /** 批量向量化结果（局部返回，避免实例字段共享状态在并发下串扰）。 */
    private record BatchResult(List<Embedding> embeddings, int inputTokens, int batches) {
    }

    /**
     * 分批调用 embedAll 并合并结果。
     *
     * <p>直接一次 {@code embedAll} 会在大文档上超出供应商单次 input 上限
     * （实测 82 块报 "Embeddings API input limit exceeded: max 10, got 82"），
     * 因此按配置批大小分批，向量与用量按序累加；单批失败整体降级（语义不变）。</p>
     *
     * @param model LangChain4j embedding 模型
     *
     * @param segments 全部分块（已带元数据）
     *
     * @return 分批结果（向量与 segments 一一对应 + 累计输入 token + 批次数）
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
     * 分块文本 → 带元数据 {@code TextSegment}（{@code {projectId, characterId, docId, title, chunkIndex}}）。
     *
     * @param projectId 项目 ID
     *
     * @param docId 文档 ID
     *
     * @param title 文档标题
     *
     * @param characterId 角色级归属（可空）
     *
     * @param chunks 分块文本
     *
     * @return TextSegment 列表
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
     * 实时日志（对齐旧 {@code Router.embedding} 的 INFO 摘要口径：scene/project/model/状态/token/耗时）。
     *
     * @param trace 本次调用 trace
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
