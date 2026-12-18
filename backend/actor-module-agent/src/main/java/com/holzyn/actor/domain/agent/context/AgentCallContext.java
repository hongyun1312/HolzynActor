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

package com.holzyn.actor.domain.agent.context;

import com.holzyn.actor.shared.dto.ai.AiCallStamp;
import com.holzyn.actor.shared.port.TraceContextPort;

import java.util.Deque;
import java.util.LinkedList;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

/**
 * agent 侧调用上下文（新增）：把 {@link TraceContextPort} 收敛成静态调用点，
 * 并保管只属于决策链的线程内片段（主动想起段 / 策略偏好段）。
 *
 * <p><b>为什么是静态门面而不是给 22 个类各加一个构造参数</b>：追踪调用点有 80 余处、分布在
 * 22 个类里，其中 9 个类是「{@code @Component} + 可选依赖 {@code @Autowired(required=false)} 字段」
 * 的遗留形态。逐类加构造参数会同时造出两件事：① ArchUnit R03（禁字段注入）冻结库**新增** 9 条，
 * 而冻结库只减不增；② 20 个测试类的构造点全部被打断（这些类的构造参数已经 15–20 个）。
 * 本类保留「静态调用点」这一形状（与迁移前的 {@code AiCallContext} 完全一致），但**实现换成契约**：
 * 装配期由 {@link AgentTraceBinder} 绑定一次，未绑定时所有方法退化为空操作——
 * 与旧 {@code AiCallContext} 在「未注册 sink」时的行为逐位一致。</p>
 *
 * <p><b>为什么决策片段也要在这里</b>：{@code proactive_memory} / {@code strategy_preference}
 * 是<b>决策链内部</b>的线程传递（主动检索服务算出的段，交给同一线程后续的模板渲染读走）。
 * 它们从来就不是「追踪」语义，只是历史上前者借住了 {@code AiCallContext} 的 ThreadLocal 口袋；
 * 搬到本类后，跨模块的追踪上下文里不再残留 agent 的业务状态。</p>
 *
 * <p><b>线程语义</b>：所有状态都在调用线程上；跨线程（虚拟线程 SSE）读取为空属于既定口径，
 * 与迁移前一致。片段必须在同一业务动作的 {@code finally} 里清理，否则线程复用会串味。</p>
 */
public final class AgentCallContext {

    /** 追踪端口（装配期绑定；未绑定时全部退化为空操作）。 */
    private static final AtomicReference<TraceContextPort> PORT = new AtomicReference<>();

    /** 命令式 trace 配对栈（{@link #beginTrace()} / {@link #endTrace()} 各自配对）。 */
    private static final ThreadLocal<Deque<String>> TRACE_STACK =
            ThreadLocal.withInitial(LinkedList::new);

    /** 主动记忆检索段（决策循环自问环节产出，模板 {@code {{proactive_memory}}} 读走）。 */
    private static final ThreadLocal<String> PROACTIVE_SEGMENT = new ThreadLocal<>();

    /** MUSE 策略偏好段（保真/激进，模板 {@code {{strategy_preference}}} 读走）。 */
    private static final ThreadLocal<String> STRATEGY_PREFERENCE = new ThreadLocal<>();

    private AgentCallContext() {
    }

    /**
     * 绑定追踪端口（由 {@link AgentTraceBinder} 在装配期调用一次）。
     *
     * @param port 追踪端口（可空＝解绑，全部调用退化为空操作）
     */
    public static void bind(TraceContextPort port) {
        PORT.set(port);
    }

    /**
     * 在带调用上下文的块内执行一次 AI 调用。
     *
     * @param scene 调用场景
     *
     * @param characterId 角色 ID（可空）
     *
     * @param action 真正的 AI 调用
     *
     * @param <T> 返回类型
     *
     * @return {@code action} 的返回值
     */
    @SuppressWarnings("unchecked")
    public static <T> T run(String scene, Long characterId, Supplier<T> action) {
        TraceContextPort port = PORT.get();
        if (port == null) {
            return action.get();
        }
        Object[] out = new Object[1];
        port.traceScope(scene, characterId, () -> out[0] = action.get());
        return (T) out[0];
    }

    /**
     * 同 {@link #run(String, Long, Supplier)}，但带定向重试序号。
     *
     * @param scene 调用场景
     *
     * @param characterId 角色 ID（可空）
     *
     * @param attempt 第几次尝试（{@code <=0} 按 1）
     *
     * @param action 真正的 AI 调用
     *
     * @param <T> 返回类型
     *
     * @return {@code action} 的返回值
     */
    @SuppressWarnings("unchecked")
    public static <T> T run(String scene, Long characterId, int attempt, Supplier<T> action) {
        TraceContextPort port = PORT.get();
        if (port == null) {
            return action.get();
        }
        Object[] out = new Object[1];
        port.traceScope(scene, characterId, attempt, () -> out[0] = action.get());
        return (T) out[0];
    }

    /**
     * 在指定 {@code trace_id} 下执行一段动作（{@code null}/空＝匿名 trace）。
     *
     * @param traceId 链路 ID
     *
     * @param action 动作
     *
     * @param <T> 返回类型
     *
     * @return {@code action} 的返回值
     */
    @SuppressWarnings("unchecked")
    public static <T> T withTrace(String traceId, Supplier<T> action) {
        TraceContextPort port = PORT.get();
        if (port == null) {
            return action.get();
        }
        Object[] out = new Object[1];
        port.inTrace(traceId, () -> out[0] = action.get());
        return (T) out[0];
    }

    /**
     * 开一条命令式 trace（与 {@link #endTrace()} 配对；沿用外层 trace 时记录空凭据）。
     */
    public static void beginTrace() {
        TraceContextPort port = PORT.get();
        if (port == null) {
            return;
        }
        TRACE_STACK.get().push(port.beginTraceIfAbsent());
    }

    /**
     * 收口 {@link #beginTrace()} 开的那一条（配对栈保证嵌套不乱）。
     */
    public static void endTrace() {
        TraceContextPort port = PORT.get();
        if (port == null) {
            return;
        }
        Deque<String> stack = TRACE_STACK.get();
        String owned = stack.isEmpty() ? null : stack.pop();
        port.endTrace(owned);
    }

    /**
     * 当前线程的 trace_id（未开启追踪时为空）。
     *
     * @return 当前 trace_id，可空
     */
    public static String currentTraceId() {
        TraceContextPort port = PORT.get();
        return port == null ? null : port.currentTraceId();
    }

    /**
     * 当前调用的供应商/模型戳（流式回复的元事件用）。
     *
     * @return 供应商/模型戳；无当前调用时 {@code null}
     */
    public static AiCallStamp currentStamp() {
        TraceContextPort port = PORT.get();
        return port == null ? null : port.currentCall();
    }

    /**
     * 记录一个非 AI 决策环节。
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
        TraceContextPort port = PORT.get();
        if (port != null) {
            port.recordStep(projectId, scene, stepType, content, durationMs);
        }
    }

    /**
     * 记录一个非 AI 决策环节（带角色与决策输入快照）。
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
    public static void recordStep(Long projectId, Long characterId, String scene, String stepType, String content,
                                  long durationMs, String userPrompt) {
        TraceContextPort port = PORT.get();
        if (port != null) {
            port.recordStep(projectId, characterId, scene, stepType, content, durationMs, userPrompt);
        }
    }

    /**
     * 累积一条数据源（随下一次环节行落库）。
     *
     * @param source 数据源描述
     */
    public static void addDataSource(String source) {
        TraceContextPort port = PORT.get();
        if (port != null) {
            port.addDataSource(source);
        }
    }

    /**
     * 把当前 trace 标记为降级产出（AI 失败后走程序化兜底）。
     */
    public static void markDegraded() {
        TraceContextPort port = PORT.get();
        if (port != null) {
            port.markDegraded();
        }
    }

    // ==================== 决策链片段（agent 内部线程传递，不属追踪语义） ====================

    /**
     * 暂存主动记忆检索段。
     *
     * @param segment 段文本（可空）
     */
    public static void holdProactiveSegment(String segment) {
        PROACTIVE_SEGMENT.set(segment);
    }

    /**
     * 读取主动记忆检索段。
     *
     * @return 段文本；未产出时为 {@code null}
     */
    public static String readProactiveSegment() {
        return PROACTIVE_SEGMENT.get();
    }

    /**
     * 清理主动记忆检索段（决策生成完成后必须调用）。
     */
    public static void clearProactiveSegment() {
        PROACTIVE_SEGMENT.remove();
    }

    /**
     * 暂存策略偏好段。
     *
     * @param segment 段文本（可空）
     */
    public static void holdStrategyPreference(String segment) {
        STRATEGY_PREFERENCE.set(segment);
    }

    /**
     * 读取策略偏好段。
     *
     * @return 段文本；未产出时为 {@code null}
     */
    public static String readStrategyPreference() {
        return STRATEGY_PREFERENCE.get();
    }

    /**
     * 清理策略偏好段（决策生成完成后必须调用）。
     */
    public static void clearStrategyPreference() {
        STRATEGY_PREFERENCE.remove();
    }
}
