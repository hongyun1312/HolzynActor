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
import com.holzyn.actor.shared.dto.agent.EngineDecisionCommand;

/**
 * 世界 tick 到点决策契约（P151；P2a 世界推进端口化）。
 *
 * <p><b>为什么要独立于 {@link AgentRuntimePort}</b>：后者的消费方是 npc 的状态推进，
 * 它需要的是四类运行时「通知」；而本契约只服务世界推进一个调用方——「到点了，让这个角色
 * 想一次」。把 trigger 塞进 {@code AgentRuntimePort}，会让 npc 也看见一个它不该调的入口，
 * 还会把 {@code AgentTrigger}/{@code DecisionContext} 两个角色领域类型带进更宽的消费面。</p>
 *
 * <p><b>为什么 batch 标记也在这里</b>：两个静态标记只服务于「世界引擎异步派发决策任务」
 * 这一个场景；单独开一个 {@code AgentBatchPort} 会多一个 bean、多一次装配，语义也被切碎。
 * 它们与 trigger 共用同一个「当前线程正在执行引擎决策」语义，放在一起才不会用错。</p>
 *
 * <p><b>线程语义</b>：{@link #markBatchDispatch()} / {@link #clearBatchDispatch()} 是
 * thread-local 标记，必须在执行决策任务的<b>同一线程</b>调用，且必须成对（clear 放 finally）。
 * 禁止跨线程传递：标记的意义就是告诉运行时「本线程不在 tick 屏障内、预算走批次命名空间」，
 * 换一个线程就变成了另一条执行链。</p>
 *
 * <p><b>异常语义</b>：{@link #triggerEngineTick} 原样透传决策链异常——世界引擎的 catch
 * 负责「入队重试 / 缺失留痕」，适配器吞掉会改变失败处置。</p>
 */
@FrozenApi(since = "1.2.0", owner = "agent", status = FrozenApi.Status.DRAFT,
        note = "P151；世界 tick 到点决策，替代 WorldEngine 直连 AgentRuntime")
public interface AgentDecisionPort {

    /**
     * 触发一次世界引擎到点决策（同步；AI 调用在事务外，由提供方决策链自己负责）。
     *
     * @param command 决策命令（非空）
     */
    void triggerEngineTick(EngineDecisionCommand command);

    /**
     * 标记当前线程处于引擎异步决策批次（委托运行时 thread-local 标记）。
     *
     * <p>标记期间决策不进 tick 屏障、预算走独立批次命名空间；必须在执行任务的同一线程调用。</p>
     */
    void markBatchDispatch();

    /**
     * 清除当前线程的异步批次标记（必须与 {@link #markBatchDispatch()} 成对，finally 调用）。
     */
    void clearBatchDispatch();
}
