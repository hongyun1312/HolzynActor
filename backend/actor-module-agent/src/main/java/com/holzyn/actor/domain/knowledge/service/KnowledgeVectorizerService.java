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

package com.holzyn.actor.domain.knowledge.service;

import com.holzyn.actor.shared.port.memory.KnowledgeVectorPort;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 知识入库向量化服务（AI 接入层重构，方案《AI接入层重构_SpringAI_LangChain4j_技术方案》§9）。
 *
 * <p><b>职责</b>：替代旧 {@code KnowledgeRetrievalService.buildEmbeddedChunks} 的入库路径——
 * ① 分块（复用 {@link KnowledgeChunker} 中文分块，避免检索质量回退）；
 * ② 交给 {@link KnowledgeVectorPort} 批量向量化并写入向量库；
 * ③ 入库完成后让检索缓存失效（知识库是检索的唯一输入，一变就得让旧答案作废）。</p>
 *
 * <p><b> 后的边界</b>：LangChain4j 的 {@code TextSegment/Embedding/EmbeddingModel}、
 * 分批与批大小、{@code scene=embedding} 独立 trace、用量记账全部下沉到端口实现（infra-ai 侧）。
 * 本类只保留三件**文档语义**的事：要不要向量化、怎么分块、缓存何时失效。
 * 这么切的原因很直接——分块属知识库（文档怎么切是业务），向量化属 AI 基础设施（怎么调供应商是技术），
 * 两者混在一起时，换 embedding 供应商要动业务类，改分块策略要动基础设施构件。</p>
 *
 * <p><b>降级语义</b>（对齐旧 buildEmbeddedChunks）：embedding 供应商未配置 → 直接返回（无向量，静默）；
 * 向量化/落库任一步失败 → 端口内部 WARN 并返回 0（文档无向量，检索走文本降级，不阻断业务）。</p>
 *
 * <p><b>事务</b>：本方法含 embedding AI 调用，禁止在事务内调用（AGENTS.md §8.1.1）。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class KnowledgeVectorizerService {

    /** 向量化端口（LangChain4j 类型不出 infra-ai 构件）。 */
    private final KnowledgeVectorPort vectorPort;

    /**
     * 检索结果缓存失效钩子（抓修：知识库是检索结果的唯一输入，一变就得让旧答案作废；
     * 字段注入保持构造器不变，null=未装配跳过）
     */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private KnowledgeRetrievalService retrievalService;

    /** 知识库变更后使检索缓存失效（隔离异常：缓存问题绝不阻断入库主流程）。 */
    private void invalidateRetrievalCache(Long projectId) {
        if (retrievalService == null) {
            return;
        }
        try {
            retrievalService.invalidate(projectId);
        } catch (Exception e) {
            log.warn("[知识库] 检索缓存失效失败（忽略，走 TTL 兜底）: project={} : {}", projectId, e.getMessage());
        }
    }

    /**
     * 向量化一份知识文档。
     *
     * @param userId 归属用户 ID（embedding 凭据归属）
     *
     * @param projectId 项目 ID
     *
     * @param docId 文档主键（向量库按此替换/删除）
     *
     * @param title 文档标题（写入向量元数据）
     *
     * @param characterId 角色级归属（可空=项目级；写入向量元数据）
     *
     * @param content 文档全文
     */
    public void vectorize(Long userId, Long projectId, Long docId, String title, Long characterId, String content) {
        // ① 未配置 embedding 供应商：走文本检索降级（与旧路径一致，不产生 trace/用量）
        if (!vectorPort.embeddingAvailable(userId, projectId)) {
            invalidateRetrievalCache(projectId);
            return;
        }
        // ② 中文分块（文档语义留在本域）
        List<String> chunks = KnowledgeChunker.chunk(content, KnowledgeChunker.CHUNK_SIZE, KnowledgeChunker.CHUNK_OVERLAP);
        if (chunks.isEmpty()) {
            invalidateRetrievalCache(projectId);
            return;
        }
        try {
            // ③ 向量化 + 写向量库 + 独立 trace/用量（全在端口实现内）
            vectorPort.vectorize(userId, projectId, docId, title, characterId, chunks);
        } finally {
            // ④ 入库完成（或失败但文档已落库）→ 检索缓存必须失效：知识库变了，旧答案不得再复用
            invalidateRetrievalCache(projectId);
        }
    }

    /**
     * 移除某文档的向量。
     *
     * @param projectId 项目 ID
     *
     * @param docId 文档主键
     */
    public void removeDoc(Long projectId, Long docId) {
        vectorPort.removeDoc(projectId, docId);
        invalidateRetrievalCache(projectId);
    }
}
