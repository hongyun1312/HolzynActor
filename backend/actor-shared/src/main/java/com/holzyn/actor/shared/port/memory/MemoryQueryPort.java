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

import com.holzyn.actor.shared.dto.memory.CoreMemoryView;
import com.holzyn.actor.shared.dto.memory.MemoryEntryView;
import com.holzyn.actor.shared.dto.memory.MemoryEvidenceView;

import java.util.List;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 记忆**读面**契约（P116， 新增）。
 *
 * <p><b>为什么与 {@link MemoryPort} 分开</b>：P28 只管「往里写」（观察、固化、里程碑、睡眠动作），
 * 一个字都读不出来。而成长域要的是「读出来做判定」——人格偏移要拿近期记忆当证据、
 * 遗传要拿核心记忆块当表观遗传输入、可发生空间要按检索结果生成候选。
 * 把读面塞进 P28 会让「写入口单一」这条纪律与「读面按需裁剪」这条纪律互相打架：
 * 写面要稳定（换存储实现不改调用方），读面要窄（不同调用方要的列差很多）。</p>
 *
 * <p><b>为什么 {@code retrieve} 也在这里</b>：检索（关键词/向量/时效打分）是记忆域自己的策略，
 * 调用方不该重写一遍排序。契约只声明「给我 topK 条」，具体怎么排是实现的事。</p>
 *
 * <p><b>排序口径写进契约</b>：{@code memoriesOfCharacter} / {@code projectMemories} 按创建时间倒序，
 * {@code coreMemoriesOf} 按重要度倒序——这三个顺序是历史调用方依赖的语义，不能留给实现自由发挥。</p>
 */
@FrozenApi(since = "1.1.4", owner = "memory", status = FrozenApi.Status.DRAFT,
        note = "R3-B8 新增：记忆读面（P28 MemoryPort 只管写）")
public interface MemoryQueryPort {

    /**
     * 某角色的 L2 记忆（语义/情节/反思，不含已软删；按创建时间倒序）。
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 角色引用（{@code npc:{id}}）
     *
     * @return 记忆条目（无记忆返回空列表）
     */
    List<MemoryEntryView> memoriesOfCharacter(long projectId, String characterRef);

    /**
     * 项目级记忆（{@code character_id is null}，即「世界观级的公共记忆」；按创建时间倒序）。
     *
     * @param projectId 项目 ID
     *
     * @return 记忆条目（无记忆返回空列表）
     */
    List<MemoryEntryView> projectMemories(long projectId);

    /**
     * 某角色的 L3 核心记忆块（按重要度倒序）。
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 角色引用
     *
     * @return 核心记忆块（无则空列表）
     */
    List<CoreMemoryView> coreMemoriesOf(long projectId, String characterRef);

    /**
     * 检索该角色最相关的记忆（记忆域自己的打分：重要度 × 重复 × 时效 × 相关度）。
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 角色引用
     *
     * @param query 查询文本（可空＝纯重要度/时效排序）
     *
     * @param topK 返回条数上限（{@code <=0} 用实现默认值）
     *
     * @return 相关记忆（按分数倒序；无命中返回空列表）
     */
    List<MemoryEntryView> retrieve(long projectId, String characterRef, String query, int topK);

    /**
 * 对话注入用的记忆上下文文本（新增；角色以 {@code characterId} 给）。
     *
     * <p><b>为什么返回「已渲染的文本」而不是记忆列表</b>：这里要的不是数据，是<b>一段可直接拼进
     * 提示词的字符串</b>——三层记忆（L3 核心块 / L2 top-K / L1 热缓冲）的取舍、预算分配、
     * 去重与格式都是记忆域自己的策略。返回列表会把「怎么拼」复制给每个调用方，于是同一套记忆
     * 在不同对话入口里长得不一样。</p>
     *
     * <p><b>为什么还要 {@code query} 与 {@code excludeTexts}</b>：注入要按「本轮用户消息」做情境
     * 检索（否则 tier 恒 LOW、相关性恒 0），并剔除与最近几轮历史窗口重复的条目（否则同一件事
     * 说两遍）。这两个参数就是注入算法的输入，不让调用方传就等于关掉这两条能力。</p>
     *
     * <p><b>为什么有 ByRef 的重载</b>：普通居民（crowd）在库里只有 ref 没有角色行，
     * 按 id 查会落到空集。两条分支在遗留实现里本就是两个方法，契约照实收下，
     * 而不是让调用方自己猜「这个 id 属于哪类」。</p>
     *
     * @param userId 用户 ID（记忆预算与层级判定按用户配置）
     *
     * @param projectId 项目 ID
     *
     * @param characterId 角色 ID
     *
     * @param query 情境文本（最近一条用户消息；可空）
     *
     * @param excludeTexts 需剔除的文本（最近几轮对话；可空）
     *
     * @return 已渲染的记忆上下文（无内容/记忆关闭时为空串，永不 {@code null}）
     */
    String promptContextOf(Long userId, Long projectId, Long characterId, String query,
                           List<String> excludeTexts);

    /**
     * 同 {@link #promptContextOf}，角色以统一引用（{@code npc:{id}}）给（普通居民走这条）。
     *
     * @param userId 用户 ID
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 角色引用（{@code npc:{id}}）
     *
     * @param query 情境文本（可空）
     *
     * @param excludeTexts 需剔除的文本（可空）
     *
     * @return 已渲染的记忆上下文（永不为 {@code null}）
     */
    String promptContextByRef(Long userId, Long projectId, String characterRef, String query,
                              List<String> excludeTexts);

    /**
 * 渲染 L3 核心记忆块（「我是谁」的稳定段； 新增）。
     *
     * <p><b>为什么单列一条</b>：上下文注入、性格注入、中断恢复三处都要这一段，而它们的共同点是
     * 「只要渲染结果、不要块结构」。让调用方拿 {@link #coreMemoriesOf} 自己拼，会立刻出现三份
     * 格式不同、预算不同、去重规则不同的实现——同一角色的核心记忆在三条链路里长得不一样。</p>
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 角色引用（{@code npc:{id}}）
     *
     * @return 已渲染的核心记忆段（无块/记忆关闭时为空串，永不 {@code null}）
     */
    String coreSegmentOf(long projectId, String characterRef);

    /**
 * 会话摘要上下文（对话历史被压缩后的长期摘要； 新增）。
     *
     * @param projectId 项目 ID
     *
     * @param characterId 角色 ID
     *
     * @return 已渲染的摘要段（无摘要时为空串，永不 {@code null}）
     */
    String conversationSummaryOf(long projectId, long characterId);

    /**
 * 某角色某类型的记忆条数（未软删； 新增）。
     *
     * <p>用于「经历量」这类只问数量的判定，避免为了一个 {@code count} 把整批正文读出来。</p>
     *
     * @param projectId 项目 ID
     *
     * @param characterId 角色 ID
     *
     * @param type 记忆类型（{@code episodic} / {@code reflection} / {@code plan} …）
     *
     * @return 条数（无记录为 0）
     */
    long countOfType(long projectId, long characterId, String type);

    /**
 * 取证据用的记忆行（反思取证、计划回读； 新增）。
     *
     * <p><b>排序与兜底口径写进契约</b>：按创建时间倒序；按 {@code characterRef} 查不到时，
     * 回退按 {@code npc:{id}} 解析出的 {@code character_id} 再查一次——普通居民只有角色行、
     * 老数据只有 {@code character_id}，两条分支缺一条就会「明明有记忆却读成空」。</p>
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 角色引用（{@code npc:{id}}）
     *
     * @param type 记忆类型（{@code null}=不限类型）
     *
     * @param limit 最多返回条数（{@code <=0} 不限）
     *
     * @return 证据行（按创建时间倒序；无记录为空列表，永不 {@code null}）
     */
    List<MemoryEvidenceView> memoriesOf(long projectId, String characterRef, String type, int limit);
}
