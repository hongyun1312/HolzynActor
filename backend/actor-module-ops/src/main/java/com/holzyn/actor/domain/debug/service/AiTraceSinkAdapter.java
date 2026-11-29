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

import java.util.function.Consumer;

/**
 * 把「{@code Consumer<AiCallTrace>} 落库回调」适配成追踪上下文的 {@link TraceContext.Sink}。
 *
 * <p><b>为什么保留 {@code Consumer<AiCallTrace>} 这个形状</b>：{@code AiCallTraceService} 与
 * 十几个测试都按它注册 sink（{@code AiCallContext.setSink(traces::add)}）。R4b-B3 只搬实现，
 * 不改调用方签名——真要改，等 R7 把 ops 的落库面整体收口时一起做。</p>
 *
 * <p><b>为什么 step 载荷在这里造</b>：{@code recordStep} 需要的字段（projectId / stepType / content /
 * 耗时 / 决策输入快照）都是落库模型的一部分；上下文只负责「什么时候写、写谁的 trace_id」。</p>
 */
final class AiTraceSinkAdapter implements TraceContext.Sink {

    /** 落库回调（非 null）。 */
    private final Consumer<AiCallTrace> consumer;

    /**
     * 构造。
     *
     * @param consumer 落库回调（非 null）
     */
    AiTraceSinkAdapter(Consumer<AiCallTrace> consumer) {
        this.consumer = consumer;
    }

    @Override
    public TraceContext.Payload newCall(String scene, Long characterId, int attempt) {
        return new AiTraceContextPayload(new AiCallTrace(scene, characterId));
    }

    @Override
    public TraceContext.Payload newStep(Long projectId, Long characterId, String scene, String stepType,
                                        String content, long durationMs, String userPrompt) {
        AiCallTrace trace = new AiCallTrace(scene, characterId);
        trace.setProjectId(projectId);
        trace.setStepType(stepType);
        trace.setContent(content);
        trace.setDurationMs((int) Math.min(Integer.MAX_VALUE, durationMs));
        trace.setUserPrompt(userPrompt);
        return new AiTraceContextPayload(trace);
    }

    @Override
    public void submit(TraceContext.Payload payload) {
        if (payload instanceof AiTraceContextPayload owned) {
            consumer.accept(owned.trace());
        }
    }
}
