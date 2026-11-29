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

import com.holzyn.actor.domain.memory.service.AgentMemoryService;
import com.holzyn.actor.domain.agent.runtime.DecisionSource;
import com.holzyn.actor.domain.memory.service.L1FuzzificationService;
import com.holzyn.actor.domain.memory.entity.ActorMemory;
import com.holzyn.actor.shared.dto.ConsolidateCommand;
import com.holzyn.actor.shared.dto.MemoryBriefView;
import com.holzyn.actor.shared.dto.MemoryHit;
import com.holzyn.actor.shared.dto.MemoryQuery;
import com.holzyn.actor.shared.dto.MemoryWrite;
import com.holzyn.actor.shared.port.MemoryPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

/**
 * {@link MemoryPort} 的遗留实现桥接（B2 的<b>默认实现</b>）。
 *
 * <p><b>为什么它住在 legacy 而不是 memory 插件里</b>：它必须调用
 * {@code AgentMemoryService}（2,033 行，含抽取/巩固/预算淘汰/向量），而那 34 个类还没搬完——
 * 它们依赖角色实体、NPC 状态、世界时钟、AI 网关等一大堆尚未迁出的东西。插件不允许依赖 legacy
 * （星型拓扑只有 legacy → 插件 一个方向），所以这段胶水只能暂时放这边。
 * 这与 R2 的 {@code WorldClockSimClockAdapter} 是同一个过渡形态；R7 删 legacy 时本包必须清空。</p>
 *
 * <p><b>行为等价性</b>：三个方法都是 1:1 直调，不做任何判断、不加工内容、不吞异常——
 * 任何"顺手优化"都会让「切换实现前后行为一致」这条判据失效（B2 的验收就是靠它证明的）。</p>
 *
 * <p><b>{@code write.source()} 的解释（起）</b>：遗留实现的
 * {@code recordObservation} 有 4 参与 5 参两个重载，第 5 参是<b>决策来源</b>
 * （{@code DecisionSource}，P0-03「决策源可追溯」：兜底/降级产出的记忆要在学习管线被过滤）。
 * 世界效果层的 {@code memory.add} 一直带着这个来源，因此适配器把契约里的自由文本
 * {@code source} 按枚举名解释：命中即走 5 参重载，缺失/未命中走 4 参重载（=旧行为）。
 * 这不是「按 source 做分支判断」，而是把调用方<b>已经明确给出的</b>语义原样传下去；
 * 未知值静默忽略，与迁移前 {@code decisionSource()} 的容错口径一致。</p>
 *
 * <p><b>事务</b>：本类不开事务（T2）。{@code recordObservation} 与调用方同事务（T3）；
 * {@code consolidate} 会触发 AI（摘要/提炼），必须由 app 层在事务外调用（T5）。</p>
 */
public class LegacyMemoryPortAdapter implements MemoryPort {

    private static final Logger log = LoggerFactory.getLogger(LegacyMemoryPortAdapter.class);

    private final AgentMemoryService agentMemoryService;

    /** L1 隔夜清洗服务（可空=未装配，`isSleepAction` 按 false、`onSleepAction` 静默跳过）。 */
    private final L1FuzzificationService fuzzificationService;

    /** L3 核心记忆自编辑服务（可空=自编辑静默跳过）。 */
    private final com.holzyn.actor.domain.memory.service.CoreMemoryService coreMemoryService;

    /** 归档服务（证据降级；可空=降级静默跳过）。 */
    private final com.holzyn.actor.domain.memory.service.MemoryArchiveService archiveService;

    /** 批量巩固服务（游戏日边界巩固；可空=巩固静默跳过）。 */
    private final com.holzyn.actor.domain.memory.service.MemoryConsolidationService consolidationService;

    /**
     * 构造适配器（B2 原形态；等价于不装 L1 清洗）。
     *
     * @param agentMemoryService 遗留记忆实现（单一写入口，勿在此层再加事务）
     */
    public LegacyMemoryPortAdapter(AgentMemoryService agentMemoryService) {
        this(agentMemoryService, null, null);
    }

    /**
     * 构造适配器（带 L1 隔夜清洗协作者）。
     *
     * <p><b>为什么保留单参构造</b>：本类有 3 个构造点（装配、事件订阅者、单测）。按
     * AGENTS §8.1.2 的判定顺序（构造点 &gt; 2 → 不打断既有构造点），新增一条重载比改签名安全：
     * 老调用方零改动，新装配显式传清洗服务。</p>
     *
     * @param agentMemoryService 遗留记忆实现（单一写入口，勿在此层再加事务）
     *
     * @param fuzzificationService L1 模糊化/隔夜清洗服务（可空）
     */
    public LegacyMemoryPortAdapter(AgentMemoryService agentMemoryService,
                                   L1FuzzificationService fuzzificationService) {
        this(agentMemoryService, fuzzificationService, null);
    }

    /**
     * 构造适配器（补 L3 核心记忆自编辑协作者）。
     *
     * @param agentMemoryService 遗留记忆实现（单一写入口，勿在此层再加事务）
     *
     * @param fuzzificationService L1 模糊化/隔夜清洗服务（可空）
     *
     * @param coreMemoryService L3 核心记忆服务（可空）
     */
    public LegacyMemoryPortAdapter(AgentMemoryService agentMemoryService,
                                   L1FuzzificationService fuzzificationService,
                                   com.holzyn.actor.domain.memory.service.CoreMemoryService coreMemoryService) {
        this(agentMemoryService, fuzzificationService, coreMemoryService, null);
    }

    /**
     * 构造适配器（补归档服务）。
     *
     * @param agentMemoryService 遗留记忆实现（单一写入口，勿在此层再加事务）
     *
     * @param fuzzificationService L1 模糊化/隔夜清洗服务（可空）
     *
     * @param coreMemoryService L3 核心记忆服务（可空）
     *
     * @param archiveService 归档服务（可空）
     */
    public LegacyMemoryPortAdapter(AgentMemoryService agentMemoryService,
                                   L1FuzzificationService fuzzificationService,
                                   com.holzyn.actor.domain.memory.service.CoreMemoryService coreMemoryService,
                                   com.holzyn.actor.domain.memory.service.MemoryArchiveService archiveService) {
        this(agentMemoryService, fuzzificationService, coreMemoryService, archiveService, null);
    }

    /**
     * 构造适配器（补批量巩固服务）。
     *
     * <p><b>为什么继续加重载而不是改签位</b>：本类的构造点包括装配、单测替身与历史调用方，
     * 已超过 2 个（AGENTS §8.1.2），新增一条尾部参数重载才能让老构造点零改动。</p>
     *
     * @param agentMemoryService 遗留记忆实现（单一写入口，勿在此层再加事务）
     *
     * @param fuzzificationService L1 模糊化/隔夜清洗服务（可空）
     *
     * @param coreMemoryService L3 核心记忆服务（可空）
     *
     * @param archiveService 归档服务（可空）
     *
     * @param consolidationService 批量巩固服务（可空）
     */
    public LegacyMemoryPortAdapter(AgentMemoryService agentMemoryService,
                                   L1FuzzificationService fuzzificationService,
                                   com.holzyn.actor.domain.memory.service.CoreMemoryService coreMemoryService,
                                   com.holzyn.actor.domain.memory.service.MemoryArchiveService archiveService,
                                   com.holzyn.actor.domain.memory.service.MemoryConsolidationService consolidationService) {
        this.agentMemoryService = agentMemoryService;
        this.fuzzificationService = fuzzificationService;
        this.coreMemoryService = coreMemoryService;
        this.archiveService = archiveService;
        this.consolidationService = consolidationService;
    }

    /**
     * 记录一条观察；{@code characterRef} 为空时写项目级记忆（世界大事记）。
     *
     * @param write 写入请求
     */
    @Override
    public void recordObservation(MemoryWrite write) {
        if (write == null) {
            return;
        }
        if (write.characterRef() == null || write.characterRef().isBlank()) {
            agentMemoryService.recordProjectMemory(write.projectId(), write.content(), write.importance());
            return;
        }
        DecisionSource source = decisionSourceOf(write.source());
        if (source == null) {
            agentMemoryService.recordObservation(write.projectId(), write.characterRef().trim(),
                    write.content(), write.importance());
            return;
        }
        agentMemoryService.recordObservation(write.projectId(), write.characterRef().trim(),
                write.content(), write.importance(), source.name());
    }

    /**
     * 自由文本来源 → 决策来源枚举（缺失/未命中返回 {@code null}=按旧路径写入）。
     *
     * <p>容错口径与迁移前 {@code EffectApplierImpl#decisionSource} 一致：不认识的值不报错，
     * 只是不带来源。记忆写入失败会牵连对话抽取的整体流程，为「标记不认识」而抛异常得不偿失。</p>
     *
     * @param source 调用方标记（可空）
     *
     * @return 决策来源；不认识返回 {@code null}
     */
    private static DecisionSource decisionSourceOf(String source) {
        if (source == null || source.isBlank()) {
            return null;
        }
        try {
            return DecisionSource.valueOf(source.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /**
     * 检索：把遗留实体映射为契约 DTO。
     *
     * <p><b>{@code score} 恒为 0</b>：遗留实现的打分与排序在 service 内部完成（重要度 × 时近性 ×
     * 相关度，含向量路径），端口层拿到的已经是排好序的列表。这里伪造一个分数只会让
     * 「按 score 降序」的契约语义与真实排序不一致；顺序即排序结果，分数留给提供方自己解释。</p>
     *
     * @param query 检索请求
     *
     * @return 命中列表（保持提供方顺序；无命中为空列表）
     */
    @Override
    public List<MemoryHit> retrieve(MemoryQuery query) {
        if (query == null) {
            return List.of();
        }
        List<ActorMemory> memories = agentMemoryService.retrieve(query.projectId(), query.characterRef(),
                query.text(), query.topK());
        if (memories == null || memories.isEmpty()) {
            return List.of();
        }
        return memories.stream()
                .map(memory -> new MemoryHit(
                        memory.getId() == null ? 0L : memory.getId(),
                        memory.getContent(),
                        memory.getImportance() == null ? 0 : memory.getImportance(),
                        memory.getType(),
                        0d))
                .toList();
    }

    /**
     * 巩固一轮会话产生的记忆（可能触发 AI）。
     *
     * @param command 巩固请求
     */
    @Override
    public void consolidate(ConsolidateCommand command) {
        if (command == null) {
            return;
        }
        log.debug("[memory][legacy] consolidate：conversation={} user={} force={}",
                command.conversationId(), command.userId(), command.forceSummary());
        agentMemoryService.consolidateByConversation(command.conversationId(), command.userId(),
                command.forceSummary());
    }

    @Override
    public void recordMilestone(long projectId, long characterId, String content, int importance) {
        agentMemoryService.recordMilestone(projectId, characterId, content, importance);
    }

    @Override
    public List<MemoryBriefView> summariesOf(long projectId) {
        return agentMemoryService.summariesOf(projectId).stream()
                .map(m -> new MemoryBriefView(
                        m.getId() == null ? 0L : m.getId(),
                        m.getCharacterId(),
                        m.getContent(),
                        m.getCreatedAt()))
                .toList();
    }

    @Override
    public boolean isSleepAction(String actionText) {
        return fuzzificationService != null && fuzzificationService.isBigSleepAction(actionText);
    }

    @Override
    public boolean onSleepAction(long projectId, String characterRef, Long gameSecond) {
        if (fuzzificationService == null || characterRef == null) {
            return false;
        }
        return fuzzificationService.onSleepAction(projectId, characterRef, gameSecond);
    }

    /**
     * 工作记忆任务槽：委托遗留服务。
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
        agentMemoryService.recordWorkingTask(projectId, characterRef, content, importanceHint);
    }

    /**
     * 日计划记忆。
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
        agentMemoryService.recordPlan(projectId, characterRef, content, importance);
    }

    /**
     * 反思记忆。
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 角色引用
     *
     * @param content 反思正文
     *
     * @param importance 重要度
     *
     * @param evidenceIds 证据记忆 ID
     */
    @Override
    public void recordReflection(long projectId, String characterRef, String content, Integer importance,
                                 List<Long> evidenceIds) {
        agentMemoryService.recordReflection(projectId, characterRef, content, importance, evidenceIds);
    }

    /**
     * 复核一批记忆。
     *
     * @param projectId 项目 ID
     *
     * @param memoryIds 记忆 ID
     */
    @Override
    public void recheckMemories(long projectId, List<Long> memoryIds) {
        agentMemoryService.recheckMemories(projectId, memoryIds);
    }

    /**
     * 反思触发的核心记忆自编辑。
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
        if (coreMemoryService == null) {
            return;
        }
        coreMemoryService.maybeSelfEditFromReflection(userId, projectId, characterRef, reflectionContext);
    }

    /**
     * 会话记忆巩固。
     *
     * @param conversationId 会话主键
     *
     * @param userId 用户 ID
     *
     * @param forceSummary 是否强制摘要
     */
    @Override
    public void consolidateConversation(long conversationId, Long userId, boolean forceSummary) {
        agentMemoryService.consolidateByConversation(conversationId, userId, forceSummary);
    }

    /**
     * 一轮对话后异步抽取。
     *
     * @param conversationId 会话主键
     *
     * @param userId 用户 ID
     */
    @Override
    public void extractAfterRound(long conversationId, Long userId) {
        agentMemoryService.extractAfterRoundAsync(conversationId, userId);
    }

    /**
     * 空闲兜底抽取。
     *
     * @param conversationId 会话主键
     *
     * @param userId 用户 ID
     */
    @Override
    public void maybeExtractAfterIdle(long conversationId, Long userId) {
        agentMemoryService.maybeExtractAfterIdleAsync(conversationId, userId);
    }

    /**
     * 证据降级归档：委托归档服务，缺省时 no-op。
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 角色引用
     *
     * @param memoryIds 证据记忆 ID
     */
    @Override
    public void downgradeEvidence(long projectId, String characterRef, List<Long> memoryIds) {
        if (archiveService == null) {
            return;
        }
        archiveService.downgradeEvidence(projectId, characterRef, memoryIds);
    }

    /**
     * 游戏日边界批量巩固：委托巩固服务，缺省时返回 0。
     *
     * <p><b>为什么不开事务</b>：巩固内部会做摘要与事实合并（可能触发 AI），
     * 按 AGENTS §8.1.1 必须由调用方在事务外驱动（§5.4 T2/T5）。</p>
     *
     * @param projectId 项目 ID
     *
     * @param gameHour 当前游戏小时
     *
     * @return 本次处理的条目数（0=无事可做）
     */
    @Override
    public int batchConsolidate(Long projectId, Long gameHour) {
        if (consolidationService == null || projectId == null) {
            return 0;
        }
        return consolidationService.batchConsolidate(projectId, gameHour);
    }
}
