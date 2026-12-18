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

package com.holzyn.actor.shared.port.agent;

import com.holzyn.actor.shared.contract.FrozenApi;
import com.holzyn.actor.shared.port.TraceContextPort;


/**
 * 代理运行时契约（P99）。
 *
 * <p><b>它是什么</b>：npc 的状态推进是「世界的心跳」，但心跳里挂的四类副作用属于 agent 运行时——
 * 需求升档触发即时决策、生理危险触发打断刺激、状态写回触发生理小动作、情绪评估要进窄 tick 屏障。
 * 这四件事的共同点是<b>它们都只影响「下一步什么时候算」</b>，不改状态数据本身，所以可以由
 * 运行时以「通知」的形式接走。</p>
 *
 * <p><b>为什么不是四个小端口</b>：它们共享同一个运行时装配（屏障成员表、被唤醒的调度器、
 * 预算闸），拆成四个端口会让 npc 注入四个 bean，并在其中三个做同一段 {@code null} 判断——
 * 而 legacy 里这三个字段本来就允许缺失（单测/裁剪装配下整条通知链短路）。</p>
 *
 * <p><b>为什么 {@link #deferToNextTick} 收 {@code Runnable}</b>：屏障语义是「如果在屏障之后，
 * 把这段工作挪到下一 tick」，成对性必须在签名里（与 {@link TraceContextPort} 收 {@code Supplier}
 * 同一条理由）；拆成 {@code defer}/{@code run} 两次调用会漏掉 finally。</p>
 *
 * <p><b>异常语义</b>：通知类方法（前三个）<b>不得抛出</b>——它们在状态推进的主链路上，
 * 运行时不可用只应降级为「这次不触发」，不能让一次衰减推进整段失败。屏障类方法原样透传。</p>
 */
@FrozenApi(since = "1.2.0", owner = "agent", status = FrozenApi.Status.DRAFT,
        note = "P99；B7 替代 npc 直接注入 RealTimeDecisionService / MicroMotionService / TickBarrier / RunModes")
public interface AgentRuntimePort {

    /**
     * 需求 urgency 升档通知（只升不降：持平/降档由调用方自行短路）。
     *
     * @param projectId 项目 ID
     *
     * @param npcRef 角色引用（{@code npc:{id}}）
     *
     * @param oldUrgency 原 urgency
     *
     * @param newUrgency 新 urgency
     *
     * @param gameSecond 决策时刻
     */
    void onUrgencyRise(long projectId, String npcRef, int oldUrgency, int newUrgency, long gameSecond);

    /**
     * 生理危险区刺激通知（「放下手头事」）。
     *
     * @param projectId 项目 ID
     *
     * @param npcRef 角色引用
     *
     * @param stimulusText 刺激描述（危险项说明）
     *
     * @param gameSecond 决策时刻
     */
    void onPhysiologicalUrge(long projectId, String npcRef, String stimulusText, long gameSecond);

    /**
     * 生理小动作生成（冷却节流由提供方自管）。
     *
     * @param projectId 项目 ID
     *
     * @param npcRef 角色引用
     *
     * @param gameSecond 当前游戏秒
     */
    void maybeMicroMotion(long projectId, String npcRef, long gameSecond);

    /**
     * 当前 tick 的屏障是否已过（过了就应排队到下一 tick）。
     *
     * @param projectId 项目 ID
     *
     * @return true=应延后
     */
    boolean shouldDeferTick(long projectId);

    /**
     * 把一段工作排队到下一 tick 派发。
     *
     * @param projectId 项目 ID
     *
     * @param task 待执行工作
     */
    void deferToNextTick(long projectId, Runnable task);

    /**
     * 登记一个窄屏障成员（本 tick 要等它结束）。
     *
     * @param projectId 项目 ID
     */
    void registerTick(long projectId);

    /**
     * 解除一个窄屏障成员（成功/失败都必须调，否则屏障空等）。
     *
     * @param projectId 项目 ID
     */
    void completeTick(long projectId);

    /**
     * 项目运行模式（{@code standard} / {@code ultimate} …；无引擎行返回 {@code standard}）。
     *
     * @param projectId 项目 ID
     *
     * @return 归一后的运行模式（永不 {@code null}）
     */
    String runModeOf(long projectId);

    /**
     * 运行模式是否为「终极档」（全员深度决策）。
     *
     * @param projectId 项目 ID
     *
     * @return true=终极档
     */
    boolean isUltimateRunMode(long projectId);

    /**
     * 尝试消耗一次 AI 预算额度（人群调度的人类节流闸）。
     *
     * @param projectId 项目 ID
     *
     * @return true=额度已扣、可发起 AI 调用
     */
    boolean tryConsumeAiBudget(long projectId);

    /**
     * 开启本轮世界推进的 AI 预算窗口（P2a；世界引擎每轮推进前调用）。
     *
     * <p>覆盖式开窗，语义与 {@code BudgetGuard.beginTick} 一致；不是
     * {@code beginTickIfAbsent}——世界引擎是窗口所有者，必须重置为本轮预算。</p>
     *
     * @param projectId 项目 ID
     *
     * @param budget 本轮 AI 预算（≤0 视为 0=全程序化）
     */
    void beginAiBudgetWindow(long projectId, int budget);

    /**
     * 关闭本轮世界推进的 AI 预算窗口（推进 finally 调用，防跨 tick 泄漏）。
     *
     * @param projectId 项目 ID
     */
    void endAiBudgetWindow(long projectId);

    /**
     * 本轮世界推进已消耗的 AI 调用数（写 tick 统计用；未开窗返回 0）。
     *
     * @param projectId 项目 ID
     *
     * @return 已消耗次数
     */
    int usedAiBudget(long projectId);

    /**
     * 开启一个异步决策批次的独立预算窗口（与世界推进窗口隔离；重叠批次引用计数累加）。
     *
     * @param projectId 项目 ID
     *
     * @param budget 批次 AI 预算（≤0 视为 0=全程序化）
     */
    void beginAiBatchWindow(long projectId, int budget);

    /**
     * 结束一个异步决策批次窗口（最后一个任务完成时调用；引用计数归零才真正关闭）。
     *
     * @param projectId 项目 ID
     */
    void endAiBatchWindow(long projectId);

    /**
     * 尝试消耗一次<b>异步批次</b>的 AI 预算额度（P5：批次窗口的配套消费入口）。
     *
     * <p><b>为什么必须补这个方法</b>：本端口早就暴露了 {@code beginAiBatchWindow} /
     * {@code endAiBatchWindow}，却没有对应的消费入口——批次预算只有 agent 自己的决策循环
     * （{@code AgentRuntime} 内的 thread-local 标记）能扣，任何<b>世界侧</b>想在批次窗口里
     * 花一次 AI（P5 的跨日世界事件润色就是第一个）都只能去扣引擎 tick 窗口，而那个窗口
     * 属于引擎线程、可能已关闭或属于下一轮——结果是「预算永远不足 → 润色被静默跳过」，
     * 看起来像开关没生效。</p>
     *
     * <p><b>为什么和 {@link #tryConsumeAiBudget} 分开而不合并</b>：两个窗口是两套命名空间
     * （批次可重叠、引用计数管生命周期；tick 是覆盖式且有窗口所有者）。合并成一个「自动挑一个」
     * 的入口，会让调用方再也说不清自己扣的是谁的钱，而预算被扣错的现场是「另一个功能悄悄变慢」。</p>
     *
     * @param projectId 项目 ID
     *
     * @return true=批次额度已扣、可发起 AI 调用；false=批次窗口未开或已用尽
     */
    boolean tryConsumeAiBatchBudget(long projectId);
}
