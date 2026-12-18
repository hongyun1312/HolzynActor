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

package com.holzyn.actor.shared.port.kernel;

import com.holzyn.actor.shared.contract.FrozenApi;


/**
 * 事务提交后执行契约（legacy {@code common.AfterCommit}）。
 *
 * <p><b>为什么需要它</b>：{@code AfterCommit.runAfterCommit} 依赖 Spring 的
 * {@code TransactionSynchronizationManager}——插件不许 import Spring 事务设施，也不能假设调用方
 * 一定在事务里。把「什么时候真的执行」这件事交给适配器判断（有事务则挂同步、无事务立即执行），
 * 调用方只表达意图。</p>
 *
 * <p><b>为什么参数带 {@code what}</b>：这些动作发生在事务边界之后，一旦抛异常就没有调用栈可看。
 * {@code what} 是唯一能把「是哪一个后置动作炸了」写进日志的线索，不许省略。</p>
 */
@FrozenApi(since = "1.2.0", owner = "platform", status = FrozenApi.Status.DRAFT,
        note = "R3-B2b；legacy common.AfterCommit 的调用侧语义")
public interface AfterCommitPort {

    /**
     * 注册一个「当前事务提交后执行」的动作；不在事务中则立即执行。
     *
     * @param what 动作名（写日志用，非空）
     *
     * @param action 待执行动作（非空）
     */
    void runAfterCommit(String what, Runnable action);
}
