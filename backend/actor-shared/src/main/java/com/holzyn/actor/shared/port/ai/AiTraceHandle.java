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

package com.holzyn.actor.shared.port.ai;

import com.holzyn.actor.shared.contract.FrozenApi;


/**
 * 单次 AI 调用追踪句柄。
 *
 * <p>形状说明：它把 legacy {@code AiCallTrace} 的「可变字段 + getter」原样暴露成接口，
 * 因为网关是在调用过程中<b>逐步回填</b>（先 fillMessages → 再 setBaseUrl/stream → 成功后 markSuccess）。
 * 一次性的不可变结果对象会逼迫网关把整条链路重排，那是行为风险，不是架构收益。</p>
 *
 * <p>为什么句柄本身不是 record：追踪记录天生是「边跑边填」的，改成 record 只能换来
 * 一堆 builder 和一次额外拷贝。实现方负责把它落成 {@code actor_ai_call_log} 一行。</p>
 *
 * <p>红线：句柄里的字段都是标量 / 字符串 / {@code AiChatRequest}，不出现实体、Map、Object。</p>
 */
@FrozenApi(since = "1.2.0", owner = "infra-ai", status = FrozenApi.Status.DRAFT)
public interface AiTraceHandle {

    /**
     * 决策链路 trace_id（可空）。
     *
     * @return trace_id
     */
    String getTraceId();

    /**
     * 调用场景。
     *
     * @return scene
     */
    String getScene();

    /**
     * 角色 ID（可空）。
     *
     * @return characterId
     */
    Long getCharacterId();

    /**
     * 项目 ID（可空）。
     *
     * @return projectId
     */
    Long getProjectId();

    /**
     * 调用状态：success / failed / degraded。
     *
     * @return status
     */
    String getStatus();

    /**
     * 是否已被调用方标记降级。
     *
     * @return true=degraded
     */
    boolean isDegraded();

    /**
     * 实际模型名（可空）。
     *
     * @return model
     */
    String getModel();

    /**
     * 失败原因（可空）。
     *
     * @return errorMessage
     */
    String getErrorMessage();

    /**
     * 系统提示词全文（可空）。
     *
     * @return systemPrompt
     */
    String getSystemPrompt();

    /**
     * 用户消息全文（可空）。
     *
     * @return userPrompt
     */
    String getUserPrompt();

    /**
     * 模型输出全文（可空）。
     *
     * @return response
     */
    String getResponse();

    /**
     * 输入 token。
     *
     * @return tokenIn
     */
    int getTokenIn();

    /**
     * 输出 token。
     *
     * @return tokenOut
     */
    int getTokenOut();

    /**
     * 缓存命中 token。
     *
     * @return cacheHit
     */
    int getCacheHit();

    /**
     * 缓存未命中 token。
     *
     * @return cacheMiss
     */
    int getCacheMiss();

    /**
     * 本次调用耗时（毫秒）。
     *
     * @return durationMs
     */
    long getDurationMs();

    /**
     * Prompt 模板版本号（可空）。
     *
     * @return promptVersion
     */
    Integer getPromptVersion();

    /**
     * 从请求提取 system/user 全文并捕获采样参数。
     *
     * @param request AI 对话请求
     */
    void fillMessages(com.holzyn.actor.shared.dto.ai.AiChatRequest request);

    /**
     * 标记成功并回填用量。
     *
     * @param responseText 模型输出全文
     *
     * @param modelName 实际模型名
     *
     * @param in 输入 token（可空）
     *
     * @param out 输出 token（可空）
     *
     * @param hit 缓存命中 token（可空）
     *
     * @param miss 缓存未命中 token（可空）
     *
     * @param providerId 供应商主键（可空）
     */
    void markSuccess(String responseText, String modelName, Integer in, Integer out,
                     Integer hit, Integer miss, Long providerId);

    /**
     * 标记失败并回填错误信息。
     *
     * @param error 异常（可空）
     */
    void markFailure(Exception error);

    /**
     * 回填用户消息全文。
     *
 * <p><b>为什么需要单独一个 setter</b>：网关路径的 user_prompt 由
     * {@link #fillMessages} 从 {@code AiChatRequest} 里抽取；而<b>不走 messages 协议的调用</b>
     * （判定层的 state 文本、结构化 JSON 请求）没有 user 消息可抽，只能由调用方把「本次判定
     * 依据的文本」直接写进来。没有它，{@code actor_ai_call_log.user_prompt} 恒为空，
     * 验收时无法直接核对「本轮世界事实是否进入判定输入」，只能翻 detail_json。</p>
     *
     * @param userPrompt 决策输入快照（可空＝不写）
     */
    void setUserPrompt(String userPrompt);

    /**
     * 回填供应商 Base URL。
     *
     * @param baseUrl 地址
     */
    void setBaseUrl(String baseUrl);

    /**
     * 标记是否流式调用。
     *
     * @param stream true=流式
     */
    void setStream(boolean stream);

    /**
     * 回填原始请求体。
     *
     * @param inputRaw JSON 文本（可空）
     */
    void setInputRaw(String inputRaw);

    /**
     * 回填原始响应体。
     *
     * @param outputRaw JSON 文本（可空）
     */
    void setOutputRaw(String outputRaw);

    /**
     * 预设输入摘要（embedding 等非标准消息场景）。
     *
     * @param inputSummary 摘要（可空）
     */
    void setInputSummary(String inputSummary);

    /**
     * 设置备注。
     *
     * @param remark 备注（可空）
     */
    void setRemark(String remark);

    /**
     * 标记语义缓存命中。
     *
     * @param semanticCacheHit true=命中
     */
    void setSemanticCacheHit(boolean semanticCacheHit);

    /**
     * 回填判定调用参数快照。
     *
     * @param decisionParams 快照文本（可空）
     */
    void setDecisionParams(String decisionParams);

    /**
     * 回填 Prompt 模板版本号。
     *
     * @param promptVersion 版本号（可空）
     */
    void setPromptVersion(Integer promptVersion);

    /**
     * 标记输出契约是否合规。
     *
     * @param contractCompliant true=合规
     */
    void setContractCompliant(boolean contractCompliant);

    /**
     * 回填供应商主键。
     *
     * @param providerId 主键（可空）
     */
    void setProviderId(Long providerId);

    /**
     * 回填模型名。
     *
     * @param model 模型名（可空）
     */
    void setModel(String model);

    /**
     * Records how many attempts this logical call has made so far. The first attempt is 1;
     * every retry increments the number, and the trace also exposes retry_count as attempts - 1.
     *
     * @param attempt total attempts made for this call, at least 1
     */
    void setAttempt(int attempt);
}
