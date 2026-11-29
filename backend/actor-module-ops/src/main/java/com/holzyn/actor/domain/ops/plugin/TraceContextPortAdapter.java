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

package com.holzyn.actor.domain.ops.plugin;

import com.holzyn.actor.domain.debug.service.AiCallContext;
import com.holzyn.actor.domain.ops.trace.TraceContext;
import com.holzyn.actor.shared.dto.AiChatResult;
import com.holzyn.actor.shared.port.TraceContextPort;

import java.util.function.Supplier;

/**
 * {@link TraceContextPort} 的遗留实现桥接（P25）。
 *
 * <p><b>为什么追踪上下文需要端口</b>：{@code TraceContext} 住在 {@code actor-support}，而旧入口
 * {@code AiCallContext} 住 {@code domain.debug}（= ops 构件）——
 * 而记记忆/决策的业务代码全在各自的领域模块里。<b>物理迁移</b>时模块不允许依赖 ops，
 * 于是「模块自己的服务调用 ops 的静态类」这条现状边必须换成契约——清单里把 {@code X -> ops}
 * 记成「只读视图、不端口化」，那说的是<b>耦合预算</b>（诊断读不算业务耦合），
 * 不是「搬家时还能直接 import」。</p>
 *
 * <p><b>为什么是静态委托而不是字段注入</b>：上下文本身就是 ThreadLocal 静态工具，
 * 每次调用都要落到<b>当前线程</b>上；把它做成实例状态只会让「同一个线程两份上下文」成为可能。</p>
 *
 * <p><b>行为等价性</b>：两个方法都是 1:1 直调，不加工、不吞异常、不补默认值。
 * 追踪未开启时上下文自己静默跳过——本类不得引入第二种「是否记录」的判断。</p>
 *
 * <p><b>R4b-B3</b>：追踪动作已改为直调 {@code domain.ops.trace.TraceContext}（唯一状态源；R8-M5 从 actor-support 归位到 ops）；
 * 只有「读当前 trace 的供应商/模型戳」还用 ops 的 {@code AiCallContext.current()}——那是落库实体，
 * 属于 ops 的模型，等 R7 收口。</p>
 */
public class TraceContextPortAdapter implements TraceContextPort {

    /**
     * 在带调用上下文的块内执行一次 AI 调用。
     *
     * @param scene 调用场景
     * @param characterId 角色 ID（可空）
     * @param action AI 调用
     *
     * @return {@code action} 的返回值
     */
    @Override
    public AiChatResult traceAiCall(String scene, Long characterId, Supplier<AiChatResult> action) {
        return TraceContext.run(scene, characterId, action);
    }

    /**
     * 带定向重试序号的 AI 调用（worldgen 的 schema 修复重试）。
     *
     * @param scene 调用场景
     * @param characterId 角色 ID（可空）
     * @param attempt 第几次尝试（{@code <=0} 按 1）
     * @param action AI 调用
     *
     * @return {@code action} 的返回值
     */
    @Override
    public AiChatResult traceAiCall(String scene, Long characterId, int attempt, Supplier<AiChatResult> action) {
        return TraceContext.run(scene, characterId, Math.max(1, attempt), action);
    }

    /**
     * 在外部给定的 trace_id 下执行一段动作（一次任务的多节点共用一条链）。
     *
     * @param traceId 链路 ID（{@code null}/空=匿名 trace）
     * @param action 动作
     */
    @Override
    public void inTrace(String traceId, Runnable action) {
        if (action == null) {
            return;
        }
        // withTrace 自己负责「设置 + finally 恢复外层」：传入 null/空时它生成随机 id，
        // 与「匿名 trace」语义一致，因此这里不要再 beginTrace/endTrace（会二次收口）。
        TraceContext.withTrace(traceId, () -> {
            action.run();
            return null;
        });
    }

    /**
     * 记录一个不调用 AI 的决策环节。
     *
     * @param projectId 项目 ID（可空）
     * @param scene 调用场景
     * @param stepType 环节类型
     * @param content 环节摘要
     * @param durationMs 环节耗时（毫秒）
     */
    @Override
    public void recordStep(Long projectId, String scene, String stepType, String content, long durationMs) {
        TraceContext.recordStep(projectId, scene, stepType, content, durationMs);
    }

    /**
     * 在 trace 上下文内执行一段不产出返回值的动作。
     *
     * @param scene 调用场景
     * @param characterId 角色 ID（可空）
     * @param action 动作
     */
    @Override
    public void traceScope(String scene, Long characterId, Runnable action) {
        if (action == null) {
            return;
        }
        TraceContext.run(scene, characterId, () -> {
            action.run();
            return null;
        });
    }

    /**
     * 带重试序号的作用域。
     *
     * @param scene 调用场景
     *
     * @param characterId 角色 ID（可空）
     *
     * @param attempt 第几次尝试（{@code <=0} 按 1）
     *
     * @param action 动作
     */
    @Override
    public void traceScope(String scene, Long characterId, int attempt, Runnable action) {
        if (action == null) {
            return;
        }
        TraceContext.run(scene, characterId, Math.max(1, attempt), () -> {
            action.run();
            return null;
        });
    }

    /**
     * 带角色与决策输入快照的环节行。
     *
     * @param projectId 项目 ID
     *
     * @param characterId 角色 ID
     *
     * @param scene 调用场景
     *
     * @param stepType 环节类型
     *
     * @param content 环节摘要
     *
     * @param durationMs 环节耗时
     *
     * @param userPrompt 决策输入快照
     */
    @Override
    public void recordStep(Long projectId, Long characterId, String scene, String stepType, String content,
                           long durationMs, String userPrompt) {
        TraceContext.recordStep(projectId, characterId, scene, stepType, content, durationMs, userPrompt);
    }

    /**
     * 当前线程的 trace_id（B5 溯源用；未开启追踪时为空）。
     *
     * @return 当前 trace_id，可空
     */
    @Override
    public String currentTraceId() {
        return TraceContext.currentTraceId();
    }

    /**
     * 保证这一段有 trace：已有则沿用（返回 {@code null}），没有则新开并返回凭据。
     *
     * @return 本段开启的 trace_id；沿用外层时为 {@code null}
     */
    @Override
    public String beginTraceIfAbsent() {
        if (TraceContext.currentTraceId() != null) {
            return null;
        }
        return TraceContext.beginTrace();
    }

    /**
     * 收口自己开的 trace（{@code beginTraceIfAbsent} 的凭据原样传回）。
     *
     * <p>凭据为空 = 不归本段收口，直接返回；凭据与当前线程 trace 不一致时也不收口
     * （中途被换过说明配对已断，硬收会串链）。</p>
     *
     * @param traceId 凭据（可空）
     */
    @Override
    public void endTrace(String traceId) {
        if (traceId == null || !traceId.equals(TraceContext.currentTraceId())) {
            return;
        }
        TraceContext.endTrace();
    }

    /**
     * 当前调用的供应商/模型戳：读 {@code AiCallContext.current()} 的两列。
     *
     * @return 供应商/模型戳；无当前调用时 {@code null}
     */
    @Override
    public com.holzyn.actor.shared.dto.AiCallStamp currentCall() {
        com.holzyn.actor.domain.debug.service.AiCallTrace trace = AiCallContext.current();
        if (trace == null) {
            return null;
        }
        return new com.holzyn.actor.shared.dto.AiCallStamp(trace.getProviderId(), trace.getModel());
    }

    /**
     * 标记当前 trace 为降级产出。
     */
    @Override
    public void markDegraded() {
        TraceContext.markDegraded();
    }

    /**
     * 累积一条数据源。
     *
     * @param source 数据源描述
     */
    @Override
    public void addDataSource(String source) {
        TraceContext.addDataSource(source);
    }
}
