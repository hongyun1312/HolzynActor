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

package com.holzyn.actor.domain.memory.plugin;

import com.holzyn.actor.shared.dto.memory.ConsolidateCommand;
import com.holzyn.actor.shared.dto.memory.MemoryBriefView;
import com.holzyn.actor.shared.dto.memory.MemoryHit;
import com.holzyn.actor.shared.dto.memory.MemoryQuery;
import com.holzyn.actor.shared.dto.memory.MemoryWrite;
import com.holzyn.actor.shared.port.memory.MemoryPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 进程内记忆实现（的<b>第二实现</b>，用于「双实现可切换」演练）。
 *
 * <p><b>它不是玩具</b>：正因为不需要数据库、不需要 AI、结果完全确定，它可以做两件真实现做不到的事——</p>
 * <ol>
 *   <li><b>证明契约可替换</b>：切换 {@code holzyn.actor.plugins.memory.implementation=ephemeral}
 *       之后，所有经 {@link MemoryPort} 的记忆读写照常工作，而 legacy 的
 *       {@code AgentMemoryService}、6 张记忆表、全套抽取/巩固管线一次都没被调用。
 * 这是 「换掉记忆实现，其他模块零改动」的最低成本验证。</li>
 *   <li><b>给回放/对比提供确定性基线</b>：{@code retrieve} 的排序只由「命中词数 → 重要度 → id」
 *       决定，同一输入永远同一输出；真实实现里混了向量相似度与 AI 摘要，无法回答
 *       「改了记忆策略后角色是否更真实」。</li>
 * </ol>
 *
 * <p><b>三条明确的非目标</b>（不要给它加功能，它不是第二套记忆系统）：</p>
 * <ul>
 *   <li>不落库：进程结束即失，重启后世界记忆归零；</li>
 *   <li>不调 AI：{@code consolidate} 是空实现——没有「巩固」这回事，也就没有摘要/提炼；</li>
 *   <li>不做去重/淘汰策略：同一句话写两次就是两条（真实实现才有 {@code isDuplicate} 与预算淘汰）。</li>
 * </ul>
 *
 * <p><b>危险提示</b>：在真实世界上切到本实现会静默丢掉所有记忆沉淀。装配处会打 WARN，
 * 且本类的 Javadoc 与启动日志都写明了这一点——不要让它成为「测试环境好用就顺手上线」的默认值。</p>
 *
 * <p>线程安全：所有状态在 {@link ConcurrentHashMap} 里，写入/读取无锁竞争；
 * 单角色容量有上限，避免长跑世界把堆吃满。</p>
 */
public class EphemeralMemoryPort implements MemoryPort {

    private static final Logger log = LoggerFactory.getLogger(EphemeralMemoryPort.class);

    /** 单角色（或项目级）最多保留的条目数；超出后丢最旧的。 */
    static final int MAX_ENTRIES_PER_KEY = 64;

    /** 单条内容上限（字符）；超出截断，避免把整章文本塞进堆。 */
    static final int MAX_CONTENT_CHARS = 2_000;

    /** 检索未指定 topK 时的默认条数。 */
    static final int DEFAULT_TOP_K = 10;

    /** 项目级记忆（所有角色可见）在检索里的折扣：它是「世界大事记」，不是「我的经历」。 */
    private static final double PROJECT_LEVEL_WEIGHT = 0.9d;

    /** key = {@code projectId|characterRef}；characterRef 为空串表示项目级。 */
    private final Map<String, List<Entry>> store = new ConcurrentHashMap<>();

    private final AtomicLong ids = new AtomicLong();

    /**
     * 记录一条观察。
     *
     * <p>{@code characterRef} 为空 = 项目级记忆（所有角色可见），与遗留实现的
     * {@code recordProjectMemory} 语义对齐。</p>
     *
     * @param write 写入请求
     */
    @Override
    public void recordObservation(MemoryWrite write) {
        if (write == null || write.content() == null || write.content().isBlank()) {
            return;
        }
        String ref = write.characterRef() == null ? "" : write.characterRef().trim();
        String content = write.content().trim();
        if (content.length() > MAX_CONTENT_CHARS) {
            content = content.substring(0, MAX_CONTENT_CHARS);
        }
        Entry entry = new Entry(ids.incrementAndGet(), write.projectId(), ref, content,
                write.importance(), write.source());
        String key = keyOf(write.projectId(), ref);
        store.compute(key, (ignored, existing) -> {
            List<Entry> list = existing == null ? new ArrayList<>() : existing;
            list.add(entry);
            while (list.size() > MAX_ENTRIES_PER_KEY) {
                list.remove(0);
            }
            return list;
        });
        log.debug("[memory][ephemeral] 记录：project={} ref={} 重要度={} 来源={}",
                write.projectId(), ref.isEmpty() ? "<项目级>" : ref, write.importance(), write.source());
    }

    /**
     * 检索：先取该角色自己的条目，再取同项目的项目级条目（打折），合并后排序截断。
     *
     * @param query 检索请求
     *
     * @return 命中列表（按得分降序，其次重要度降序，最后 id 降序即新者优先；永不 {@code null}）
     */
    @Override
    public List<MemoryHit> retrieve(MemoryQuery query) {
        if (query == null) {
            return List.of();
        }
        List<String> terms = termsOf(query.text());
        int limit = query.topK() > 0 ? query.topK() : DEFAULT_TOP_K;
        List<Scored> hits = new ArrayList<>();
        String ref = query.characterRef() == null ? "" : query.characterRef().trim();
        if (!ref.isEmpty()) {
            collect(query.projectId(), ref, terms, 1.0d, hits);
        }
        collect(query.projectId(), "", terms, ref.isEmpty() ? 1.0d : PROJECT_LEVEL_WEIGHT, hits);
        return hits.stream()
                .sorted(Comparator.comparingDouble(Scored::score).reversed()
                        .thenComparingInt(hit -> -hit.entry().importance())
                        .thenComparingLong(hit -> -hit.entry().id()))
                .limit(limit)
                .map(scored -> new MemoryHit(scored.entry().id(), scored.entry().content(),
                        scored.entry().importance(), "episodic", scored.score()))
                .toList();
    }

    /**
     * 巩固：本实现没有「巩固」这个概念，空实现。
     *
     * <p>真实实现的巩固会调 AI 生成摘要（因此必须在事务外调）；本实现既不落库也不调 AI，
     * 保持空实现比伪造一个「合并同类项」更诚实——伪造出来的摘要会让对比实验失去意义。</p>
     *
     * @param command 巩固请求（忽略）
     */
    @Override
    public void consolidate(ConsolidateCommand command) {
        log.debug("[memory][ephemeral] consolidate 忽略（进程内实现无巩固语义）：conversation={}",
                command == null ? null : command.conversationId());
    }

    /**
     * 语义里程碑写入：进程内实现按「一条记忆」落入同一个 store（{@code source=milestone}）。
     *
     * <p>层级差异（{@code semantic} vs {@code episodic}）在进程内实现里没有对应结构——本实现不跑
     * 模糊化/生命周期，所以两者行为一致；记录一个可辨识的 {@code source} 便于演练时区分来源。</p>
     *
     * @param projectId 项目 ID
     *
     * @param characterId 角色 ID
     *
     * @param content 记忆正文
     *
     * @param importance 重要度
     */
    @Override
    public void recordMilestone(long projectId, long characterId, String content, int importance) {
        if (content == null || content.isBlank()) {
            return;
        }
        recordObservation(new MemoryWrite(projectId, "npc:" + characterId, content, importance, "milestone"));
    }

    /**
     * 摘要记忆读取：进程内实现<b>不产生摘要</b>（巩固是空实现），因此恒返回空列表。
     *
     * <p>不伪造摘要：返回「最近的若干条观察」会让时间线上出现不存在于真实实现的里程碑，
     * 演练结论也会因此偏乐观。</p>
     *
     * @param projectId 项目 ID
     *
     * @return 空列表（恒）
     */
    @Override
    public List<MemoryBriefView> summariesOf(long projectId) {
        return List.of();
    }

    /**
     * 大睡判定：进程内实现只做<b>近似</b>（几个明确关键词），因为本实现没有 L1 生命周期。
     *
     * <p>不复制 legacy 的可配置关键词表：那张表属于 L1 模糊化引擎的配置语义，演练实现
     * 拿到它只会多一个「配置变了但这里没变」的漂移点。</p>
     *
     * @param actionText 动作文本（可空）
     *
     * @return true=命中近似关键词
     */
    @Override
    public boolean isSleepAction(String actionText) {
        if (actionText == null || actionText.isBlank()) {
            return false;
        }
        return actionText.contains("睡觉") || actionText.contains("就寝") || actionText.contains("卧床")
                || actionText.contains("歇息") || actionText.contains("入睡");
    }

    /**
     * 隔夜清洗：本实现没有 L1 清洗语义，空实现（返回 false=未执行）。
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 角色引用
     *
     * @param gameSecond 当前游戏秒
     *
     * @return 恒 false
     */
    @Override
    public boolean onSleepAction(long projectId, String characterRef, Long gameSecond) {
        log.debug("[memory][ephemeral] onSleepAction 忽略（进程内实现无 L1 清洗）：project={} ref={}",
                projectId, characterRef);
        return false;
    }

    /**
     * 工作记忆任务槽：进程内实现没有 L1 分层，忽略。
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 角色引用
     *
     * @param content 正文
     *
     * @param importanceHint 重要度提示
     */
    @Override
    public void recordWorkingTask(long projectId, String characterRef, String content, Integer importanceHint) {
        log.debug("[memory][ephemeral] 任务槽忽略（进程内实现无 L1 分层）：ref={}", characterRef);
    }

    /**
     * 日计划记忆：进程内实现按普通条目落 store（{@code source=plan}）。
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 角色引用
     *
     * @param content 计划正文
     *
     * @param importance 重要度
     */
    @Override
    public void recordPlan(long projectId, String characterRef, String content, Integer importance) {
        recordObservation(new MemoryWrite(projectId, characterRef, content, importance, "plan"));
    }

    /**
     * 反思记忆：进程内实现按普通条目落 store（{@code source=reflection}）。
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 角色引用
     *
     * @param content 反思正文
     *
     * @param importance 重要度
     *
     * @param evidenceIds 证据记忆 ID（进程内实现无复核语义，忽略）
     */
    @Override
    public void recordReflection(long projectId, String characterRef, String content, Integer importance,
                                 List<Long> evidenceIds) {
        recordObservation(new MemoryWrite(projectId, characterRef, content, importance, "reflection"));
    }

    /**
     * 复核标记：进程内实现没有 staleness，忽略。
     *
     * @param projectId 项目 ID
     *
     * @param memoryIds 记忆 ID
     */
    @Override
    public void recheckMemories(long projectId, List<Long> memoryIds) {
        log.debug("[memory][ephemeral] 复核标记忽略（无 staleness）：project={} 条数={}",
                projectId, memoryIds == null ? 0 : memoryIds.size());
    }

    /**
     * L3 自编辑：进程内实现没有核心记忆层，忽略。
     *
     * @param userId 用户 ID
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 角色引用
     *
     * @param reflectionContext 反思上下文
     */
    @Override
    public void selfEditFromReflection(Long userId, Long projectId, String characterRef, String reflectionContext) {
        log.debug("[memory][ephemeral] 核心记忆自编辑忽略（无 L3 层）：ref={}", characterRef);
    }

    /**
     * 会话巩固：与 {@link #consolidate} 同口径，空实现。
     *
     * @param conversationId 会话主键
     *
     * @param userId 用户 ID
     *
     * @param forceSummary 是否强制摘要
     */
    @Override
    public void consolidateConversation(long conversationId, Long userId, boolean forceSummary) {
        log.debug("[memory][ephemeral] 会话巩固忽略（无巩固语义）：conversation={}", conversationId);
    }

    /**
     * 一轮后抽取：进程内实现不抽取，空实现。
     *
     * @param conversationId 会话主键
     *
     * @param userId 用户 ID
     */
    @Override
    public void extractAfterRound(long conversationId, Long userId) {
        log.debug("[memory][ephemeral] 抽取忽略（无抽取管线）：conversation={}", conversationId);
    }

    /**
     * 空闲兜底抽取：进程内实现不抽取，空实现。
     *
     * @param conversationId 会话主键
     *
     * @param userId 用户 ID
     */
    @Override
    public void maybeExtractAfterIdle(long conversationId, Long userId) {
        log.debug("[memory][ephemeral] 空闲抽取忽略（无抽取管线）：conversation={}", conversationId);
    }

    /**
     * 证据降级归档：进程内实现没有归档层，忽略。
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 角色引用
     *
     * @param memoryIds 证据记忆 ID
     */
    @Override
    public void downgradeEvidence(long projectId, String characterRef, List<Long> memoryIds) {
        log.debug("[memory][ephemeral] 证据降级忽略（无归档层）：ref={} 条数={}",
                characterRef, memoryIds == null ? 0 : memoryIds.size());
    }

    /**
     * 游戏日边界批量巩固：演练实现没有草稿层与编年史，直接 no-op。
     *
     * @param projectId 项目 ID
     *
     * @param gameHour 当前游戏小时
     *
     * @return 恒为 0（无条目可巩固）
     */
    @Override
    public int batchConsolidate(Long projectId, Long gameHour) {
        log.debug("[memory][ephemeral] 批量巩固忽略（无草稿层）：project={} hour={}", projectId, gameHour);
        return 0;
    }

    // ==================== 内部 ====================

    private void collect(long projectId, String ref, List<String> terms, double weight, List<Scored> out) {
        List<Entry> entries = store.get(keyOf(projectId, ref));
        if (entries == null) {
            return;
        }
        for (Entry entry : List.copyOf(entries)) {
            out.add(new Scored(entry, scoreOf(entry.content(), terms) * weight));
        }
    }

    /**
     * 得分 = 命中词数 / 总词数；查询为空时按 0 分（调用方等价于「按重要度取最近 N 条」）。
     */
    private static double scoreOf(String content, List<String> terms) {
        if (terms.isEmpty()) {
            return 0d;
        }
        String haystack = content.toLowerCase(Locale.ROOT);
        long matched = terms.stream().filter(haystack::contains).count();
        return (double) matched / terms.size();
    }

    /**
     * 把查询切成检索词：按空白与中英文标点切分，去空、转小写、去重。
     */
    private static List<String> termsOf(String text) {
        if (text == null || text.isBlank()) {
            return List.of();
        }
        String[] raw = text.toLowerCase(Locale.ROOT).split("[\\s,，。;；、:：!！?？()（）\\[\\]\"'“”‘’]+");
        List<String> terms = new ArrayList<>();
        for (String part : raw) {
            String term = part.trim();
            if (!term.isEmpty() && !terms.contains(term)) {
                terms.add(term);
            }
        }
        return terms;
    }

    private static String keyOf(long projectId, String ref) {
        return projectId + "|" + ref;
    }

    /** 一条进程内记忆。 */
    private record Entry(long id, long projectId, String characterRef, String content, int importance,
                         String source) {
    }

    /** 检索中间结果（条目 + 得分）。 */
    private record Scored(Entry entry, double score) {
    }
}
