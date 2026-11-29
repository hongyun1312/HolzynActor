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

import com.holzyn.actor.shared.contract.FrozenApi;


/**
 * AI 调用追踪端口。
 *
 * <p>为什么追踪要做成端口：{@code actor_ai_call_log} 的写入方是调试/可观测域（ops），
 * 而网关只是「埋点的人」。把追踪服务直接注入网关，等于让 infra-ai 编译期依赖 ops——
 * 这正是 B1 要消掉的那类边。</p>
 *
 * <p>为什么 {@link #begin} 可能返回 {@code null}：追踪未启用时历史行为就是「不记录、继续跑」
 * （网关里 5 处 {@code if (trace != null)} 判断），把它改成空句柄会悄悄改变日志行为。</p>
 */
@FrozenApi(since = "1.2.0", owner = "infra-ai", status = FrozenApi.Status.DRAFT)
public interface AiTracePort {

    /**
     * 开启一次 AI 调用追踪（场景取默认 chat/chat_stream）。
     *
     * @param projectId 项目 ID（可空）
     *
     * @return 追踪句柄；追踪未启用时返回 null
     */
    AiTraceHandle begin(Long projectId);

    /**
     * 开启一次指定场景的追踪（如 embedding）。
     *
     * @param projectId 项目 ID（可空）
     *
     * @param scene 场景
     *
     * @return 追踪句柄；追踪未启用时返回 null
     */
    AiTraceHandle beginScene(Long projectId, String scene);

    /**
     * 结束并提交追踪（同步立即落库，供调用方在 finally 里收尾）。
     *
     * @param handle 追踪句柄（可空，null 时忽略）
     */
    void end(AiTraceHandle handle);

    /**
     * 当前线程正在进行的追踪（由 {@code AiCallContext.run} 包裹时存在）。
     *
     * @return 当前句柄；无上下文返回 null
     */
    AiTraceHandle current();

    /**
     * 当前线程的决策链路 trace_id。
     *
     * @return trace_id；无上下文返回 null
     */
    String currentTraceId();

    /**
     * 追踪是否启用。
     *
     * @return true=启用
     */
    boolean enabled();

    /**
     * 单段 prompt/response 的落库截断上限。
     *
     * @return 字符数上限（&lt;=0 表示不截断）
     */
    int maxPromptChars();
}
