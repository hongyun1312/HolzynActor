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

package com.holzyn.actor.shared.port;

import com.holzyn.actor.shared.dto.ConsolidateCommand;
import com.holzyn.actor.shared.dto.MemoryBriefView;
import com.holzyn.actor.shared.dto.MemoryHit;
import com.holzyn.actor.shared.dto.MemoryQuery;
import com.holzyn.actor.shared.dto.MemoryWrite;

import java.util.List;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 记忆域契约（设计文档 §5.1 P12）。
 *
 * <p><b>谁提供</b>：{@code memory} 插件（R3 的 <b>B2</b>，也是插件化的第一个试点——「双实现可切换」
 * 就是在这里验证的）。<b>谁消费</b>：agent（11 条边）/ growth（5）/ dialogue（1）/ npc。</p>
 *
 * <p><b>为什么这三个方法</b>：现状 {@code AgentMemoryService}（2,173 行）对外被跨模块用到的只有
 * 「写一条观察」「按角色检索」「一轮对话后巩固」三类；其余是它自己的内部管线（抽取/去重/淘汰/
 * 打分/注入拼装）。契约只收跨模块那一面，内部管线不进契约——否则 R4 换实现时等于要重写整个服务。</p>
 *
 * <p><b>刻意不在契约里</b>：{@code memoryContext(...)}（把记忆拼成 prompt 片段）留在 agent 侧。
 * 那是「怎么用记忆」而不是「记忆是什么」；混进契约会让 memory 插件反向依赖 prompt 模板，
 * 也让「换记忆实现」被迫换掉提示词。</p>
 *
 * <p><b>事务语义</b>（设计文档 §5.4）：实现禁止开新事务（T2）；写操作与调用方同事务（T3）。
 * 巩固涉及 AI 调用，只能由 app 层在事务外编排（T5 / {@code AiCallOutsideTransactionTest}）。</p>
 */
@FrozenApi(since = "1.2.0", owner = "memory", status = FrozenApi.Status.DRAFT,
        note = "B2 试点；双实现（DbMemory / 轻量内存）就位后翻 STABLE")
public interface MemoryPort {

    /**
     * 记录一条观察（角色看到/听到/做了某事）。
     *
     * <p>不去重、不判断「值不值得记」——那是提供方的内部管线；调用方只负责「这件事发生了」。</p>
     *
     * @param write 写入请求
     */
    void recordObservation(MemoryWrite write);

    /**
     * 记录一条观察（**旧 4 参形状的便利重载**， 新增，为迁移期调用方保留）。
     *
     * <p><b>为什么允许便利方法进契约</b>：legacy 的
     * {@code AgentMemoryService.recordObservation(projectId, ref, content, importance)} 是「无决策来源」
     * 写法（等价于 {@code source = null}＝旧路径视为 AI），成长域有 15 处这种调用。
     * 若要求每处都改写成 5 参 {@link MemoryWrite}，改动量全落在调用方，而语义一个字没变——
     * 这正是「迁移期噪音」。把「4 参 = source 缺省」这条历史约定**写成契约里的默认方法**，
     * 既保留了旧形状的可读性，也让「source 缺省到底等于什么」从此只有一处定义。</p>
     *
     * <p><b>不建议新代码使用</b>：新调用方请显式给 {@code source}（P0-03 决策源可追溯：
     * 兜底/降级产出的记忆要在学习管线被过滤）。</p>
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 角色引用（{@code null}=项目级大事记）
     *
     * @param content 记忆正文
     *
     * @param importance 重要度（1~5，{@code null}=3）
     */
    default void recordObservation(long projectId, String characterRef, String content, Integer importance) {
        recordObservation(new MemoryWrite(projectId, characterRef, content, importance, null));
    }

    /**
     * 检索该角色的记忆（按提供方打分排序，最多 {@code topK} 条）。
     *
     * @param query 检索请求
     *
     * @return 命中列表（按得分降序；无命中返回空列表，永不返回 {@code null}）
     */
    List<MemoryHit> retrieve(MemoryQuery query);

    /**
     * 巩固一段会话产生的记忆（提炼当天要点、生成摘要）。
     *
     * <p><b>可能触发 AI 调用</b>：因此本方法绝不允许在事务内被调用（AGENTS.md §8.1.1）。</p>
     *
     * @param command 巩固请求
     */
    void consolidate(ConsolidateCommand command);

    /**
     * 写一条语义里程碑记忆（{@code type=semantic}，长期有效的事实，如演化归档的当事人经历）。
     *
     * <p><b>为什么与 {@code recordObservation} 分开</b>：观察写的是 {@code episodic}（「我经历过」，
     * 会按游戏日模糊化、进 L1 生命周期），里程碑写的是 {@code semantic}（「世界事实如此」，不参与
     * 经历模糊化）。用同一个方法靠参数切换类型，会让「这条记忆将来会不会被模糊掉」变成调用方猜的
     * 事——而它决定了角色三天后还记不记得这件事。</p>
     *
     * <p><b>为什么不做去重</b>：里程碑是「事件归档」的一部分，同一事件对同一角色只归档一次由
     * 调用方保证（事件 ID 幂等）；在记忆层再做一次文本重叠去重，会把「同一天两件相似措辞的事」
     * 静默合并成一条。</p>
     *
     * <p><b>为什么带 {@code characterId} 而不是 ref</b>：归档主语就是角色主键（{@code actor_profile.id}），
     * 与「按 ref 检索」不是同一件事；让记忆层从 ref 反解 ID 会引入一次不必要的档案查询。</p>
     *
     * @param projectId 项目 ID
     *
     * @param characterId 角色 ID（{@code actor_profile.id}）
     *
     * @param content 记忆正文（已由调用方拼好）
     *
     * @param importance 重要度（提供方按既有口径夹到 1–5）
     */
    void recordMilestone(long projectId, long characterId, String content, int importance);

    /**
     * 项目内全部摘要记忆（按 ID 倒序；只含 {@code semantic + subtype=summary} 的行）。
     *
     * <p><b>为什么读侧只给摘要</b>：时间线要画的是「里程碑」，不是每一条观察。把全量记忆读出去，
     * 消费方就得自己判「哪条算摘要」——那正是把记忆表的编码约定外泄。需要某角色经历的调用方
     * 走 {@link #retrieve}。</p>
     *
     * <p><b>为什么没有 limit</b>：调用方（时间线）本来就要按时间窗过滤，先截断会让「去年的里程碑」
     * 被最近的记录挤出结果集。数据量上限由提供方的写入侧（预算淘汰）负责，不在这里二次限制。</p>
     *
     * @param projectId 项目 ID
     *
     * @return 摘要记忆列表（无记录时为空列表，永不 {@code null}）
     */
    List<MemoryBriefView> summariesOf(long projectId);

    /**
     * 这个动作文本是否属于「大睡」（睡觉/就寝/卧床/歇息/眠/睡；小憩不算）。
     *
     * <p><b>为什么判定要回记忆域</b>：它决定「L1 隔夜清洗」触发与否，而清洗的真实语义是
     * 记忆生命周期（长睡一段清醒时间）。关键词表与清洗状态机必须同源，否则改了词表就会出现
     * 「睡了但没洗」的静默偏差。</p>
     *
     * @param actionText 动作文本（可空）
     *
     * @return true=属于大睡
     */
    boolean isSleepAction(String actionText);

    /**
     * 大睡动作触发的 L1 隔夜清洗（幂等；冷却与超清醒兜底由提供方自管）。
     *
     * <p><b>可能触发 AI 调用</b>（蒸馏/琐事合并）：因此本方法绝不允许在事务内被调用
     * （AGENTS.md §8.1.1）。legacy 调用点已用 {@code AfterCommit} 延迟到行动事务提交之后。</p>
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 角色引用（{@code npc:{id}}）
     *
     * @param gameSecond 当前游戏秒（可空=按世界时钟）
     *
     * @return true=本次真的执行了清洗（false=冷却中/无需清洗/未命中）
     */
    boolean onSleepAction(long projectId, String characterRef, Long gameSecond);

    /**
     * 写一条工作记忆（L1 任务槽：「手上的关注点」； 新增）。
     *
     * <p>与 {@link #recordObservation} 的区别是生命周期：观察进 L2 长期记忆，任务槽按角色有界、
     * 做完即被上下文挤掉。写错层次会让每日几十条行动把长期记忆撑爆。</p>
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 角色引用
     *
     * @param content 正文
     *
     * @param importanceHint 重要度提示（1~5；{@code null}=按实现默认）
     */
    void recordWorkingTask(long projectId, String characterRef, String content, Integer importanceHint);

    /**
     * 写一条日计划记忆（{@code type=plan}； 新增）。
     *
     * <p>计划是一天一条的「可回读记忆」，不是普通观察：它要被次日回读、被中断重排替换。
     * 走 {@code recordObservation} 会把计划写成 episodic，回读时就分不出「计划」与「经历」。</p>
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 角色引用
     *
     * @param content 计划正文（通常是 JSON）
     *
     * @param importance 重要度（1~5，{@code null}=3）
     */
    void recordPlan(long projectId, String characterRef, String content, Integer importance);

    /**
     * 写一条反思记忆（{@code type=reflection}； 新增）。
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 角色引用
     *
     * @param content 反思正文
     *
     * @param importance 重要度（1~5，{@code null}=3）
     *
     * @param evidenceIds 本次反思所依据的记忆 ID（复核提升用；可空）
     */
    void recordReflection(long projectId, String characterRef, String content, Integer importance,
                          List<Long> evidenceIds);

    /**
     * 复核一批记忆（把命中过的证据标记为「刚被用过」； 新增）。
     *
     * @param projectId 项目 ID
     *
     * @param memoryIds 记忆 ID（可空＝no-op）
     */
    void recheckMemories(long projectId, List<Long> memoryIds);

    /**
     * 反思触发的核心记忆自编辑（L3 块改写； 新增）。
     *
     * <p><b>可能触发 AI 调用</b>：因此本方法绝不允许在事务内被调用（AGENTS.md §8.1.1）。</p>
     *
     * @param userId 归属用户 ID
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 角色引用
     *
     * @param reflectionContext 反思上下文（作为自编辑的输入证据）
     */
    void selfEditFromReflection(Long userId, Long projectId, String characterRef, String reflectionContext);

    /**
     * 巩固一段会话产生的记忆（回合结束/剧集结束； 新增）。
     *
     * <p><b>可能触发 AI 调用</b>：因此本方法绝不允许在事务内被调用（AGENTS.md §8.1.1）。</p>
     *
     * @param conversationId 会话主键
     *
     * @param userId 归属用户 ID
     *
     * @param forceSummary 是否强制生成摘要（false=按阈值自行判断）
     */
    void consolidateConversation(long conversationId, Long userId, boolean forceSummary);

    /**
     * 一轮对话后异步抽取记忆（不阻塞 SSE 主流程； 新增）。
     *
     * <p><b>可能触发 AI 调用</b>：因此本方法绝不允许在事务内被调用（AGENTS.md §8.1.1）。</p>
     *
     * @param conversationId 会话主键
     *
     * @param userId 归属用户 ID（已从请求线程捕获，不依赖虚拟线程 SecurityContext）
     */
    void extractAfterRound(long conversationId, Long userId);

    /**
     * 空闲兜底抽取（长时间无新消息时补抽； 新增）。
     *
     * <p><b>可能触发 AI 调用</b>：因此本方法绝不允许在事务内被调用（AGENTS.md §8.1.1）。</p>
     *
     * @param conversationId 会话主键
     *
     * @param userId 归属用户 ID
     */
    void maybeExtractAfterIdle(long conversationId, Long userId);

    /**
     * 证据降级归档（反思完成后把已被内化的低重要度证据沉到归档层； 新增）。
     *
     * <p><b>为什么由记忆域决定「哪些能降级」</b>：归档保留了原文但不再参与日常注入，
     * 判据（重要度阈值、超期游戏日）是记忆生命周期的口径。调用方只说「这批证据用完了」。</p>
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 角色引用
     *
     * @param memoryIds 证据记忆 ID（可空＝no-op）
     */
    void downgradeEvidence(long projectId, String characterRef, List<Long> memoryIds);

    /**
     * 游戏日边界的批量巩固（L1 草稿提升 / 事实合并 / 编年史补漏归档； 新增）。
     *
     * <p><b>为什么由记忆域提供而不是引擎自己扫</b>：批量巩固要跨「工作记忆、观察记忆、事实库、
     * 编年史」四层做幂等合并，判据（提升阈值、去重键、归档时机）全在记忆域。引擎只该知道
     * 「到点了，该巩固了」，不该知道巩固怎么算。</p>
     *
     * <p><b>可能触发 AI 调用</b>：因此本方法绝不允许在事务内被调用（AGENTS.md §8.1.1）。</p>
     *
     * @param projectId 项目 ID
     *
     * @param gameHour 当前游戏小时（自纪元起；提供方据此裁剪窗口）
     *
     * @return 本次实际处理的条目数（{@code <=0} 表示无事可做）
     */
    int batchConsolidate(Long projectId, Long gameHour);
}
