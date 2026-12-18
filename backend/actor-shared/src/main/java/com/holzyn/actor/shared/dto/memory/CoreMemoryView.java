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
 * L3 核心记忆块（P116 {@code MemoryQueryPort} 的读面快照）。
 *
 * <p>核心记忆是「这个人对自己/世界最笃定的几句话」，按块组织（blockKey 稳定、blockName 给人看）。
 * 成长域只读 {@code content} 与 {@code importance}（遗传用它当表观遗传输入、偏移用它当强证据），
 * 版本化细节（{@code supersedesId} / {@code version} / {@code editableByAgent}）留在记忆域。</p>
 *
 * @param coreId 核心记忆行主键
 *
 * @param characterRef 归属角色引用
 *
 * @param blockKey 块键（稳定标识，如 {@code identity}）
 *
 * @param blockName 块名（给人看的中文名）
 *
 * @param content 正文
 *
 * @param importance 重要度（1~5，历史数据可能为空）
 */
public record CoreMemoryView(
        Long coreId,
        String characterRef,
        String blockKey,
        String blockName,
        String content,
        Integer importance) {
}
