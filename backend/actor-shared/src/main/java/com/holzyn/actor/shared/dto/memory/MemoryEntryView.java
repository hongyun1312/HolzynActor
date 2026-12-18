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
 * L2 记忆条目（P116 {@code MemoryQueryPort} 的读面快照）。
 *
 * <p><b>为什么只有 6 列</b>：调用方（人格偏移证据、可发生空间候选）真正用的是
 * 「这条记忆是什么类型、说了什么、有多重要、被回想了几次」；
 * {@code contextJson} / {@code supersedesId} / {@code version} 是记忆域内部的版本化细节，
 * 交出去只会诱使调用方写 if。</p>
 *
 * @param memoryId 记忆行主键
 *
 * @param characterId 归属角色 ID（项目级记忆为 {@code null}）
 *
 * @param characterRef 归属角色引用（项目级记忆为 {@code null}）
 *
 * @param type 记忆类型（semantic / episodic / reflection / plan …）
 *
 * @param content 正文
 *
 * @param importance 重要度（1~5，历史数据可能为空）
 *
 * @param accessCount 被回想次数（打分用「重复」因子）
 */
public record MemoryEntryView(
        Long memoryId,
        Long characterId,
        String characterRef,
        String type,
        String content,
        Integer importance,
        Integer accessCount) {
}
