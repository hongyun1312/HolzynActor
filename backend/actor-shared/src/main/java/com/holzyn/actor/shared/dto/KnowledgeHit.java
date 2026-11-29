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

package com.holzyn.actor.shared.dto;

/**
 * 知识检索命中的片段（R3 · B1 从 {@code com.holzyn.actor.ai} 迁入契约层）。
 *
 * <p><b>为什么在契约层</b>：旧余弦路径（{@code KnowledgeRetrievalService.search}）与
 * LangChain4j RAG 路径（{@code RagSearchService}）都产出本类型，感知层/对话层/知识页是共同消费方。
 * 它原本住在 {@code com.holzyn.actor.ai} 只是为了绕开
 * {@code ai/langchain4j → domain/knowledge} 的包环——那是「用包位置换依赖方向」，
 * 契约层才是它真正的位置：两条实现路径都可以换，消费方看到的形状不能变。</p>
 *
 * @param docId 来源文档 ID
 *
 * @param title 文档标题
 *
 * @param text 命中的知识片段文本
 *
 * @param score 相关度得分（旧路径=余弦相似度；新路径=LangChain4j 相似度）
 *
 * @param characterId 文档角色级归属（空=项目级）
 *
 * @param stale 是否「可能过时」（来源文档处于 stale 状态；消费方注入 prompt 时标注）
 */
public record KnowledgeHit(Long docId, String title, String text, double score, Long characterId, boolean stale) {

    /** 便捷构造（stale=false）：兼容既有构造点与测试。 */
    public KnowledgeHit(Long docId, String title, String text, double score, Long characterId) {
        this(docId, title, text, score, characterId, false);
    }
}
