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

/**
 * 一次 AI 对话补全的结果（非流式；R3 · B1 从 {@code com.holzyn.actor.ai} 迁入契约层）。
 *
 * <p>字段全部来自 OpenAI 兼容协议，不承载任何供应商私有结构——这是它能进契约层的前提：
 * 换掉网关实现（Spring AI / LangChain4j / 直连 HTTP）时，消费方看到的形状不变。</p>
 *
 * <p><b>缓存统计为什么在契约里</b>：DeepSeek 系接口返回 {@code prompt_cache_hit_tokens /
 * prompt_cache_miss_tokens}，命中部分按折扣价计费。它既是成本口径，也是「同一段世界状态两次
 * 调用是否命中前缀缓存」的可观测信号；若留在实现层，换实现就丢掉成本可见性。</p>
 *
 * @param content 模型回复文本
 *
 * @param model 实际使用的模型名
 *
 * @param promptTokens 输入 token 数（可能为 null，部分供应商不返回）
 *
 * @param completionTokens 输出 token 数（可能为 null）
 *
 * @param totalTokens 总 token 数（可能为 null）
 *
 * @param cacheHitTokens 输入中命中上下文缓存的 token 数（可空）
 *
 * @param cacheMissTokens 输入中未命中缓存、需全量计算的 token 数（可空）
 *
 * @param providerId 命中的 API 配置主键（用于用量日志）
 */
public record AiChatResult(String content, String model, Integer promptTokens, Integer completionTokens,
                           Integer totalTokens, Integer cacheHitTokens, Integer cacheMissTokens, Long providerId) {

    /**
     * 兼容旧签名：无缓存统计时创建（cacheHit/cacheMiss 取 null，聚合按 0 处理）。
     *
     * @param content 模型回复文本
     *
     * @param model 实际使用的模型名
     *
     * @param promptTokens 输入 token 数
     *
     * @param completionTokens 输出 token 数
     *
     * @param totalTokens 总 token 数
     *
     * @param providerId 命中的 API 配置主键
     */
    public AiChatResult(String content, String model, Integer promptTokens, Integer completionTokens,
                        Integer totalTokens, Long providerId) {
        this(content, model, promptTokens, completionTokens, totalTokens, null, null, providerId);
    }
}
