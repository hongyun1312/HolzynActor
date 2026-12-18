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

import com.holzyn.actor.domain.debug.service.AiCallTrace;
import com.holzyn.actor.shared.dto.ai.AiChatRequest;
import com.holzyn.actor.shared.port.ai.AiTraceHandle;

/**
 * {@link AiTraceHandle} 的过渡实现：把接口调用逐个转发到 legacy {@code AiCallTrace}。
 *
 * <p>全部方法都是「一个字段的读写」，没有计算、没有兜底——一旦这里出现 if，
 * 落库内容就会在两处口径分叉（网关以为记了、库里看到的是另一个值）。</p>
 *
 * <p>为什么是 public：infra-ai 的单测住在 legacy 里（期间测试根仍绑 backend/src/test），
 * 它们需要把 mock 出来的 {@code AiCallTrace} 包成句柄塞进端口。 删除本包时这层一并消失。</p>
 */
public class AiTraceHandleAdapter implements AiTraceHandle {

    private final AiCallTrace trace;

    public AiTraceHandleAdapter(AiCallTrace trace) {
        this.trace = trace;
    }

    public AiCallTrace trace() {
        return trace;
    }

    @Override
    public String getTraceId() {
        return trace.getTraceId();
    }

    @Override
    public String getScene() {
        return trace.getScene();
    }

    @Override
    public Long getCharacterId() {
        return trace.getCharacterId();
    }

    @Override
    public Long getProjectId() {
        return trace.getProjectId();
    }

    @Override
    public String getStatus() {
        return trace.getStatus();
    }

    @Override
    public boolean isDegraded() {
        return trace.isDegraded();
    }

    @Override
    public String getModel() {
        return trace.getModel();
    }

    @Override
    public String getErrorMessage() {
        return trace.getErrorMessage();
    }

    @Override
    public String getSystemPrompt() {
        return trace.getSystemPrompt();
    }

    @Override
    public String getUserPrompt() {
        return trace.getUserPrompt();
    }

    @Override
    public String getResponse() {
        return trace.getResponse();
    }

    @Override
    public int getTokenIn() {
        return trace.getTokenIn();
    }

    @Override
    public int getTokenOut() {
        return trace.getTokenOut();
    }

    @Override
    public int getCacheHit() {
        return trace.getCacheHit();
    }

    @Override
    public int getCacheMiss() {
        return trace.getCacheMiss();
    }

    @Override
    public long getDurationMs() {
        return trace.getDurationMs();
    }

    @Override
    public Integer getPromptVersion() {
        return trace.getPromptVersion();
    }

    @Override
    public void fillMessages(AiChatRequest request) {
        trace.fillMessages(request);
    }

    @Override
    public void markSuccess(String responseText, String modelName, Integer in, Integer out,
                            Integer hit, Integer miss, Long providerId) {
        trace.markSuccess(responseText, modelName, in, out, hit, miss, providerId);
    }

    @Override
    public void markFailure(Exception error) {
        trace.markFailure(error);
        // D6：本地护栏（并发闸门排队超时 / 熔断开路 / 网关限流排队）拦下的调用，请求根本没发出去。
        // 这类记成 status='degraded'（保留 error_message），否则「AI 失败率」红线被护栏噪声压成假红。
        if (error instanceof com.holzyn.actor.shared.error.AiGateDegradedException) {
            trace.markDegraded();
        }
    }

    @Override
    public void setUserPrompt(String userPrompt) {
        trace.setUserPrompt(userPrompt);
    }

    @Override
    public void setBaseUrl(String baseUrl) {
        trace.setBaseUrl(baseUrl);
    }

    @Override
    public void setStream(boolean stream) {
        trace.setStream(stream);
    }

    @Override
    public void setInputRaw(String inputRaw) {
        trace.setInputRaw(inputRaw);
    }

    @Override
    public void setOutputRaw(String outputRaw) {
        trace.setOutputRaw(outputRaw);
    }

    @Override
    public void setInputSummary(String inputSummary) {
        trace.setInputSummary(inputSummary);
    }

    @Override
    public void setRemark(String remark) {
        trace.setRemark(remark);
    }

    @Override
    public void setSemanticCacheHit(boolean semanticCacheHit) {
        trace.setSemanticCacheHit(semanticCacheHit);
    }

    @Override
    public void setDecisionParams(String decisionParams) {
        trace.setDecisionParams(decisionParams);
    }

    @Override
    public void setPromptVersion(Integer promptVersion) {
        trace.setPromptVersion(promptVersion);
    }

    @Override
    public void setContractCompliant(boolean contractCompliant) {
        trace.setContractCompliant(contractCompliant);
    }

    @Override
    public void setProviderId(Long providerId) {
        trace.setProviderId(providerId);
    }

    @Override
    public void setModel(String model) {
        trace.setModel(model);
    }

    @Override
    public void setAttempt(int attempt) {
        trace.setAttempt(attempt);
    }
}
