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

package com.holzyn.actor.shared.dto;

import java.util.List;

/**
 * 一次 AI 对话补全的请求（R3 · B1 从 {@code com.holzyn.actor.ai} 迁入契约层）。
 *
 * <p><b>为什么它必须住在 shared</b>：{@code agent→infra-ai} 的 19 条边里，15 条只引用了本类与
 * {@link AiChatResult}——把请求/结果留在 infra-ai，等于让 6 个业务模块为了一个 record 继续
 * 编译期依赖网关实现（设计文档 §4.3 禁止 {@code actor-module-* → actor-infra-ai}）。
 * 迁入 shared 后，消费方只认 {@link com.holzyn.actor.shared.port.AiGateway}。</p>
 *
 * <p><b>字段语义保持原样（零行为变化）</b>：{@code model} 为空时由提供方回退到配置默认模型；
 * {@code jsonMode} 为 true 时请求体携带 {@code response_format=json_object}，引导模型输出合法 JSON
 * （供应商不支持时由业务层文本解析兜底）。</p>
 *
 * @param model 模型名（为空时由提供方回退到配置默认模型）
 *
 * @param messages 对话消息序列（role: system/user/assistant）
 *
 * @param temperature 采样温度（可为 null，使用服务端默认）
 *
 * @param maxTokens 最大输出 token（可为 null，使用服务端默认）
 *
 * @param jsonMode 是否请求结构化 JSON 输出（默认 false）
 */
public record AiChatRequest(String model, List<ChatMessage> messages, Double temperature, Integer maxTokens,
                            boolean jsonMode) {

    /**
     * 兼容旧签名：非结构化输出（jsonMode=false）。
     *
     * @param model 模型名
     *
     * @param messages 对话消息序列
     *
     * @param temperature 采样温度
     *
     * @param maxTokens 最大输出 token
     */
    public AiChatRequest(String model, List<ChatMessage> messages, Double temperature, Integer maxTokens) {
        this(model, messages, temperature, maxTokens, false);
    }

    /**
     * 单条对话消息。
     *
     * @param role 消息角色（system/user/assistant）
     *
     * @param content 消息内容
     */
    public record ChatMessage(String role, String content) {
    }
}
