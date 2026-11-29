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

package com.holzyn.actor.testsupport;

import com.holzyn.actor.shared.dto.AiCallStamp;
import com.holzyn.actor.shared.dto.AiChatResult;
import com.holzyn.actor.shared.dto.PromptVars;
import com.holzyn.actor.shared.port.PromptCatalog;
import com.holzyn.actor.shared.port.TraceContextPort;

import java.util.function.Supplier;

/**
 * 对话构件的测试替身。
 *
 * <p><b>为什么本构件自己带一份，而不是复用 legacy 的 {@code ViewFixtures}</b>：插件不允许依赖
 * legacy（连测试域都不行），否则「换实现其余模块零改动」这条判据会被测试代码先破坏。
 * 这里只放两个<b>纯函数替身</b>——它们没有任何 Spring 依赖，也不需要表。</p>
 *
 * <p><b>为什么 {@link #promptCatalog()} 直接给常量而不是转调 {@code PromptSpecRegistry}</b>：
 * 那个注册表住在 agent，本构件的测试读不到。当前没有任何用例断言采样温度/输出额度的具体数值
 * （只断言「请求里带了值」），因此常量替身足够；哪天有用例要断言具体登记值，应当把断言写在
 * adapter 层的集成测试里，而不是把注册表搬进本构件。</p>
 */
public final class DialogueTestFixtures {

    /** 替身的采样温度（与 {@code PromptSpecRegistry} 缺省一致）。 */
    private static final double TEMPERATURE = 0.7;

    /** 替身的输出 token 额度（与 {@code PromptSpecRegistry} 缺省一致）。 */
    private static final int MAX_OUTPUT_TOKENS = 1024;

    private DialogueTestFixtures() {
    }

    /**
     * 提示词目录替身：渲染一律空串，温度/额度返回缺省值。
     *
     * @return 提示词目录端口
     */
    public static PromptCatalog promptCatalog() {
        return new PromptCatalog() {
            @Override
            public String render(Long userId, Long projectId, String code, PromptVars vars) {
                return "";
            }

            @Override
            public String systemMessage(Long userId, Long projectId, String code, PromptVars vars) {
                return "";
            }

            @Override
            public double temperatureOf(String code) {
                return TEMPERATURE;
            }

            @Override
            public int maxOutputTokensOf(String code) {
                return MAX_OUTPUT_TOKENS;
            }

            /**
             * 内置模板编码全集（B12 加宽）：本替身无模板资产，返回空集。
             *
             * @return 空集
             */
            @Override
            public java.util.Set<String> builtinCodes() {
                return java.util.Set.of();
            }

            /**
             * 内置模板名（B12 加宽）：本替身不区分名称，返回空串。
             *
             * @param code 模板编码
             *
             * @return 空串
             */
            @Override
            public String builtinName(String code) {
                return "";
            }

            /**
             * 模板分类（B12 加宽）：本替身不区分分类，统一返回空串。
             *
             * @param code 模板编码
             *
             * @return 空串
             */
            @Override
            public String categoryOf(String code) {
                return "";
            }
        };
    }

    /**
     * 决策链路上下文替身：块内直接执行（未注册 sink 时的真实语义），不落任何 trace 行。
     *
     * @return 上下文端口
     */
    public static TraceContextPort traceContext() {
        return new TraceContextPort() {
            @Override
            public AiChatResult traceAiCall(String scene, Long characterId, Supplier<AiChatResult> action) {
                return action.get();
            }

            @Override
            public AiChatResult traceAiCall(String scene, Long characterId, int attempt,
                                           Supplier<AiChatResult> action) {
                return action.get();
            }

            @Override
            public void inTrace(String traceId, Runnable action) {
                action.run();
            }

            @Override
            public void recordStep(Long projectId, String scene, String stepType, String content,
                                   long durationMs) {
                // 无 sink：不记录
            }

            @Override
            public void traceScope(String scene, Long characterId, Runnable action) {
                action.run();
            }

            /**
             * 带重试序号的 trace 包裹（B13 加宽）：直通执行。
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
             * 当前调用戳（B13 加宽）：替身不模拟供应商/模型，恒为空。
             *
             * @return {@code null}
             */
            @Override
            public AiCallStamp currentCall() {
                return null;
            }

            /**
             * 标记降级（B13 加宽）：无 sink，no-op。
             */
            @Override
            public void markDegraded() {
                // 无 sink：不记录
            }

            /**
             * 累积数据源（B13 加宽）：无 sink，no-op。
             *
             * @param source 数据源描述
             */
            @Override
            public void addDataSource(String source) {
                // 无 sink：不记录
            }

            /**
             * 带角色与决策输入快照的环节行（B13 加宽）：无 sink，不记录。
             *
             * @param projectId 项目 ID
             *
             * @param characterId 角色 ID
             *
             * @param scene 场景
             *
             * @param stepType 环节类型
             *
             * @param content 环节摘要
             *
             * @param durationMs 耗时（毫秒）
             *
             * @param userPrompt 决策输入快照
             */
            @Override
            public void recordStep(Long projectId, Long characterId, String scene, String stepType,
                                   String content, long durationMs, String userPrompt) {
                // 无 sink：不记录
            }

            @Override
            public String currentTraceId() {
                return null;
            }

            @Override
            public String beginTraceIfAbsent() {
                return null;
            }

            @Override
            public void endTrace(String traceId) {
                // 未开启：不收口
            }
        };
    }
}
