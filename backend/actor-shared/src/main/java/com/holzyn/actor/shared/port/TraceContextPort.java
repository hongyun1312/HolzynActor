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

import com.holzyn.actor.shared.dto.ai.AiCallStamp;
import com.holzyn.actor.shared.dto.ai.AiChatResult;

import com.holzyn.actor.shared.port.ai.AiTracePort;
import java.util.function.Supplier;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 决策链路上下文契约（P25；{@code AiCallContext} 的进程内可见面）。
 *
 * <p><b>谁提供</b>：{@code ops} 插件（调用追踪）。<b>谁消费</b>：memory（自编辑/提炼/模糊化/注入路由
 * 里每一次「带场景与角色的 AI 调用」）、以及后续 agent/world/growth 的同类调用点。</p>
 *
 * <p><b>为什么这个端口和 {@link AiTracePort} 不是同一个</b>：{@code AiTracePort} 是「网关自己埋点」——
 * 谁调用网关、调用几次，网关在内部记；本端口是「调用方声明这次调用的业务语义」——场景（{@code memory}）、
 * 角色、以及一次业务动作下多次 AI 调用共用的 {@code trace_id}，外加不进 AI 的环节
 * （感知组装/巩固/蒸馏）的 step 行。前者是网关的实现细节，后者只有调用方知道。合成一个端口会让
 * 网关被迫理解「巩固批次」「记忆模糊化」这些业务词。</p>
 *
 * <p><b>为什么方法里出现 {@link Supplier}</b>：{@code trace_id} 与「当前 trace」是 ThreadLocal 语义，
 * 必须在<b>调用的同一个线程、同一段代码里</b>设置与回收。把 {@code begin}/{@code end} 拆成两次调用
 * 会漏掉 {@code finally}（历史事故：AI 抛异常后 trace 不收口，后续无关调用被挂到上一条链路），
 * 因此契约直接把「动作」作为参数收进来——这不是把业务塞进契约，是让「成对」变成签名的一部分。</p>
 *
 * <p><b>异常语义</b>：{@code action} 抛出的运行时异常原样透传（{@code finally} 仍会收口并落库）；
 * 本契约不吞异常、不转异常——吞掉会让「AI 调用失败」在调用方看起来像成功。</p>
 *
 * <p><b>为什么又有了 {@code currentTraceId()} / {@code beginTraceIfAbsent} / {@code endTrace}</b>：
 * 写这个端口的留了一句「等业务侧真有第二个读者，再决定是移过来还是复用」。 时那次等待
 * 到期了：world 侧有三处要把「当前 trace_id」写进自己的业务行（{@code BehaviorDiversityService}
 * 的多样性注入记录、{@code MesoCoordinationService} 的指令行、{@code WorldFrameService} 的世界帧
 * 生成段），它们要的是<b>溯源</b>（这行数据是哪条决策链产出的），而 {@link AiTracePort} 那个
 * {@code currentTraceId} 是<b>网关埋点</b>（这次 AI 调用记到哪条链）——读的是同一个 ThreadLocal，
 * 但两个读者的语义不同，谁也替不了谁。裁定：业务侧一律用本端口，网关侧继续用
 * {@link AiTracePort}；两边都只是读同一个 {@code AiCallContext}，不存在第二份「当前 trace」状态。</p>
 *
 * <p><b>为什么 {@code beginTraceIfAbsent} 要返回凭据、{@code endTrace} 又要收回凭据</b>：只开不收
 * 是上面说的历史事故，所以「开」必须带一个能证明「这一条是你开的」的返回值——传 {@code null} 给
 * {@code endTrace} 是明确定义的「不归你收口」，这样嵌套调用不会把外层的 trace 提前关掉。</p>
 */
@FrozenApi(since = "1.2.0", owner = "ops", status = FrozenApi.Status.DRAFT,
        note = "P25；{@code AiCallContext} 的调用侧语义。trace 落库实现（AiCallTraceService）不进契约")
public interface TraceContextPort {

    /**
     * 在带调用上下文的块内执行一次 AI 调用。
     *
     * <p>块内产生的追踪行（若追踪开启）会带上 {@code scene} 与 {@code characterId}，并继承当前线程
     * 业务动作级的 {@code trace_id}；块结束（含异常）时统一收口。</p>
     *
     * @param scene 调用场景（{@code memory} / {@code dialog} / {@code action} / …）
     * @param characterId 角色 ID（可为 {@code null}：项目级调用）
     * @param action 真正的 AI 调用（通常是一次 {@link AiGateway} 方法）
     *
     * @return {@code action} 的返回值
     */
    AiChatResult traceAiCall(String scene, Long characterId, Supplier<AiChatResult> action);

    /**
     * 同 {@link #traceAiCall(String, Long, Supplier)}，但带上<b>定向重试序号</b>。
     *
     * <p><b>为什么需要 attempt</b>：worldgen 的每个节点在一次任务里会重试多次（schema 修复重试），
     * 追踪行要能区分「第几次」。既有 {@code AiCallContext.run(scene, characterId, attempt, action)}
     * 已有该重载，只是契约面此前没有消费方。</p>
     *
     * @param scene 调用场景
     *
     * @param characterId 角色 ID（可为 {@code null}）
     *
     * @param attempt 第几次尝试（从 1 开始；{@code <=0} 按 1）
     *
     * @param action 真正的 AI 调用
     *
     * @return {@code action} 的返回值
     */
    AiChatResult traceAiCall(String scene, Long characterId, int attempt, Supplier<AiChatResult> action);

    /**
     * 在<b>指定的 trace_id</b> 下执行一段动作（不一定是 AI 调用）。
     *
     * <p><b>为什么需要它</b>：worldgen 的一次任务由多个节点、多种环节组成（AI 节点、脚本节点、
     * 落库环节），它们必须挂在<b>同一个 trace_id</b>（= taskId）下才能串成一条决策链。
     * {@code traceAiCall} 只能开一次调用的上下文，无法「整段动作共用外部给定的 trace」。</p>
     *
     * <p><b>为什么是 {@link Runnable} 而不是 {@code Supplier}</b>：现有调用点全部是「记录一条 step
     * 后返回 null」的副作用块。放开泛型返回值会把「有人用它在 trace 里算业务值」这种用法也放进来，
     * 而 trace 的作用域语义（ThreadLocal）不适合承载返回值——真要返回值，调用方自己在块外接。</p>
     *
     * @param traceId 外部给定的链路 ID（如任务 ID 的字符串形式；{@code null}/空=按匿名 trace）
     *
     * @param action 动作（异常原样透传，{@code finally} 收口）
     */
    void inTrace(String traceId, Runnable action);

    /**
     * 记录一个<b>不调用 AI</b> 的决策环节（感知组装、巩固、蒸馏、维护扫描…）。
     *
     * <p>写一条 step 行（token 计 0、无 prompt/response），让一次决策链路在库里是完整的，
     * 而不是只有 AI 那几步。追踪未开启时静默跳过——埋点开关不该改变业务可见行为。</p>
     *
     * @param projectId 项目 ID（可为 {@code null}）
     * @param scene 调用场景
     * @param stepType 环节类型（{@code perception} / {@code consolidate} / {@code distill} / …）
     * @param content 环节摘要（人读一句话）
     * @param durationMs 环节耗时（毫秒；{@code <= 0} 记 0）
     */
    void recordStep(Long projectId, String scene, String stepType, String content, long durationMs);

    /**
     * 在 trace 上下文内执行一段<b>不产出返回值</b>的动作（块内可多次 {@code traceAiCall}/
     * {@code recordStep}，共用同一个 trace 上下文与场景）。
     *
     * <p><b>为什么不返回泛型</b>：契约禁 {@code Object}/泛型返回（{@code ContractGuardTest} 的签名禁则），
     * 而「任意返回值」在字节码里就是 {@code Object}。需要拿值的调用方自己把值放出去（局部容器），
     * 或者——更常见也更好——把块缩到「只有一次 AI 调用」，直接用
     * {@link #traceAiCall(String, Long, Supplier)} 把 {@code AiChatResult} 拿回来，把解析与记账留在块外。</p>
     *
     * <p>什么时候必须用它：块内是<b>重试/多次调用</b>并且要整体算一次业务动作（典型：环境描写润色
     * 一个时段最多重试 2 次，落在一条 trace 上），此时外面套一层 {@code traceScope} 才能让多次
     * 尝试共享同一个 {@code trace_id}。</p>
     *
     * @param scene 调用场景
     * @param characterId 角色 ID（可为 {@code null}）
     * @param action 动作（异常原样透传，{@code finally} 收口并落库）
     */
    void traceScope(String scene, Long characterId, Runnable action);

    /**
     * 同 {@link #traceScope(String, Long, Runnable)}，但带上<b>定向重试序号</b>（新增）。
     *
     * <p><b>为什么需要</b>：感知探针与恢复决策会按 1..N 重试；每次重试各写一条 trace 行、共享同一个
     * {@code trace_id}，审计才能看出「第几次才成功」。没有 attempt 维度的作用域只能把重试压成一条，
     * 「失败两次后成功」与「一次成功」在库里长得一样。</p>
     *
     * @param scene 调用场景
     *
     * @param characterId 角色 ID（可空）
     *
     * @param attempt 第几次尝试（{@code <=0} 按 1）
     *
     * @param action 动作（异常原样透传，{@code finally} 收口并落库）
     */
    void traceScope(String scene, Long characterId, int attempt, Runnable action);

    /**
     * 记录一个非 AI 环节，并显式带上所属角色与决策输入快照（新增）。
     *
     * <p><b>为什么补 {@code characterId}</b>：{@code state_version} 快照行的 {@code character_id}
     * 曾恒为 null，取证只能靠 prompt 里的姓名反查，换个重名角色就串了。决策链路每一步本来就属于
     * 某个角色，这个维度不该丢。</p>
     *
     * @param projectId 项目 ID（可空）
     *
     * @param characterId 角色 ID（可空＝项目级维护步骤）
     *
     * @param scene 调用场景
     *
     * @param stepType 环节类型
     *
     * @param content 环节摘要
     *
     * @param durationMs 环节耗时（毫秒；{@code <= 0} 记 0）
     *
     * @param userPrompt 决策输入快照（可空；null=不写 prompt）
     */
    void recordStep(Long projectId, Long characterId, String scene, String stepType, String content,
                    long durationMs, String userPrompt);

    /**
     * 当前线程所在的 {@code trace_id}（未开启追踪时返回 {@code null}）。
     *
     * <p><b>用途只有一个：溯源</b>——把「这一行业务数据是哪条决策链产出的」记进自己的表。
     * 不要用它做「是否记录追踪」的判断，也不要用它拼业务含义。</p>
     *
     * @return 当前 trace_id，可能为 {@code null}
     */
    String currentTraceId();

    /**
     * 保证这一段代码落在一条 trace 里：已有 trace 则沿用，没有则新开一条。
     *
     * <p><b>返回值是收口凭据</b>：非 {@code null} 表示「这条 trace 是本段开的」，调用方必须在
     * {@code finally} 里原样交给 {@link #endTrace(String)}；{@code null} 表示外层已经有 trace
     * （含追踪未开启的情况），此时不要收口——收了就会把外层链路提前关掉。</p>
     *
     * <p>为什么不提供「判断有没有 + 分别 begin/end」三个方法：那样每个调用方都要自己拼一遍
     * {@code if (owns) begin(); try { … } finally { if (owns) end(); }}，而这个模式漏掉一半就是
     * 上面说的历史事故。凭据把「成对」落进了类型里。</p>
     *
     * @return 本段开启的 trace_id；沿用外层 trace 时为 {@code null}
     */
    String beginTraceIfAbsent();

    /**
     * 当前线程正在进行的 AI 调用的「供应商/模型」戳（新增）。
     *
     * <p><b>为什么需要</b>：流式回复要在 SSE 元事件里带上「这条消息由哪个供应商/模型生成」，
     * 而供应商与模型是网关在调用过程中才解析出来的（路由规则 + 模型目录），调用方事前拿不到。
     * 没有这个方法，调用方只能去读 {@code AiCallContext.current()} 的整条 trace——那是 ops 的落库模型。</p>
     *
     * @return 当前调用的供应商/模型戳；未在 trace 上下文内时返回 {@code null}
     */
    AiCallStamp currentCall();

    /**
     * 把当前线程这条 trace 标记为「降级产出」（AI 失败后走了程序化兜底）。
     *
     * <p><b>为什么不给参数</b>：降级原因已经写在兜底逻辑自己的 step 行里；trace 行只需要一个布尔面，
     * 让审计能筛出「这条链路里哪几步不是模型说的」。</p>
     */
    void markDegraded();

    /**
     * 累积一条「本次调用读了什么」的数据源（帧/记忆 ID/实体/刺激），随下一次调用或环节行落库。
     *
     * <p><b>为什么在契约里</b>：数据流回溯是追踪能力的核心（「这个结论凭什么得出」），
     * 而数据源只有调用方知道。限量（上限 20 条）由提供方负责，调用方不必自己数。</p>
     *
     * @param source 数据源描述（如「记忆#1024」/「帧#day-12」）
     */
    void addDataSource(String source);

    /**
     * 收口一条由 {@link #beginTraceIfAbsent()} 开启的 trace。
     *
     * <p>只收自己开的：传入 {@code null} 直接返回；传入的 ID 与当前线程的 trace 不一致时也不收口
     * （说明中途被换过或已被关掉，硬收会串链）。</p>
     *
     * @param traceId {@link #beginTraceIfAbsent()} 的返回值（可为 {@code null}）
     */
    void endTrace(String traceId);
}
