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

package com.holzyn.actor.shared.port.platform;

import com.holzyn.actor.shared.dto.platform.DocsHit;

import java.util.List;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 文档向量检索契约（P130）。
 *
 * <p><b>谁提供</b>：{@code infra-ai}（embedding 模型工厂 + 向量库）。<b>谁消费</b>：{@code platform}
 * 的项目文档 RAG（切片/注册表在 platform，向量与 embedding 在 infra-ai）。</p>
 *
 * <p><b>为什么切片留在 platform、向量留在这里</b>：切片规则（按 Markdown 标题切、超长章节窗口切、
 * 黑名单文件跳过）是<b>文档资产的知识</b>，跟着 docs 目录的维护者走；而「文本 → 向量 → 落库/检索」
 * 依赖 LangChain4j 与供应商配置，是 AI 基础设施。两者的接缝就是本契约的六个动词。</p>
 *
 * <p><b>为什么 {@link #search} 返回 DTO 列表而不是 JSON</b>：命中只有三个字段（正文/来源/相关度），
 * 且调用方要按相关度排序、拼来源文案——结构化返回比再解析一次 JSON 稳定。</p>
 *
 * <p><b>为什么 {@link #replaceDoc} 返回 int</b>：返回本次向量化消耗的输入 token 数（可观测口径）；
 * 实现侧失败/未配置供应商时返回 0，不抛异常——向量检索是可降级增强，降级到关键词检索是既有语义。</p>
 */
@FrozenApi(since = "1.2.0", owner = "infra-ai", status = FrozenApi.Status.DRAFT,
        note = "P130；platform 的 docs RAG 不再直连 VectorStoreService / DynamicEmbeddingModelFactory")
public interface DocsRagPort {

    /**
     * 该用户/项目是否已配置可用的 embedding 供应商（未配置时调用方只建关键词索引）。
     *
     * @param userId 用户 ID（可空=1）
     *
     * @param projectId 项目 ID（可空）
     *
     * @return true=可向量化
     */
    boolean available(Long userId, Long projectId);

    /**
     * 向量库中该「伪项目」的切片条数（状态展示用）。
     *
     * @param projectId 伪项目 ID
     *
     * @return 条数（未建库返回 0）
     */
    long count(long projectId);

    /**
     * 清空某个「伪项目」的全部向量（全量重建用）。
     *
     * @param projectId 伪项目 ID
     */
    void removeProject(long projectId);

    /**
     * 删除单个文档的向量（增量删除用）。
     *
     * @param projectId 伪项目 ID
     *
     * @param docId 文档 ID
     */
    void removeDoc(long projectId, long docId);

    /**
     * 替换单个文档的向量（按 docId 幂等替换）。
     *
     * @param userId 用户 ID（embedding 供应商解析；可空=1）
     *
     * @param projectId 伪项目 ID
     *
     * @param docId 文档 ID
     *
     * @param title 来源标题（写入向量元数据，检索时回显）
     *
     * @param segments 切片正文（有序；空列表=删除该文档向量）
     *
     * @return 本次向量化消耗的输入 token 数；未配置供应商/失败返回 0
     */
    int replaceDoc(Long userId, long projectId, long docId, String title, List<String> segments);

    /**
     * 相似度检索。
     *
     * @param userId 用户 ID（embedding 供应商解析；可空=1）
     *
     * @param projectId 伪项目 ID
     *
     * @param query 查询文本
     *
     * @param topK 返回条数上限（{@code <=0} 用实现默认值）
     *
     * @return 命中列表（按相关度倒序；未配置供应商/失败返回空列表）
     */
    List<DocsHit> search(Long userId, long projectId, String query, int topK);
}
