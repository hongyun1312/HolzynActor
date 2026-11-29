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
 * 记忆巩固请求（{@link com.holzyn.actor.shared.port.MemoryPort#consolidate}）。
 *
 * <p><b>R3 · B2 修正了 R2 的签名</b>：R2 定的是 {@code (projectId, conversationId, characterRef,
 * forceSummary)}——那是照设计文档的示意「猜」的。B2 写第一个真实实现时，
 * {@code AgentMemoryService.consolidateByConversation} 的实际入参是
 * {@code (conversationId, userId, forceSummary)}：巩固要读会话、要调 AI（摘要/提炼），
 * 而 AI 供应商是按<b>用户</b>解析的；{@code projectId} 与 {@code characterRef} 它根本不需要。
 * 这就是 S4「新增 port 必须有真实调用方」的价值——契约一旦冻结才发现签名不对，
 * 改的是所有实现与调用方；在 DRAFT 期改，改的是一个 record。</p>
 *
 * <p><b>{@code userId} 是过渡参数</b>：目标态里「当前用户」由 P16 {@code IdentityPort} 提供，
 * 巩固命令不该出现身份字段（否则 17 个 port 里有 17 种传 userId 的方式）。
 * 但 P16 要等 B12 的 platform 迁移，在那之前这里显式传——B12 完成后本字段删除。</p>
 *
 * @param conversationId 会话 ID（巩固的寻址键：现有触发点只有「一轮对话结束」）
 *
 * @param userId 归属用户 ID（用于解析 AI 供应商；B12 起改由 IdentityPort 提供）
 *
 * @param forceSummary true=强制产出摘要（跳过「本轮是否有实质内容」的判定）
 */
public record ConsolidateCommand(
        long conversationId,
        long userId,
        boolean forceSummary) {
}
