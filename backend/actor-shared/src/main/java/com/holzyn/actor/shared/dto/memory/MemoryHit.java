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

package com.holzyn.actor.shared.dto.memory;

/**
 * 一条被检索到的记忆（{@link com.holzyn.actor.shared.port.memory.MemoryPort#retrieve} 的元素）。
 *
 * <p><b>为什么不直接返回 {@code ActorMemory} 实体</b>：现状 {@code AgentMemoryService.retrieve()}
 * 返回 {@code List<ActorMemory>}，实体带着 {@code projectId} / {@code deleted} / {@code version} /
 * {@code contextJson} 等 18 个字段穿到 agent / growth / dialogue / npc 四个模块，
 * 任何一次表结构变更都要改四个模块（设计文档 §5.3「实体隐藏」的第一步就是掐掉这条链）。</p>
 *
 * <p><b>{@code memoryId} 为什么还在</b>：消歧与「标记已读/已合并」需要稳定标识；但没有 {@code memoryId}
 * 之外的任何可写字段，消费方拿到的是一条只读事实，不是可改的行。</p>
 *
 * @param memoryId 记忆 ID（跨调用稳定）
 * @param content 记忆正文
 * @param importance 重要度（1–10）
 * @param type 记忆类型（{@code semantic} / {@code episodic} / {@code procedural} …，提供方定义）
 * @param score 本次检索得分（仅用于排序与调试，不保证跨实现可比）
 */
public record MemoryHit(
        long memoryId,
        String content,
        int importance,
        String type,
        double score) {
}
