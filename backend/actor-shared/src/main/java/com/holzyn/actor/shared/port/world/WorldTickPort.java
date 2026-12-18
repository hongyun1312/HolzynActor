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

package com.holzyn.actor.shared.port.world;

import com.holzyn.actor.shared.contract.FrozenApi;


/**
 * 世界心跳挂钩契约（剩余次批：{@code WorldEngine} 不再直连 5 个世界定时任务）。
 *
 * <p><b>谁提供</b>：{@code world} 插件（{@code MacroScheduler} / {@code InfoDiffusionService} /
 * {@code FactSweepService} / {@code WorldFrameService} / {@code WorldMemoryService}）。
 * <b>谁消费</b>：agent 的世界引擎（{@code WorldEngine} 每小时边界与每日边界的挂钩点）。</p>
 *
 * <p><b>为什么这 5 个挂钩合成一个端口</b>：它们都是「世界到点了该干活了」的<b>无返回值触发</b>，
 * 且全部在引擎的同一段 tick 代码里被依次调用。引擎对它们的期待只有一个：<b>别抛出去、别阻塞太久</b>。
 * 拆成 5 个端口后，引擎要注入 5 个 Bean 并各自 try/catch——那是把「世界自己的定时任务清单」
 * 抄进了 agent。清单归 world：将来新增第 6 个定时任务，改的是端口实现，不是引擎。</p>
 *
 * <p><b>为什么全部 {@code void}</b>：这些任务的产出（帧、事件、编年史、扩散到达）都写库/发事件，
 * 引擎不消费返回值。迁移前引擎也只是把它们包在 try/catch 里——返回值只会诱使调用方去解释它。</p>
 *
 * <p><b>为什么 {@code gameSecond}/{@code gameDay} 由调用方传入</b>：引擎是唯一知道
 * 「本次 tick 覆盖哪一段时间」的角色；让实现自己读时钟会读到推进后的值（§8.1.10 第二时间源）。</p>
 *
 * <p><b>事务边界</b>：实现各自管理事务（含 AI 的任务不得包在调用方事务里，§8.1.1）。
 * 本端口不要求调用方开事务。</p>
 */
@FrozenApi(since = "1.2.0", owner = "world", status = FrozenApi.Status.DRAFT,
        note = "WorldEngine 的 5 个世界定时任务挂钩收口；任务清单归 world")
public interface WorldTickPort {

    /**
     * 宏观调度到点触发（小时/日/月边界由实现按自身节奏判定）。
     *
     * @param projectId 项目 ID
     *
     * @param gameSecond 本次 tick 的游戏秒
     */
    void macroTickIfDue(long projectId, long gameSecond);

    /**
     * 信息扩散推进（按小时边界把到期信息包送达）。
     *
     * @param projectId 项目 ID
     *
     * @param gameSecond 本次 tick 的游戏秒
     */
    void diffuseProject(long projectId, long gameSecond);

    /**
     * 世界事实小时级清扫（到期/失效/可见性重算）。
     *
     * @param projectId 项目 ID
     *
     * @param gameSecond 本次 tick 的游戏秒
     */
    void sweepFactsHourly(long projectId, long gameSecond);

    /**
     * 每日世界帧生成（当日未生成才生成；AI 主通道 + 机制兜底）。
     *
     * @param projectId 项目 ID
     *
     * @param gameDay 游戏日
     *
     * @param gameSecond 本次 tick 的游戏秒
     */
    void generateDailyFrameIfNeeded(long projectId, long gameDay, long gameSecond);

    /**
     * 每日世界记忆提炼（当日未提炼才提炼；含批量 AI）。
     *
     * @param projectId 项目 ID
     *
     * @param gameDay 游戏日
     *
     * @param gameSecond 本次 tick 的游戏秒
     */
    void dailyDistillIfNeeded(long projectId, long gameDay, long gameSecond);
}
