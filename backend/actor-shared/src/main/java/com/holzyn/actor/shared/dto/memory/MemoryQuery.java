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
 * 记忆检索请求（{@link com.holzyn.actor.shared.port.memory.MemoryPort#retrieve}）。
 *
 * <p>对应现状 {@code AgentMemoryService.retrieve(projectId, characterRef, query, topK)}。
 * 检索打分（重要度 × 新鲜度 × 相关度）是提供方的实现细节，不进契约——否则 「memory 双实现」
 * 就只能有一个打分公式，替换实现立刻变行为变更。</p>
 *
 * @param projectId 项目 ID
 * @param characterRef 角色引用
 * @param text 检索文本（可为空：空串表示「不带语义相关性的最近记忆」）
 * @param topK 返回条数上限（≤ 0 时由提供方取默认值）
 */
public record MemoryQuery(
        long projectId,
        String characterRef,
        String text,
        int topK) {
}
