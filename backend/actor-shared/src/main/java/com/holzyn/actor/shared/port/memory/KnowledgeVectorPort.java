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

package com.holzyn.actor.shared.port.memory;

import com.holzyn.actor.shared.dto.memory.KnowledgeHit;

import java.util.List;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 知识库向量面契约（P135， 新增）。
 *
 * <p><b>谁提供</b>：{@code infra-ai}（向量库 + LangChain4j embedding 工厂 + RAG 检索）。
 * <b>谁消费</b>：agent 的知识库服务（文档 CRUD 的伴生动作：向量化、清索引、按向量检索）。</p>
 *
 * <p><b>为什么必须是端口而不是「让 agent 直接拿 VectorStoreService」</b>：那条路会把
 * {@code dev.langchain4j} 的 {@code Embedding}/{@code TextSegment}/{@code EmbeddingModel}
 * 三个类型泄进业务模块，而「换 embedding 供应商/换向量库」本是 AI 基础设施内部的事。
 * 端口只保留四个业务动作：能不能向量化、向量化一份文档、这份文档有几个块、删掉这份文档的块，
 * 外加一条检索。分块（chunk）与元数据组装留在 agent（那是文档语义），向量与批处理留在 infra-ai。</p>
 *
 * <p><b>为什么 {@code vectorize} 返回 token 数</b>：embedding 只消耗输入 token，用量记账的
 * 唯一数字就是它；返回 {@code int} 让调用方不必知道供应商响应结构，也不必自己再估一次。</p>
 *
 * <p><b>审计归属</b>：一次向量化 = 一条 {@code scene=embedding} 独立追踪 + 一条用量记录。
 * 这两件事由提供方在 {@code vectorize} 内完成（提供方是唯一知道真实 token 数的地方），
 * 调用方不再重复记账——重复记会让同一批 token 在用量表里出现两次。</p>
 *
 * <p><b>事务语义</b>：全部方法禁止在事务内调用（含 embedding AI 调用，AGENTS.md §8.1.1）。</p>
 */
@FrozenApi(since = "1.2.0", owner = "infra-ai", status = FrozenApi.Status.DRAFT,
        note = "R3-B13 新增：知识库向量面（LangChain4j 类型不出 infra-ai）")
public interface KnowledgeVectorPort {

    /**
     * 当前用户/项目是否配置了可用的 embedding 供应商。
     *
     * @param userId 归属用户 ID
     *
     * @param projectId 项目 ID
     *
     * @return true=已配置（向量化与向量检索可用）
     */
    boolean embeddingAvailable(Long userId, Long projectId);

    /**
     * 把一篇文档的分块向量化并写入向量库（按 {@code docId} 覆盖旧块）。
     *
     * <p>供应商未配置时静默返回 0（与历史行为一致：文档照常落库，检索退化为文本关键词）。</p>
     *
     * @param userId 归属用户 ID（embedding 凭据归属）
     *
     * @param projectId 项目 ID
     *
     * @param docId 文档主键
     *
     * @param title 文档标题（写入块元数据，检索时回显来源）
     *
     * @param characterId 归属角色 ID（可空＝项目级知识）
     *
     * @param chunks 分块正文（顺序即块序号）
     *
     * @return 本次消耗的输入 token 数（未向量化时为 0）
     */
    int vectorize(Long userId, Long projectId, long docId, String title, Long characterId, List<String> chunks);

    /**
     * 这篇文档在向量库里的块数（用于「已向量化/未向量化」状态展示）。
     *
     * @param projectId 项目 ID
     *
     * @param docId 文档主键
     *
     * @return 块数（未向量化为 0）
     */
    int chunkCount(long projectId, long docId);

    /**
     * 删除这篇文档的全部向量块（文档删除/重索引前调用）。
     *
     * @param projectId 项目 ID
     *
     * @param docId 文档主键
     */
    void removeDoc(long projectId, long docId);

    /**
     * 向量检索（query 经 embedding 后按相似度取 topK）。
     *
     * @param userId 归属用户 ID（embedding 凭据归属）
     *
     * @param projectId 项目 ID
     *
     * @param characterId 归属角色（可空＝不限角色）
     *
     * @param query 查询文本
     *
     * @param topK 返回条数上限
     *
     * @return 命中列表（按相似度降序；未配置 embedding 时返回空列表，永不 {@code null}）
     */
    List<KnowledgeHit> search(Long userId, long projectId, Long characterId, String query, int topK);
}
