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
 * 一次 AI 调用的用量明细（含上下文缓存命中统计；R3 · B1 从 {@code com.holzyn.actor.ai} 迁入契约层）。
 *
 * <p>它出现在 {@link com.holzyn.actor.shared.port.AiGateway#chatCompletionStream} 的回调签名里，
 * 所以必须与网关同处契约层——否则流式消费方（对话页、判定层）又得为了一个 record 依赖实现构件。</p>
 *
 * @param promptTokens 输入 token 数（可空，部分供应商不返回）
 *
 * @param completionTokens 输出 token 数（可空）
 *
 * @param cacheHitTokens 输入中命中上下文缓存的 token 数（可空）
 *
 * @param cacheMissTokens 输入中未命中缓存、需全量计算的 token 数（可空）
 */
public record AiUsage(Integer promptTokens, Integer completionTokens,
                      Integer cacheHitTokens, Integer cacheMissTokens) {
}
