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

package com.holzyn.actor.domain.memory.service;

import com.holzyn.actor.shared.dto.ai.AiChatResult;
import com.holzyn.actor.shared.port.TraceContextPort;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * 测试用的直通 {@link TraceContextPort}。
 *
 * <p><b>为什么不用 {@code Mockito.mock} 而是写这个类</b>：mock 的 {@code traceAiCall} 默认返回
 * {@code null} 并且<b>不会执行</b>传进来的 {@code Supplier}——于是「记忆服务真的调了 AI」这件事
 * 在测试里静默消失，断言会在离现场很远的地方失败（要么 NPE 在解 JSON，要么「条数为 0」）。
 * 直通实现让包装层对被测代码完全透明，测试断言的仍然是业务行为本身。</p>
 *
 * <p>{@code recordStep} 不丢：写进内存列表，需要断言「这次维护有没有留下 step 行」的用例
 * 可以直接读 {@link #steps()}，不必再去 Mockito 里 verify 五次参数匹配。</p>
 */
final class MemoryTestTraceContext implements TraceContextPort {

    /**
     * 一条 step 记录（与契约参数一一对应）。
     *
     * @param projectId 项目 ID（可空）
     *
     * @param scene 场景
     *
     * @param stepType 环节类型
     *
     * @param content 环节摘要
     *
     * @param durationMs 耗时（毫秒）
     */
    record Step(Long projectId, String scene, String stepType, String content, long durationMs) {
    }

    private final List<Step> steps = new ArrayList<>();

    /** 当前线程的 trace_id（本测试替身用单字段模拟 ThreadLocal；未开启时为空）。 */
    private String traceId;

    /**
     * 创建一个直通实例。
     *
     * @return 直通实现
     */
    static MemoryTestTraceContext direct() {
        return new MemoryTestTraceContext();
    }

    @Override
    public AiChatResult traceAiCall(String scene, Long characterId, Supplier<AiChatResult> action) {
        return action.get();
    }

    @Override
    public AiChatResult traceAiCall(String scene, Long characterId, int attempt, Supplier<AiChatResult> action) {
        return action.get();
    }

    @Override
    public void inTrace(String traceId, Runnable action) {
        action.run();
    }

    @Override
    public void recordStep(Long projectId, String scene, String stepType, String content, long durationMs) {
        steps.add(new Step(projectId, scene, stepType, content, durationMs));
    }

    @Override
    public void traceScope(String scene, Long characterId, Runnable action) {
        action.run();
    }

    /**
     * 带重试序号的 trace 包裹（加宽）：直通执行，序号不参与断言。
     *
     * @param scene 场景
     *
     * @param characterId 角色 ID
     *
     * @param attempt 第几次尝试
     *
     * @param action 动作
     */
    @Override
    public void traceScope(String scene, Long characterId, int attempt, Runnable action) {
        action.run();
    }

    /**
     * 当前调用戳（加宽）：本替身不模拟供应商/模型，恒为空。
     *
     * @return {@code null}
     */
    @Override
    public com.holzyn.actor.shared.dto.ai.AiCallStamp currentCall() {
        return null;
    }

    /**
     * 标记降级（加宽）：本替身不参与降级断言，no-op。
     */
    @Override
    public void markDegraded() {
        // 直通替身：降级标记只影响落库字段，测试不关心
    }

    /**
     * 累积数据源（加宽）：本替身不参与数据源断言，no-op。
     *
     * @param source 数据源描述
     */
    @Override
    public void addDataSource(String source) {
        // 直通替身：数据源只随下一次环节行落库，测试不关心
    }

    /**
     * 带角色与决策输入快照的环节行（加宽）：仍写进内存列表，快照字段不进 {@link Step}。
     *
     * @param projectId 项目 ID
     *
     * @param characterId 角色 ID（本替身忽略）
     *
     * @param scene 场景
     *
     * @param stepType 环节类型
     *
     * @param content 环节摘要
     *
     * @param durationMs 耗时（毫秒）
     *
     * @param userPrompt 决策输入快照（本替身忽略）
     */
    @Override
    public void recordStep(Long projectId, Long characterId, String scene, String stepType, String content,
                           long durationMs, String userPrompt) {
        steps.add(new Step(projectId, scene, stepType, content, durationMs));
    }

    @Override
    public String currentTraceId() {
        return traceId;
    }

    @Override
    public String beginTraceIfAbsent() {
        if (traceId != null) {
            return null;
        }
        traceId = "test-trace";
        return traceId;
    }

    @Override
    public void endTrace(String traceId) {
        if (traceId == null || !traceId.equals(this.traceId)) {
            return;
        }
        this.traceId = null;
    }

    /**
     * 已记录的 step 行（按发生顺序）。
     *
     * @return step 列表（可变，测试可自行清理）
     */
    List<Step> steps() {
        return steps;
    }
}
