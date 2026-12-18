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

import com.holzyn.actor.shared.dto.memory.KnowledgeDocBrief;
import com.holzyn.actor.shared.dto.memory.KnowledgeDocView;
import com.holzyn.actor.shared.dto.memory.KnowledgeHit;

import java.util.List;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 角色知识文档契约（P119）。
 *
 * <p><b>它是什么</b>：知识模块里「按角色 + 标题」组织的一批文档（知识领域、知识盲区、
 * 人物知识卡）的读写口径。人格档案（growth）在渲染时要把这批评级文本投影进提示词，
 * 在重建人格时又要反过来写回两篇文档——但<b>权威始终在知识模块</b>：表、检索、
 * 向量化都在那边，growth 只是读写方。</p>
 *
 * <p><b>为什么开「读列表」而不是「按标题查单篇」</b>：渲染投影要遍历这个角色的全部文档
 * 并按标题分流（含「盲区/不知」的模糊匹配，见 {@code PersonaProjectionService}）。
 * 开成按标题精确查，调用方就得自己拼三次查询，等于把分流规则复制到两个构件里。</p>
 *
 * <p><b>为什么 {@link #isCharacterCard} 是个方法而不是常量</b>：这个标题
 * （{@code 人物知识卡}）是知识模块的业务字面量，growth 只拿它「做排除」——
 * 把字面量抄进 shared 或 growth，改标题时两处就会漂移（渲染层继续投影旧标题，
 * 结构化卡片污染「知识领域」段，本仓已出现过同类事故）。</p>
 *
 * <p><b>为什么同步人物知识卡也在契约里</b>：它带 AI 向量化，必须在档案事务提交后异步跑
 * （{@code AiCallOutsideTransactionTest} 的硬约束）。growth 需要能触发它，但不该知道
 * 向量化细节，也不该拿到那个服务去自己开线程。</p>
 */
@FrozenApi(since = "1.2.0", owner = "knowledge", status = FrozenApi.Status.DRAFT,
        note = "P119；B8 替代 growth 直接注入知识实体/仓储/卡片同步服务；"
                + "R3-B15 加宽 searchDocs（ops 全局搜索的关键字命中面，与 RAG 召回分开）")
public interface CharacterKnowledgePort {

    /**
     * 某角色在当前项目下的全部知识文档（按写入顺序）。
     *
     * @param projectId 项目 ID
     *
     * @param characterId 角色 ID
     *
     * @return 文档列表（按 id 升序）；无文档返回空列表，不返回 {@code null}
     */
    List<KnowledgeDocView> docsOf(long projectId, long characterId);

    /**
     * 按「角色 + 标题」幂等写入一篇知识文档（存在则覆盖正文并置为启用）。
     *
     * @param projectId 项目 ID
     *
     * @param characterId 角色 ID
     *
     * @param title 标题（同角色下唯一）
     *
     * @param content 正文
     */
    void upsertDoc(long projectId, long characterId, String title, String content);

    /**
     * 触发某角色的人物知识卡同步（写卡 + 向量化，含 AI 调用）。
     *
     * <p><b>调用方负责事务边界</b>：本方法含 AI，必须在档案事务提交后调用；
     * 实现自身不开事务（契约层硬约束）。</p>
     *
     * @param userId 操作用户 ID（可空：后台任务无请求上下文）
     *
     * @param projectId 项目 ID
     *
     * @param characterId 角色 ID
     */
    void syncCharacterCard(Long userId, Long projectId, Long characterId);

    /**
     * 该标题是否就是「人物知识卡」（结构化卡片不进领域/盲区投影）。
     *
     * @param title 文档标题（可空）
     *
     * @return 是人物知识卡返回 true
     */
    boolean isCharacterCard(String title);

    /**
 * 知识检索（RAG 片段召回； 新增，供对话上下文注入）。
     *
     * <p><b>为什么检索放进这个契约</b>：{@code dialogue} 的上下文装配要在「角色卡之后、
     * 提示词之前」插入与当前话题相关的世界设定片段。检索的打分（关键词/向量/时效/陈旧降级）
     * 是知识域的策略，调用方只该说「给我 topK 条」——返回带标题与 stale 标记的片段，
     * 让它能拼「〔可能过时〕」这类提示。</p>
     *
     * <p><b>{@code characterId} 可空</b>：普通居民/项目级检索没有角色行（遗留实现里
     * 传 {@code null} 走项目级召回）。{@code userId} 可空：后台任务无请求上下文。</p>
     *
     * @param userId 用户 ID（可空）
     *
     * @param projectId 项目 ID
     *
     * @param characterId 角色 ID（可空＝项目级检索）
     *
     * @param query 查询文本（空＝不检索，返回空列表）
     *
     * @param topK 返回条数上限（{@code <=0} 用实现默认值）
     *
     * @return 命中片段（按相关度倒序；无命中返回空列表）
     */
    java.util.List<KnowledgeHit> search(Long userId, Long projectId, Long characterId, String query, int topK);

    /**
 * 全项目知识文档关键字检索（标题 / 正文 LIKE； 新增，供全局搜索面板）。
     *
     * <p><b>为什么与 {@link #search} 并存</b>：那个是 RAG 片段召回（打分 + 时效降级 + topK 截断，
     * 口径是「与当前话题相关」）；这个是<b>子串命中</b>（口径是「用户输入了这个词」）。
     * 两者的排序规则不同，合并会让「搜不到」与「召回不到」变成同一个现象，
     * 而排查时最需要区分的正是这两件事。</p>
     *
     * @param projectId 项目 ID
     *
     * @param keyword 关键词（空白由实现返回空列表）
     *
     * @param limit 条数上限（{@code <=0} 用实现默认值）
     *
     * @return 命中文档（按 id 倒序；无命中返回空列表，永不 {@code null}）
     */
    java.util.List<KnowledgeDocBrief> searchDocs(long projectId, String keyword, int limit);
}
