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
import java.util.function.Supplier;

/**
 * AI 调用上下文的**兼容门面**（R4b-B3 起）。
 *
 * <p><b>它现在只做三件事</b>：</p>
 * <ol>
 * <li><b>转发追踪动作</b>到 {@link TraceContext}（{@code run} / {@code withTrace} / {@code beginTrace} /
 * {@code endTrace} / {@code currentTraceId} / {@code recordStep} / {@code markDegraded} /
 * {@code addDataSource}）——追踪状态的唯一存放处已经搬到 {@code actor-support}；</li>
 * <li><b>转发两个业务语义段</b>：{@code holdProactiveSegment} 等六个方法在 R7 已随
 * {@code AgentCallContext} 落位 agent 域而变为**空实现**（保留签名只为不打断存量测试），
 * 新代码一律用 {@code com.holzyn.actor.domain.agent.context.AgentCallContext}；</li>
 * <li><b>把载荷翻译成落库实体</b>：{@link #setSink(Consumer)} 仍收 {@code Consumer<AiCallTrace>}
 * （{@code AiCallTraceService} 与十几个测试都这么注册），内部包一个
 * {@link AiTraceContextPayload} 适配 {@link TraceContext.Sink}。</li>
 * </ol>
 *
 * <p><b>为什么不做成 {@code @Deprecated} 强制下线</b>：{@code actor_ai_call_log} 的写入方
 * （{@code AiCallTraceService}）和 13 个测试仍以它注册 sink；标 `@Deprecated` 只会制造一片
 * 「已知但无人能修」的编译告警。真正的下线判据是 R19 守卫：**新代码不得 import 本类**
 * （{@code TraceContextGuardTest} 守），存量随 R7 的 ops 收口一起走。</p>
 *
 * @see TraceContext
 */
public final class AiCallContext {

    /**
     * 兼容字段：当前注册的落库回调（与 {@link TraceContext} 里的 sink 同步）。
     *
     * <p><b>为什么留这个字段</b>：既有测试会反射保存/恢复它（{@code DecisionCallClientTest}），
     * 用来隔离「别的测试类残留 sink」。删掉字段会让那条隔离逻辑静默失效，测试之间开始互相污染。</p>
     */
    private static volatile Consumer<AiCallTrace> SINK;

    private AiCallContext() {
    }

    /**
     * 注册落库 sink（由 {@code AiCallTraceService} 启动时调用；测试可注入假 sink）。
     *
     * <p>实现上是把这个消费者包成 {@link TraceContext.Sink} 转交给上下文：
     * 一次调用开始时造 {@link AiCallTrace}，块尾把同一个对象交回消费者。</p>
     *
     * @param sink 接收 trace 的消费者（通常=异步写库；{@code null}=注销）
     *
     * @deprecated 新代码请直接用 {@code TraceContext.setSink}（R4b-B3）；本入口只为既有调用点保留
     */
    @Deprecated
    public static void setSink(Consumer<AiCallTrace> sink) {
        SINK = sink;
        TraceContext.setSink(sink == null ? null : new AiTraceSinkAdapter(sink));
    }

    /**
     * 取当前线程正在进行的 trace（网关埋点填充用；无上下文返回 null）。
     *
     * @return 当前 trace（可空）
     *
     * @deprecated 新代码请用 {@code TraceContext.current()}（返回上下文载荷）
     */
    @Deprecated
    public static AiCallTrace current() {
        TraceContext.Payload payload = TraceContext.current();
        return payload instanceof AiTraceContextPayload owned ? owned.trace() : null;
    }

    /**
     * 取当前线程业务动作级 trace_id（无 withTrace/beginTrace 包裹返回 null）。
     *
     * @return 当前 trace_id（可空）
     */
    public static String currentTraceId() {
        return TraceContext.currentTraceId();
    }

    /**
     * 在带调用上下文的块内执行业务动作（追踪状态由 {@link TraceContext} 持有）。
     *
     * @param scene 调用场景
     *
     * @param characterId 角色 ID（可空）
     *
     * @param action 块内动作
     *
     * @param <T> 返回值类型
     *
     * @return 块内动作返回值
     *
     * @deprecated 新代码请用 {@code TraceContext.run}（R4b-B3 / R19）
     */
    @Deprecated
    public static <T> T run(String scene, Long characterId, Supplier<T> action) {
        ensureTracedScope();
        return TraceContext.run(scene, characterId, action);
    }

    /**
     * 带调用上下文 + 重试尝试序号执行业务动作。
     *
     * @param scene 调用场景
     *
     * @param characterId 角色 ID（可空）
     *
     * @param attempt 重试尝试序号
     *
     * @param action 块内动作
     *
     * @param <T> 返回值类型
     *
     * @return 块内动作返回值
     *
     * @deprecated 新代码请用 {@code TraceContext.run(..., attempt, ...)}
     */
    @Deprecated
    public static <T> T run(String scene, Long characterId, int attempt, Supplier<T> action) {
        ensureTracedScope();
        return TraceContext.run(scene, characterId, attempt, action);
    }

    /**
     * 兼容语义：旧实现里 {@code run} 块内**一定有**一个 trace 对象（哪怕没人接收）
     * ——网关的 {@code AiCallTraceService.begin()} 正是靠它把「上下文 trace」与「兜底 trace」区分开。
     * 上下文搬到 support 之后，载荷由落库口创建，因此没有落库口时必须补一个「只造不落」的适配器，
     * 否则 {@code begin()} 会误判成「无上下文」，把 scene 退化成 {@code chat}（实测：
     * {@code AiCallTraceServiceTestUsageHookTest} 两条用例因此变红）。
     *
     * <p>只对 {@code run} 生效：{@code recordStep} 的旧语义就是「没有 sink 直接跳过」。</p>
     */
    private static void ensureTracedScope() {
        if (!TraceContext.enabled()) {
            Consumer<AiCallTrace> sink = SINK;
            TraceContext.setSink(new AiTraceSinkAdapter(sink == null ? trace -> { } : sink));
        }
    }

    /**
     * 以业务动作级 trace_id 包裹一次业务动作（转发 {@link TraceContext#withTrace}）。
     *
     * @param traceId 业务动作级 trace_id（null/空白则生成新 UUID）
     *
     * @param action 块内业务动作
     *
     * @param <T> 返回值类型
     *
     * @return 块内动作返回值
     *
     * @deprecated 新代码请用 {@code TraceContext.withTrace}
     */
    @Deprecated
    public static <T> T withTrace(String traceId, Supplier<T> action) {
        return TraceContext.withTrace(traceId, action);
    }

    /**
     * 命令式开启业务动作级 trace_id（转发 {@link TraceContext#beginTrace}）。
     *
     * @return 生成的 trace_id
     */
    public static String beginTrace() {
        return TraceContext.beginTrace();
    }

    /**
     * 命令式结束业务动作级 trace_id（转发 {@link TraceContext#endTrace}）。
     */
    public static void endTrace() {
        TraceContext.endTrace();
    }

    /**
     * 记录一个非 AI 环节（转发 {@link TraceContext#recordStep}）。
     *
     * @param projectId 项目 ID（可空）
     *
     * @param scene 调用场景
     *
     * @param stepType 环节类型
     *
     * @param content 环节摘要
     *
     * @param durationMs 环节耗时（毫秒）
     */
    public static void recordStep(Long projectId, String scene, String stepType, String content, long durationMs) {
        TraceContext.recordStep(projectId, scene, stepType, content, durationMs);
    }

    /**
     * 记录一个非 AI 环节，并附带决策输入快照（转发）。
     *
     * @param projectId 项目 ID（可空）
     *
     * @param scene 调用场景
     *
     * @param stepType 环节类型
     *
     * @param content 环节摘要
     *
     * @param durationMs 环节耗时（毫秒）
     *
     * @param userPrompt 决策输入快照（可空）
     */
    public static void recordStep(Long projectId, String scene, String stepType, String content,
                                  long durationMs, String userPrompt) {
        TraceContext.recordStep(projectId, scene, stepType, content, durationMs, userPrompt);
    }

    /**
     * 记录一个非 AI 环节，并显式带上所属角色（转发）。
     *
     * @param projectId 项目 ID（可空）
     *
     * @param characterId 角色 ID（可空）
     *
     * @param scene 调用场景
     *
     * @param stepType 环节类型
     *
     * @param content 环节摘要
     *
     * @param durationMs 环节耗时（毫秒）
     *
     * @param userPrompt 决策输入快照（可空）
     */
    public static void recordStep(Long projectId, Long characterId, String scene, String stepType,
                                  String content, long durationMs, String userPrompt) {
        TraceContext.recordStep(projectId, characterId, scene, stepType, content, durationMs, userPrompt);
    }

    /**
     * 累积一条感知组装数据源（转发 {@link TraceContext#addDataSource}）。
     *
     * @param source 数据源描述
     */
    public static void addDataSource(String source) {
        TraceContext.addDataSource(source);
    }

    /**
     * 持有主动记忆检索结果段（【主动想起】段文本；空白忽略）。
     *
     * @param segment 主动检索段文本（可空/空白=不持有）
     * @deprecated R7 起业务语义段归 {@code AgentCallContext}（agent 域）；本方法仅为兼容旧测试保留的空实现，
     *             新代码禁止调用。
     */
    @Deprecated
    public static void holdProactiveSegment(String segment) {
        // R7：实现已搬到 com.holzyn.actor.domain.agent.context.AgentCallContext
    }

    /**
     * 读取当前线程主动记忆检索结果段（可空；不消费）。
     *
     * @return 恒为 {@code null}（R7 起实现归 {@code AgentCallContext}）
     * @deprecated 同 {@link #holdProactiveSegment(String)}
     */
    @Deprecated
    public static String readProactiveSegment() {
        return null;
    }

    /**
     * 清除当前线程主动记忆检索结果段（业务动作完成后调用，防虚拟线程复用泄漏）。
     *
     * @deprecated 同 {@link #holdProactiveSegment(String)}
     */
    @Deprecated
    public static void clearProactiveSegment() {
        // R7：实现已搬到 com.holzyn.actor.domain.agent.context.AgentCallContext
    }

    /**
     * 持有 MUSE 策略切换结果段（【策略偏好】段文本；空白忽略）。
     *
     * @param segment 策略偏好段文本（可空/空白=不持有）
     * @deprecated 同 {@link #holdProactiveSegment(String)}
     */
    @Deprecated
    public static void holdStrategyPreference(String segment) {
        // R7：实现已搬到 com.holzyn.actor.domain.agent.context.AgentCallContext
    }

    /**
     * 读取当前线程 MUSE 策略切换结果段（可空；不消费）。
     *
     * @return 恒为 {@code null}（R7 起实现归 {@code AgentCallContext}）
     * @deprecated 同 {@link #holdProactiveSegment(String)}
     */
    @Deprecated
    public static String readStrategyPreference() {
        return null;
    }

    /**
     * 清除当前线程 MUSE 策略切换结果段（业务动作完成后调用，防虚拟线程复用泄漏）。
     *
     * @deprecated 同 {@link #holdProactiveSegment(String)}
     */
    @Deprecated
    public static void clearStrategyPreference() {
        // R7：实现已搬到 com.holzyn.actor.domain.agent.context.AgentCallContext
    }

    /**
     * 标记当前调用为降级（转发 {@link TraceContext#markDegraded}）。
     */
    public static void markDegraded() {
        TraceContext.markDegraded();
    }

}
