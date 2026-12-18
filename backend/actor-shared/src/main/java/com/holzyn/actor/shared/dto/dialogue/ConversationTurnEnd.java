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

package com.holzyn.actor.shared.dto.dialogue;

/**
 * 收尾一条旧对话消息的入参（P125 的流式落库面）。
 *
 * <p><b>为什么消息要分「占位 → 收尾」两步而不是一次 {@code appendTurn}</b>：扮演回复是流式的——
 * 前端先拿到消息 ID 才能把 token 增量插进对应气泡，AI 调用结束后才知道最终正文与用量。
 * 一次写入只能两者选一：要么前端拿不到 ID（等 AI 回来才开始渲染），要么正文与真实用量
 * 无法回填。所以契约里保留「先占位拿 ID、后收尾回填」这条两段式路径。</p>
 *
 * <p><b>为什么 {@code content} 在收尾时可以为 null</b>：单聊在 AI 空响应/异常时会写
 * {@code status=failed} 且正文为空——这条「失败但留痕」的行是前端提示重试的依据，
 * 与「根本没有这条消息」语义不同。故 {@code finishTurn} 不收 null 正文，{@code failTurn} 收。</p>
 *
 * <p><b>为什么用量是四个可空字段</b>：供应商不返回缓存计量时（非 DeepSeek 系模型）
 * 两个 cache 字段是 null，实现保留原值而不是写 0——写 0 会让「未上报」和「零命中」在
 * 用量统计里无法区分。</p>
 *
 * @param content 最终正文
 *
 * @param rawStream 模型原始输出（调试回看用，可空=不改）
 *
 * @param tokenIn 输入 token 数（可空=不改）
 *
 * @param tokenOut 输出 token 数（可空=不改）
 *
 * @param cacheHitTokens 输入命中缓存的 token 数（可空=不改）
 *
 * @param cacheMissTokens 输入未命中缓存的 token 数（可空=不改）
 */
public record ConversationTurnEnd(
        String content,
        String rawStream,
        Integer tokenIn,
        Integer tokenOut,
        Integer cacheHitTokens,
        Integer cacheMissTokens
) {
}
