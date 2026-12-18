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
 * 记忆写入请求（{@link com.holzyn.actor.shared.port.memory.MemoryPort#recordObservation}）。
 *
 * <p><b>字段来源</b>：现状 {@code AgentMemoryService.recordObservation(projectId, characterRef, content,
 * importance)} 的四个参数原样搬来，不多不少——契约的第一版只允许「现状已经有的东西」，
 * 新增字段必须等消费方先提出真实需求（S4）。</p>
 *
 * <p><b>{@code characterRef = null} 是「项目级记忆」</b>（世界大事记）：遗留实现里它对应
 * {@code recordProjectMemory}，所有角色都能在上下文中看到。这不是「忘了填」——
 * 因此本字段<b>不允许</b>用空串代替 null（两者在遗留实现里走的是不同分支）。</p>
 *
 * <p><b>{@code source} 是调用方视角的自由文本</b>（如 {@code event} / {@code dialog} / {@code plan}），
 * 提供方<b>可以忽略</b>，且禁止用它做分支判断： 曾把它写成「白名单枚举，未知值必须拒绝」，
 * 接真实实现时发现遗留的 {@code actor_memory.source} 列是<b>实体侧</b>枚举
 * （{@code ActorMemoryTypes.SOURCE_*}），与调用方标记不同源——硬校验只会制造假的失败。
 * 统一两侧语义后再决定是否收窄。</p>
 *
 * @param projectId 项目 ID
 *
 * @param characterRef 角色引用（{@code npc:{id}} / {@code player:{id}}）；{@code null}=项目级记忆
 *
 * @param content 记忆正文（已由调用方去噪、去寒暄；本契约不做内容加工）
 *
 * @param importance 重要度（遗留实现夹到 1–5，{@code null} 语义等价于 1）
 *
 * @param source 来源标记（自由文本，可空；提供方可忽略）
 */
public record MemoryWrite(
        long projectId,
        String characterRef,
        String content,
        int importance,
        String source) {
}
