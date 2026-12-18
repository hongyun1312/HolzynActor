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

package com.holzyn.actor.shared.dto.world;

/**
 * 世界演化的一拍（{@code actor_evolution_turn}）的只读投影（P54）。
 *
 * <p><b>为什么 {@code characterId} 可空</b>：系统旁白（场景切换、氛围描写）没有发言角色。
 * 用 {@code 0} 当哨兵会让「系统」与「角色 0」在调用方看起来一样，而这两者在渲染历史时
 * 前缀完全不同（{@code 【旁白】} vs 角色名）。</p>
 *
 * <p><b>为什么 {@code type} 是字符串而不是枚举</b>：类型集合由 world 的演化机制维护
 * （{@code text}/{@code action}/{@code system}），扮演层只负责把它映射成中文前缀；
 * 在契约里固化枚举会让 world 新增一种拍类型时被迫改契约。</p>
 *
 * @param id 拍行主键
 *
 * @param characterId 发言角色 ID（可空=系统旁白）
 *
 * @param role 消息角色（{@code assistant}/{@code system}；可空）
 *
 * @param type 拍类型（{@code text}/{@code action}/{@code system}；可空）
 *
 * @param content 内容文本（可空）
 */
public record WorldEvolutionTurnView(Long id, Long characterId, String role,
                                     String type, String content) {
}
