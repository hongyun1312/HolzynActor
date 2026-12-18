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

package com.holzyn.actor.domain.agent.plugin;

import com.holzyn.actor.domain.knowledge.entity.ActorKnowledgeDoc;
import com.holzyn.actor.domain.knowledge.repository.ActorKnowledgeDocRepository;
import com.holzyn.actor.domain.knowledge.service.CharacterKnowledgeCardSyncService;
import com.holzyn.actor.domain.knowledge.service.KnowledgeRetrievalService;
import com.holzyn.actor.shared.dto.memory.KnowledgeDocBrief;
import com.holzyn.actor.shared.dto.memory.KnowledgeDocView;
import com.holzyn.actor.shared.dto.memory.KnowledgeHit;
import com.holzyn.actor.shared.port.memory.CharacterKnowledgePort;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.domain.PageRequest;

import java.util.ArrayList;
import java.util.List;

/**
 * {@link CharacterKnowledgePort} 的过渡实现（P119， 新增； 随 knowledge 构件收口）。
 *
 * <p><b>为什么按项目查全量再过滤角色</b>：知识文档表只有 {@code (project_id)} 单列索引，
 * 没有 {@code (project_id, character_id)} 复合索引；仓储只提供
 * {@code findByProjectIdOrderByIdAsc}。在这里加一条仓储方法当然更快，但那要动知识构件的
 * 表访问面，而本批的目标是<b>去掉 growth 对知识的实体依赖</b>，不是给知识加查询。
 * 一个项目下的知识文档是「每角色两三篇」，量级与原先调用方自己做的过滤完全一样。</p>
 *
 * <p><b>为什么 {@code docsOf} 吞异常返回空列表</b>：调用方是人格渲染的投影段，
 * 知识表读失败只该让这一段落空（提示词少一段「知识领域」），不该让整个人格渲染失败。
 * 原实现（{@code PersonaProjectionService}）也是这么吞的，语义保持一致。</p>
 *
 * <p><b>为什么同步人物知识卡也放这里</b>：那条调用带 AI 向量化，必须是「事务提交后异步」。
 * growth 侧只负责在 afterCommit 时调一下，线程池与向量化细节留在知识模块内。</p>
 *
 * <p><b>事务语义</b>：适配器自己不开事务（§5.4 T2）。{@code upsertDoc} 复用仓储默认的
 * 单条 save 语义；{@code syncCharacterCard} 含 AI，调用方保证在事务外调用。</p>
 */
public class CharacterKnowledgePortAdapter implements CharacterKnowledgePort {

    /** 知识文档仓储（可空：裁剪装配下读退化为空、写为 no-op） */
    private final ActorKnowledgeDocRepository docRepository;

    /** 人物知识卡同步服务（可空：缺席时同步为 no-op） */
    private final CharacterKnowledgeCardSyncService cardSyncService;

    /** 知识检索服务（可空：缺席时 {@code search} 返回空列表） */
    private final KnowledgeRetrievalService retrievalService;

    /**
     * 构造。
     *
     * @param docRepositoryProvider 知识文档仓储（可能不存在）
     *
     * @param cardSyncProvider 人物知识卡同步服务（可能不存在）
     */
    public CharacterKnowledgePortAdapter(ObjectProvider<ActorKnowledgeDocRepository> docRepositoryProvider,
                                         ObjectProvider<CharacterKnowledgeCardSyncService> cardSyncProvider,
                                         ObjectProvider<KnowledgeRetrievalService> retrievalServiceProvider) {
        this.docRepository = docRepositoryProvider.getIfAvailable();
        this.cardSyncService = cardSyncProvider.getIfAvailable();
        this.retrievalService = retrievalServiceProvider.getIfAvailable();
    }

    @Override
    public List<KnowledgeDocView> docsOf(long projectId, long characterId) {
        if (docRepository == null) {
            return List.of();
        }
        List<ActorKnowledgeDoc> docs;
        try {
            docs = docRepository.findByProjectIdOrderByIdAsc(projectId);
        } catch (RuntimeException e) {
            return List.of();
        }
        if (docs == null || docs.isEmpty()) {
            return List.of();
        }
        List<KnowledgeDocView> views = new ArrayList<>();
        for (ActorKnowledgeDoc doc : docs) {
            if (doc == null || doc.getTitle() == null) {
                continue;
            }
            if (!Long.valueOf(characterId).equals(doc.getCharacterId())) {
                continue;
            }
            views.add(new KnowledgeDocView(doc.getTitle(), doc.getContent()));
        }
        return views;
    }

    @Override
    public void upsertDoc(long projectId, long characterId, String title, String content) {
        if (docRepository == null || title == null) {
            return;
        }
        List<ActorKnowledgeDoc> existing;
        try {
            existing = docRepository.findByProjectIdOrderByIdAsc(projectId);
        } catch (RuntimeException e) {
            return;
        }
        ActorKnowledgeDoc existingDoc = null;
        if (existing != null) {
            for (ActorKnowledgeDoc doc : existing) {
                if (doc != null && Long.valueOf(characterId).equals(doc.getCharacterId())
                        && title.equals(doc.getTitle())) {
                    existingDoc = doc;
                    break;
                }
            }
        }
        ActorKnowledgeDoc doc = existingDoc == null ? new ActorKnowledgeDoc() : existingDoc;
        doc.setProjectId(projectId);
        doc.setCharacterId(characterId);
        doc.setTitle(title);
        doc.setContent(content);
        doc.setStatus(1);
        docRepository.save(doc);
    }

    @Override
    public void syncCharacterCard(Long userId, Long projectId, Long characterId) {
        if (cardSyncService == null) {
            return;
        }
        cardSyncService.syncCharacterKnowledgeCard(userId, projectId, characterId);
    }

    @Override
    public boolean isCharacterCard(String title) {
        return CharacterKnowledgeCardSyncService.TITLE_CARD.equals(title);
    }

    @Override
    public List<KnowledgeHit> search(Long userId, Long projectId, Long characterId, String query, int topK) {
        if (retrievalService == null || projectId == null || query == null || query.isBlank()) {
            return List.of();
        }
        try {
            List<KnowledgeHit> hits = retrievalService.search(userId, projectId, characterId, query, topK);
            return hits == null ? List.of() : hits;
        } catch (RuntimeException e) {
            // 检索失败只该让「知识参考」段落空，不该让整轮对话装配失败（与 legacy 的吞法一致）。
            return List.of();
        }
    }

    /**
     * 全项目关键字检索（新增：ops 全局搜索的「知识」分组）。
     *
     * <p><b>为什么用仓储的 {@code searchByKeyword} 而不是 {@code retrievalService}</b>：
     * 全局搜索要的是「用户输入了这个词」的子串命中（标题或正文 LIKE），
     * 而检索服务给的是按相关度打分的 RAG 片段——两者排序口径不同，混用会让
     * 「搜不到」与「召回不到」变成同一个现象。仓储的覆盖索引查询正好是这个语义。</p>
     *
     * <p>吞异常返回空列表：知识表读失败只该让搜索少一组结果（与 {@link #docsOf} 同口径）。</p>
     */
    @Override
    public List<KnowledgeDocBrief> searchDocs(long projectId, String keyword, int limit) {
        if (docRepository == null || keyword == null || keyword.isBlank()) {
            return List.of();
        }
        int cap = limit <= 0 ? 8 : limit;
        List<ActorKnowledgeDoc> docs;
        try {
            docs = docRepository.searchByKeyword(projectId, keyword, PageRequest.of(0, cap));
        } catch (RuntimeException e) {
            return List.of();
        }
        if (docs == null || docs.isEmpty()) {
            return List.of();
        }
        List<KnowledgeDocBrief> out = new ArrayList<>(docs.size());
        for (ActorKnowledgeDoc doc : docs) {
            if (doc == null) {
                continue;
            }
            out.add(new KnowledgeDocBrief(doc.getId(), doc.getCharacterId(), doc.getTitle(), doc.getContent()));
        }
        return out;
    }
}
