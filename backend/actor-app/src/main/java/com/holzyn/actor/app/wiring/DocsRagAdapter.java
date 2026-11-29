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
import com.holzyn.actor.ai.langchain4j.VectorStoreService;
import com.holzyn.actor.domain.settings.service.ModelApiService;
import com.holzyn.actor.shared.dto.AiProviderConfig;
import com.holzyn.actor.shared.dto.DocsHit;
import com.holzyn.actor.shared.port.DocsRagPort;
import dev.langchain4j.data.document.Metadata;
import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.output.Response;
import dev.langchain4j.model.output.TokenUsage;
import dev.langchain4j.store.embedding.EmbeddingSearchRequest;
import dev.langchain4j.store.embedding.filter.MetadataFilterBuilder;
import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * {@link DocsRagPort} 的过渡实现：platform 的文档切片 → infra-ai 的向量库。
 *
 * <p><b>为什么住在 legacy</b>：实现要直接操作 LangChain4j 的 {@code TextSegment/Embedding} 与
 * {@code InMemoryEmbeddingStore}，这些类型不许进契约；R7 把 {@code transition} 包归位到
 * infra-ai 构件后，本类就是该构件的 {@code plugin/} 实现。</p>
 *
 * <p><b>行为等价</b>：与迁移前 {@code DocsKnowledgeIndexer/AssistantDocsRagService} 里的
 * 「解析供应商 → 逐切片 embedding → 按 docId 替换 → 元数据过滤检索」逐行同源；
 * 唯一差异是查询向量缓存从消费方搬到了实现侧（同一进程、同一供应商键，命中面不变）。</p>
 */
@Slf4j
public class DocsRagAdapter implements DocsRagPort {

    /** 查询向量复用缓存（文本 + 供应商键 → 向量；防同一 query 反复 embedding）。 */
    private static final int QUERY_CACHE_MAX = 2000;

    private final ModelApiService modelApiService;

    private final DynamicEmbeddingModelFactory embeddingModelFactory;

    private final VectorStoreService vectorStoreService;

    /** 查询向量缓存（键 = providerId|model|query）。 */
    private final Map<String, Embedding> queryVectorCache = new ConcurrentHashMap<>();

    /**
     * 构造。
     *
     * @param modelApiService 设置域模型 API 服务（供应商解析）
     *
     * @param embeddingModelFactory 动态 embedding 模型工厂
     *
     * @param vectorStoreService 向量库
     */
    public DocsRagAdapter(ModelApiService modelApiService, DynamicEmbeddingModelFactory embeddingModelFactory,
                          VectorStoreService vectorStoreService) {
        this.modelApiService = modelApiService;
        this.embeddingModelFactory = embeddingModelFactory;
        this.vectorStoreService = vectorStoreService;
    }

    @Override
    public boolean available(Long userId, Long projectId) {
        return configOf(userId, projectId) != null;
    }

    @Override
    public long count(long projectId) {
        return vectorStoreService.count(projectId);
    }

    @Override
    public void removeProject(long projectId) {
        vectorStoreService.removeProject(projectId);
    }

    @Override
    public void removeDoc(long projectId, long docId) {
        vectorStoreService.removeDoc(projectId, docId);
    }

    @Override
    public int replaceDoc(Long userId, long projectId, long docId, String title, List<String> segments) {
        if (segments == null || segments.isEmpty()) {
            vectorStoreService.removeDoc(projectId, docId);
            return 0;
        }
        AiProviderConfig cfg = configOf(userId, projectId);
        if (cfg == null) {
            return 0;
        }
        List<TextSegment> textSegments = new ArrayList<>(segments.size());
        List<Embedding> embeddings = new ArrayList<>(segments.size());
        int tokens = 0;
        for (int i = 0; i < segments.size(); i++) {
            String seg = segments.get(i);
            Metadata meta = new Metadata();
            meta.put(VectorStoreService.META_PROJECT_ID, String.valueOf(projectId));
            meta.put(VectorStoreService.META_DOC_ID, String.valueOf(docId));
            meta.put(VectorStoreService.META_TITLE, title == null ? ("doc-" + docId) : (title + " §" + (i + 1)));
            textSegments.add(new TextSegment(seg, meta));
            try {
                EmbeddingModel model = embeddingModelFactory.get(cfg);
                Response<Embedding> resp = model.embed(seg);
                Embedding emb = resp == null ? null : resp.content();
                if (emb == null) {
                    // 与迁移前一致：任一切片失败则整篇不落向量（关键词检索仍可用）
                    log.warn("[docs向量] 切片 embedding 为空，跳过该文档向量：docId={} slice={}", docId, i);
                    return 0;
                }
                embeddings.add(emb);
                TokenUsage usage = resp.tokenUsage();
                if (usage != null && usage.inputTokenCount() != null) {
                    tokens += Math.max(0, usage.inputTokenCount());
                }
            } catch (Exception e) {
                log.warn("[docs向量] 切片 embedding 失败，跳过该文档向量：docId={} slice={}：{}",
                        docId, i, e.getMessage());
                return 0;
            }
        }
        vectorStoreService.addChunks(projectId, docId, title, null, textSegments, embeddings);
        return tokens;
    }

    @Override
    public List<DocsHit> search(Long userId, long projectId, String query, int topK) {
        if (query == null || query.isBlank()) {
            return List.of();
        }
        AiProviderConfig cfg = configOf(userId, projectId);
        if (cfg == null) {
            return List.of();
        }
        Embedding queryVec = queryVector(cfg, query.trim());
        if (queryVec == null) {
            return List.of();
        }
        int limit = topK <= 0 ? 5 : topK;
        EmbeddingSearchRequest request = EmbeddingSearchRequest.builder()
                .queryEmbedding(queryVec)
                .maxResults(Math.max(1, limit * 3))
                .minScore(0.0)
                .filter(MetadataFilterBuilder.metadataKey(VectorStoreService.META_PROJECT_ID)
                        .isEqualTo(String.valueOf(projectId)))
                .build();
        List<DocsHit> hits = new ArrayList<>();
        for (var match : vectorStoreService.storeFor(projectId).search(request).matches()) {
            if (match == null || match.embedded() == null) {
                continue;
            }
            TextSegment seg = match.embedded();
            Metadata meta = seg.metadata();
            String title = meta == null ? null : meta.getString(VectorStoreService.META_TITLE);
            hits.add(new DocsHit(seg.text() == null ? "" : seg.text(), title,
                    match.score() == null ? 0.0 : match.score()));
        }
        hits.sort(Comparator.comparingDouble(DocsHit::score).reversed());
        return hits.size() > limit ? List.copyOf(hits.subList(0, limit)) : List.copyOf(hits);
    }

    /**
     * 解析 embedding 供应商（未配置/异常一律 null：向量是可选增强）。
     *
     * @param userId 用户 ID（可空=1）
     *
     * @param projectId 项目 ID（可空）
     *
     * @return 供应商配置或 null
     */
    private AiProviderConfig configOf(Long userId, Long projectId) {
        try {
            return modelApiService.resolveEmbeddingProvider(userId == null ? 1L : userId, projectId);
        } catch (Exception e) {
            log.debug("[docs向量] embedding 供应商解析失败：{}", e.getMessage());
            return null;
        }
    }

    /**
     * 查询向量（同文本复用缓存；失败返回 null）。
     *
     * @param cfg 供应商配置
     *
     * @param query 查询文本
     *
     * @return 向量或 null
     */
    private Embedding queryVector(AiProviderConfig cfg, String query) {
        String key = cfg.id() + "|" + cfg.model() + "|" + query;
        Embedding cached = queryVectorCache.get(key);
        if (cached != null) {
            return cached;
        }
        try {
            Embedding emb = embeddingModelFactory.get(cfg).embed(query).content();
            if (emb != null && queryVectorCache.size() < QUERY_CACHE_MAX) {
                queryVectorCache.put(key, emb);
            }
            return emb;
        } catch (Exception e) {
            log.warn("[docs向量] 查询向量化失败：{}", e.getMessage());
            return null;
        }
    }
}
