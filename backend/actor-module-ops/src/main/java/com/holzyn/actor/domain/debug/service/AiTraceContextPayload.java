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

package com.holzyn.actor.domain.debug.service;

import com.holzyn.actor.domain.ops.trace.TraceContext;

/**
 * {@link AiCallTrace} 到追踪上下文载荷（{@link TraceContext.Payload}）的适配。
 *
 * <p><b>为什么需要这一层</b>：{@code AiCallTrace} 的写入面（{@code setTraceId} / {@code setAttempt} /
 * {@code setContextOwned} / {@code markInvoked} / {@code setDegraded}）是**包内可见**的——
 * 它们是「只有追踪服务自己能改」的字段，公开出去会让任何拿到实体的类都能改写一条即将落库的记录。
 * 若让实体直接 {@code implements TraceContext.Payload}，这六个方法就必须变 public。
 * 适配器留在同包内，既能实现上下文载荷，又不动实体的可见性。</p>
 *
 * <p><b>为什么不把字段搬进 support</b>：{@code actor_ai_call_log} 的列是 ops 的落库模型
 * （detail_json / 截断 / 用量），搬走等于把一张表的所有权拆成两半。</p>
 */
final class AiTraceContextPayload implements TraceContext.Payload {

    /** 被适配的在途 trace（非 null）。 */
    private final AiCallTrace trace;

    /**
     * 构造。
     *
     * @param trace 在途 trace（非 null）
     */
    AiTraceContextPayload(AiCallTrace trace) {
        this.trace = trace;
    }

    /**
     * 取回被适配的实体（{@link AiCallContext#current()} 与落库口提交时用）。
     *
     * @return 在途 trace
     */
    AiCallTrace trace() {
        return trace;
    }

    @Override
    public void assignTraceId(String traceId) {
        trace.setTraceId(traceId);
    }

    @Override
    public void assignAttempt(int attempt) {
        trace.setAttempt(attempt);
    }

    @Override
    public void markContextOwned() {
        trace.setContextOwned(true);
    }

    @Override
    public void markInvoked() {
        trace.markInvoked();
    }

    @Override
    public void markDegraded() {
        trace.setDegraded(true);
    }

    @Override
    public void appendDataSource(String source) {
        trace.addDataSource(source);
    }
}
