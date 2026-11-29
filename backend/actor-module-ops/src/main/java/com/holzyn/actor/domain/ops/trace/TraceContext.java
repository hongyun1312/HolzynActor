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

package com.holzyn.actor.domain.ops.trace;

import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * AI 调用追踪上下文的唯一落点（静态 ThreadLocal 门面）。
 *
 * <p><b>为什么在 ops 构件而不是 {@code actor-support}</b>（R8-M5 归位）：
 * {@code support} 的准入边界要求「每个公共类型至少被 2 个构件复用」——R8 把
 * {@code TraceContextPortAdapter} 下沉到本构件后，直接引用本类的只剩 ops 一个；
 * 其余业务模块一律走 {@code shared.port.TraceContextPort}（契约），不再看见静态门面。
 * 而载荷是 ops 的落库模型（{@code AiCallTrace} + {@code actor_ai_call_log}），
 * 放在契约层会把 ops 类型拖进 {@code shared}。故本类归唯一消费方 ops，
 * 与 {@code TraceContextPortAdapter} 同域。</p>
 *
 * <p><b>唯一性</b>：本类是全仓「当前 trace」的唯一状态源。ops 的 {@code AiCallContext} 退化为
 * 兼容门面（只保留两个业务语义段：主动想起 / 策略偏好），全部追踪动作转发到这里。
 * <b>其它构件不得直接 import 本类</b>（只能走 {@code TraceContextPort}），
 * 由 {@code TraceContextGuardTest}（R19）守着。</p>
 *
 * <p><b>为什么载荷/落库口/快照是嵌套类型而不是三个顶层 public 类型</b>：ops 的公共面越小越好，
 * 这三者只通过本类使用（落库方实现 {@link Sink}、读 {@link Snapshot}），
 * 单独抽成顶层类型只会让「公共面」变大而不增加任何复用；
 * 嵌套让「本包对外只有一件事：追踪上下文」在字节码层面就成立。</p>
 *
 * <p><b>三层语义</b>（沿用 B5 立基的口径，逐位不变）</p>
 * <ul>
 * <li><b>业务动作级 trace_id 贯穿</b>：{@link #withTrace} 包裹一次业务动作，块内所有
 * {@link #run} 创建的调用共享同一 trace_id；{@link #beginTrace} / {@link #endTrace} 是命令式版本，
 * 按栈配对，内层 begin/end 不误伤外层；</li>
 * <li><b>重试 attempt 维度</b>：{@link #run(String, Long, int, Supplier)} 指定尝试序号；</li>
 * <li><b>非 AI 环节</b>：{@link #recordStep} 为感知组装/行动执行/事件发布写一条 step 行。</li>
 * </ul>
 *
 * <p><b>未注册 sink 时零开销直通</b>：埋点关闭时历史行为是「不记录、继续跑」，
 * 因此 {@link #run} 直接执行 body、不分配任何载荷。</p>
 */
public final class TraceContext {

    /** 数据源累积上限（防膨胀；与旧实现的 20 条同口径）。 */
    private static final int MAX_DATA_SOURCES = 20;

    /** 当前线程在途载荷（{@code run} 块内存在）。 */
    private static final ThreadLocal<Payload> CURRENT = new ThreadLocal<>();

    /** 当前线程业务动作级 trace_id（{@code withTrace}/{@code beginTrace} 设置，{@code run} 继承）。 */
    private static final ThreadLocal<String> TRACE_ID = new ThreadLocal<>();

    /** 命令式 begin/end 的嵌套配对栈（end 恢复 begin 前的外层 trace_id）。 */
    private static final ThreadLocal<Deque<String>> TRACE_STACK =
            ThreadLocal.withInitial(LinkedList::new);

    /** 当前调用帧（scene/角色/尝试）：{@link #snapshot()} 用；载荷字段由落库方解释。 */
    private static final ThreadLocal<Frame> FRAME = new ThreadLocal<>();

    /** 当前调用是否已被标记降级（{@link #snapshot()} 用）。 */
    private static final ThreadLocal<Boolean> DEGRADED = ThreadLocal.withInitial(() -> Boolean.FALSE);

    /** 尚未被消费的数据源描述（下一次 run/recordStep 复制进载荷并清空）。 */
    private static final ThreadLocal<List<String>> DATA_SOURCES =
            ThreadLocal.withInitial(ArrayList::new);

    /** 落库口（ops 启动注册；测试可注入假实现）。 */
    private static volatile Sink SINK;

    private TraceContext() {
    }

    /**
     * 注册落库口（由 ops 的追踪服务在启动时调用）。
     *
     * @param sink 落库口（{@code null}=注销，后续调用直通不记录）
     */
    public static void setSink(Sink sink) {
        SINK = sink;
    }

    /**
     * 追踪是否启用（已注册落库口）。
     *
     * @return true=会记录
     */
    public static boolean enabled() {
        return SINK != null;
    }

    /**
     * 当前线程在途载荷（网关埋点填充用；无上下文返回 null）。
     *
     * @return 在途载荷（可空）
     */
    public static Payload current() {
        return CURRENT.get();
    }

    /**
     * 当前线程业务动作级 trace_id（无 withTrace/beginTrace 包裹返回 null）。
     *
     * @return 当前 trace_id（可空）
     */
    public static String currentTraceId() {
        return TRACE_ID.get();
    }

    /**
     * 在带调用上下文的块内执行业务动作（{@link #run} 的简写：attempt=1）。
     *
     * @param scene 调用场景
     *
     * @param characterId 角色 ID（可空）
     *
     * @param body 块内动作
     *
     * @param <T> 返回值类型
     *
     * @return 块内动作返回值
     */
    public static <T> T run(String scene, Long characterId, Supplier<T> body) {
        return run(scene, characterId, 1, body);
    }

    /**
     * 在带调用上下文 + 尝试序号的块内执行业务动作：块结束（finally）统一提交载荷。
     *
     * <p><b>为什么未注册 sink 时直接执行 body</b>：不记录时连载荷都不该造——否则
     * {@link #markDegraded} 会写进一个永远不会被提交的对象，看日志的人会以为「降级已记录」。</p>
     *
     * @param scene 调用场景
     *
     * @param characterId 角色 ID（可空）
     *
     * @param attempt 尝试序号（原样写入载荷，钳制口径在调用方）
     *
     * @param body 块内动作
     *
     * @param <T> 返回值类型
     *
     * @return 块内动作返回值
     */
    public static <T> T run(String scene, Long characterId, int attempt, Supplier<T> body) {
        Sink sink = SINK;
        if (sink == null) {
            return body.get();
        }
        Payload payload = sink.newCall(scene, characterId, attempt);
        // 三个归属字段由上下文统一写入（落库方只负责「造一个空载荷」和「怎么提交」）：
        // traceId/attempt 是上下文的输入，contextOwned 是「谁负责提交」的约定。
        payload.assignTraceId(TRACE_ID.get());
        payload.assignAttempt(attempt);
        payload.markContextOwned();
        for (String source : takeDataSources()) {
            payload.appendDataSource(source);
        }
        Payload prev = CURRENT.get();
        Frame prevFrame = FRAME.get();
        Boolean prevDegraded = DEGRADED.get();
        CURRENT.set(payload);
        FRAME.set(new Frame(scene, characterId, attempt));
        DEGRADED.set(Boolean.FALSE);
        try {
            return body.get();
        } finally {
            restore(CURRENT, prev);
            restore(FRAME, prevFrame);
            DEGRADED.set(prevDegraded);
            sink.submit(payload);
        }
    }

    /**
     * 以业务动作级 trace_id 包裹一次业务动作（null/空白则生成新 UUID）。
     *
     * @param traceId 业务动作级 trace_id（可空）
     *
     * @param body 块内业务动作（可含多次 run / recordStep）
     *
     * @param <T> 返回值类型
     *
     * @return 块内动作返回值
     */
    public static <T> T withTrace(String traceId, Supplier<T> body) {
        String prev = TRACE_ID.get();
        TRACE_ID.set(traceId == null || traceId.isBlank() ? UUID.randomUUID().toString() : traceId);
        try {
            return body.get();
        } finally {
            restoreTraceId(prev);
        }
    }

    /**
     * 命令式开启业务动作级 trace_id（保存外层到配对栈）。
     *
     * @return 生成的 trace_id
     */
    public static String beginTrace() {
        TRACE_STACK.get().push(TRACE_ID.get());
        String id = UUID.randomUUID().toString();
        TRACE_ID.set(id);
        return id;
    }

    /**
     * 命令式结束业务动作级 trace_id（与 {@link #beginTrace} 按栈配对；无配对时兜底移除）。
     */
    public static void endTrace() {
        Deque<String> stack = TRACE_STACK.get();
        if (stack.isEmpty()) {
            TRACE_ID.remove();
        } else {
            restoreTraceId(stack.pop());
        }
    }

    /**
     * 记录一个非 AI 环节（感知组装 / 行动执行 / 事件发布等）。
     *
     * <p>写一条 step 明确的追踪行（token=0、status=success），trace_id 继承当前业务动作级 id；
     * 未注册 sink 时静默跳过。</p>
     *
     * @param projectId 项目 ID（可空）
     *
     * @param scene 调用场景
     *
     * @param stepType 环节类型（null 由落库方回退默认值）
     *
     * @param content 环节摘要
     *
     * @param durationMs 环节耗时（毫秒，&lt;=0 记 0）
     */
    public static void recordStep(Long projectId, String scene, String stepType, String content,
                                  long durationMs) {
        recordStep(projectId, scene, stepType, content, durationMs, null);
    }

    /**
     * 记录一个非 AI 环节，并附带决策输入快照。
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
        recordStep(projectId, null, scene, stepType, content, durationMs, userPrompt);
    }

    /**
     * 记录一个非 AI 环节，并显式带上所属角色。
     *
     * @param projectId 项目 ID（可空）
     *
     * @param characterId 角色 ID（可空=项目级步骤）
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
        Sink sink = SINK;
        if (sink == null) {
            return;
        }
        Payload payload = sink.newStep(projectId, characterId,
                scene == null || scene.isBlank() ? "step" : scene,
                stepType,
                content == null || content.isBlank() ? null : content,
                Math.max(0, Math.min(Integer.MAX_VALUE, durationMs)),
                userPrompt);
        payload.assignTraceId(TRACE_ID.get());
        for (String source : takeDataSources()) {
            payload.appendDataSource(source);
        }
        payload.markInvoked();
        payload.markContextOwned();
        sink.submit(payload);
    }

    /**
     * 追加一条数据源描述（帧 / 记忆 / 实体 / 刺激；空白忽略，最多 {@value #MAX_DATA_SOURCES} 条）。
     *
     * @param source 数据源描述
     */
    public static void addDataSource(String source) {
        if (source == null || source.isBlank()) {
            return;
        }
        List<String> list = DATA_SOURCES.get();
        if (list.size() < MAX_DATA_SOURCES) {
            list.add(source);
        }
    }

    /**
     * 标记当前调用为降级（AI 失败后调用方做了程序化兜底）。
     *
     * <p>仅当处于 {@link #run} 块内有效；无上下文时静默忽略（与旧实现一致）。</p>
     */
    public static void markDegraded() {
        Payload payload = CURRENT.get();
        if (payload != null) {
            payload.markDegraded();
            DEGRADED.set(Boolean.TRUE);
        }
    }

    /**
     * 当前线程追踪状态快照（诊断 / 断言用）。
     *
     * @return 快照（永不返回 null）
     */
    public static Snapshot snapshot() {
        Frame frame = FRAME.get();
        return new Snapshot(TRACE_ID.get(),
                frame == null ? null : frame.scene(),
                frame == null ? null : frame.characterId(),
                frame == null ? null : frame.attempt(),
                Boolean.TRUE.equals(DEGRADED.get()),
                new ArrayList<>(DATA_SOURCES.get()));
    }

    /**
     * 清理当前线程的全部上下文状态（仅供测试与服务关闭时使用）。
     *
     * <p>生产路径不需要它：{@code run}/{@code withTrace} 都在 finally 里成对恢复。</p>
     */
    public static void clear() {
        CURRENT.remove();
        TRACE_ID.remove();
        TRACE_STACK.get().clear();
        FRAME.remove();
        DEGRADED.remove();
        DATA_SOURCES.get().clear();
    }

    /** 取出并清空累积的数据源（无累积返回空列表）。 */
    private static List<String> takeDataSources() {
        List<String> list = DATA_SOURCES.get();
        if (list.isEmpty()) {
            return List.of();
        }
        List<String> copy = new ArrayList<>(list);
        list.clear();
        return copy;
    }

    /** 恢复外层 thread-local 值（null 表示回到「无」状态）。 */
    private static <T> void restore(ThreadLocal<T> holder, T prev) {
        if (prev == null) {
            holder.remove();
        } else {
            holder.set(prev);
        }
    }

    /** 恢复外层 trace_id（null 表示回到「无业务动作」状态）。 */
    private static void restoreTraceId(String prev) {
        restore(TRACE_ID, prev);
    }

    /**
     * 当前调用帧（上下文自己知道的输入三元组）。
     *
     * @param scene 调用场景
     *
     * @param characterId 角色 ID
     *
     * @param attempt 尝试序号
     */
    private record Frame(String scene, Long characterId, Integer attempt) {
    }

    /**
     * 追踪载荷（一次 AI 调用 / 一个非 AI 环节的在途记录）。
     *
     * <p><b>为什么是接口而不是 record</b>：载荷的字段名与落库形态属于**落库方**（ops 的
     * {@code AiCallTrace} + {@code actor_ai_call_log}）。{@code actor-support} 按依赖铁律
     * 不依赖任何 actor 构件（连 {@code shared} 都不依赖），所以这里只定「上下文需要写入哪几件事」。
     * 动作集合是从旧 {@code AiCallContext} 的实际写入面反推的，只有 6 个。</p>
     */
    public interface Payload {

        /**
         * 关联业务动作级 trace_id。
         *
         * @param traceId 链路 id（可空=不属于任何业务动作）
         */
        void assignTraceId(String traceId);

        /**
         * 标记第几次尝试（重试维度：多次尝试各一条、共享 trace_id）。
         *
         * @param attempt 尝试序号
         */
        void assignAttempt(int attempt);

        /**
         * 标记「由上下文持有并负责提交」。
         *
         * <p>落库方据此避免双写：上下文持有的载荷由 {@code run} 的 finally 提交，
         * 只有「兜底载荷」（无上下文时由网关自建）才由落库方自己的 end 提交。</p>
         */
        void markContextOwned();

        /**
         * 标记「确实调用过模型」（未调用的空载荷不落库）。
         */
        void markInvoked();

        /**
         * 标记本次调用降级（AI 失败后调用方做了程序化兜底）。
         */
        void markDegraded();

        /**
         * 追加一条数据源描述（感知组装：帧 / 记忆 / 实体 / 刺激）。
         *
         * @param source 数据源描述（调用方保证非空白）
         */
        void appendDataSource(String source);
    }

    /**
     * 落库口（由运维/可观测域在启动时注册，实现方=ops 的 {@code AiCallTraceService}）。
     *
     * <p><b>为什么工厂方法也在 sink 上</b>：上下文布在 {@code actor-support}，
     * 而「一条 trace 长什么样」是 ops 的落库模型。上下文只负责「什么时候开一次、什么时候提交」，
     * 载荷怎么造由落库方决定——这样 {@code support} 不需要（也不允许）依赖任何业务构件。</p>
     */
    public interface Sink {

        /**
         * 新建一次 AI 调用的载荷（{@link #run} 块内）。
         *
         * @param scene 调用场景
         *
         * @param characterId 角色 ID（可空）
         *
         * @param attempt 尝试序号（原样传入）
         *
         * @return 在途载荷（非 null；trace_id 由上下文随后写入）
         */
        Payload newCall(String scene, Long characterId, int attempt);

        /**
         * 新建一条非 AI 环节的载荷（{@link #recordStep}）。
         *
         * @param projectId 项目 ID（可空）
         *
         * @param characterId 角色 ID（可空）
         *
         * @param scene 调用场景（已归一：空白回退 {@code step}）
         *
         * @param stepType 环节类型（可空）
         *
         * @param content 环节摘要（空白已归一为 null）
         *
         * @param durationMs 环节耗时（已钳到 {@code [0, Integer.MAX_VALUE]}）
         *
         * @param userPrompt 决策输入快照（可空）
         *
         * @return 环节载荷（非 null；trace_id 由上下文随后写入）
         */
        Payload newStep(Long projectId, Long characterId, String scene, String stepType,
                        String content, long durationMs, String userPrompt);

        /**
         * 提交一条载荷（块尾调用；未调用过模型的空载荷由实现方自行跳过）。
         *
         * @param payload 载荷（非 null）
         */
        void submit(Payload payload);
    }

    /**
     * 当前线程追踪状态的只读快照。
     *
     * <p><b>为什么字段这么少</b>：这里只放「上下文自己知道」的东西——链路 id、当前调用帧
     * （scene/角色/尝试）、是否被标记降级、以及累积的数据源。模型供应商、token、prompt 正文属于
     * 落库方的载荷（{@link Payload}），上下文不读也不存，否则就会长出第二份真相源。</p>
     *
     * @param traceId 业务动作级 trace_id（可空）
     *
     * @param scene 当前调用场景（无调用帧时为 null）
     *
     * @param characterId 当前调用归属角色（可空）
     *
     * @param attempt 当前调用尝试序号（无调用帧时为 null）
     *
     * @param degraded 当前调用是否已被标记降级
     *
     * @param dataSources 尚未被消费的数据源描述（不可变副本）
     */
    public record Snapshot(String traceId, String scene, Long characterId, Integer attempt,
                           boolean degraded, List<String> dataSources) {

        /**
         * 紧凑构造器：数据源列表防御性拷贝为不可变副本。
         */
        public Snapshot {
            dataSources = dataSources == null ? List.of() : List.copyOf(dataSources);
        }

        /**
         * 是否处于一次业务动作（{@code withTrace} / {@code beginTrace}）内。
         *
         * @return true=有 trace_id
         */
        public boolean inTrace() {
            return traceId != null && !traceId.isBlank();
        }
    }
}
