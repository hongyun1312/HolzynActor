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
import com.holzyn.actor.shared.port.map.SandboxQueryPort;


/**
 * agent 运行时自省契约（P138）。
 *
 * <p><b>它的内容</b>：调试总览页与评估台状态面板要读的三类 agent 运行态——
 * 引擎配置行（runMode / 每 tick 预算 / 单步上限 / 预算重置时刻）、
 * 预算窗口余量（引擎 tick 命名空间 + 剧集命名空间）、
 * 行动时间线的活跃订阅数（总览页的 {@code activeSse} 四路之一）。</p>
 *
 * <p><b>为什么这三样合成一个端口</b>：它们共同描述「引擎此刻怎么跑」，
 * 消费者是同一批只读页面，提供方是同一组 agent 运行期单例（{@code ActorWorldEngine} 行 +
 * {@code BudgetGuard} + {@code ActionSseHub}）。拆成三个端口只会让调试总览注入三次
 * 同一个模块的三张脸。反过来，<b>写</b>动作（切档位、推进世界、触发一轮行动）
 * 一律不进本端口——它们各有自己的动词端口（P28 / P36 / P72）。</p>
 *
 * <p><b>为什么引擎配置返回 JSON 文本</b>：行里四个字段是「引擎配置卡」的展示口径，
 * 而 {@code ActorWorldEngine} 还在长（步长上限、预算重置、日额度…）。调试台只做透出，
 * 钉 record 会让引擎每加一列都动契约；与 {@link SandboxQueryPort} 同一条裁定。</p>
 *
 * <p><b>为什么预算必须有「窗口存在」语义</b>：{@code remaining=-1} 在不同实现里
 * 既可能是「没开窗」也可能是「额度耗尽」。调试页要把「当前没在跑批」和
 * 「预算用完了」分开显示，所以返回里带 {@code hasWindow}，而不是让前端猜负数含义。</p>
 */
@FrozenApi(since = "1.3.0", owner = "agent", status = FrozenApi.Status.DRAFT,
        note = "P138；ops 调试总览/评估台读引擎配置、预算窗口与行动流订阅数")
public interface AgentRuntimeAdminPort {

    /**
     * 项目引擎配置行（JSON 对象：{@code runMode / budgetPerTick / maxStepHours /
     * lastAiBudgetResetAt}）。
     *
     * <p><b>为什么可能返回 {@code null}</b>：引擎配置行是<b>懒创建</b>的——
     * 世界从未推进过的项目压根没有这一行。此时「每 tick 预算」应回落到配置缺省值，
     * 这件事只有调用方知道缺省值，所以这里必须如实说「没有」，不能编一行 0。</p>
     *
     * @param projectId 项目 ID
     *
     * @return 配置 JSON；无引擎行返回 {@code null}
     */
    String engineConfigJson(long projectId);

    /**
     * 项目是否已有引擎配置行（存在性判定；总览页的「已建引擎数」）。
     *
     * <p><b>为什么与 {@link #engineConfigJson} 并存</b>：统计场景要遍历几十个项目，
     * 只要一个布尔值——为此把每行的 JSON 都拼出来是纯浪费（且日志里会多出一堆无用序列化）。</p>
     *
     * @param projectId 项目 ID
     *
     * @return true=已创建
     */
    boolean hasEngineConfig(long projectId);

    /**
     * 预算窗口快照（JSON 对象：{@code tick:{hasWindow,remaining,used,total},
     * episode:{hasWindow,remaining,used}}）。
     *
     * @param projectId 项目 ID
     *
     * @return 预算 JSON（永不为 {@code null}；无窗口时各项按 0/负数语义如实透出）
     */
    String budgetWindowsJson(long projectId);

    /**
     * 行动时间线的活跃 SSE 订阅数。
     *
     * <p><b>为什么要它</b>：调试总览的 {@code activeSse} 是四路之和（行动流 + 日志流 +
     * 事件流 + 沙盘流），前三路都在 ops 自己手里，只有行动流在 agent。少这一路，
     * 「页面上明明开着时间线，总览却显示 0」就会变成长期误报。</p>
     *
     * @return 订阅数（&gt;=0）
     */
    int actionStreamSubscribers();

    /**
     * 该角色「今日计划」的原文（调试台全息详情的「目标块」）。
     *
     * <p><b>为什么放在本端口</b>：计划是 thinking 域写进记忆的产物，读它只需要一次
     * 「按角色取当前计划文本」——它和引擎配置一样属于<b>运行态自省</b>，
     * 而不是需要专门事件/命令面的业务动作。返回值就是模型写下的原文（通常是 JSON），
     * 调试台原样展示，不做结构化（结构化会迫使契约跟随计划格式演进而改）。</p>
     *
     * @param projectId    项目 ID
     *
     * @param characterRef 角色引用（{@code npc:{id}}）
     *
     * @return 计划文本（无计划返回空串，永不 {@code null}）
     */
    String planTodayText(long projectId, String characterRef);
}
