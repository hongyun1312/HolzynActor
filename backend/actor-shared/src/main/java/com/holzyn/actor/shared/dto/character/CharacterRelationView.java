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

package com.holzyn.actor.shared.dto.character;

/**
 * 角色关系视图（来自 {@code actor_character_relation}）。
 *
 * <p><b>为什么两端都是「id + ref + name」三件套</b>：关系表用 id 关联，但记忆基线按角色引用
 * （{@code npc:{id}} / {@code special:{id}}）匹配——同一对角色在两侧可能只有一侧的 ref 非空。
 * 只给 id 会让「引用匹配」退化成「再查一次角色」，只给 name 又无法做归属校验。</p>
 *
 * @param fromCharacterId 起点角色 ID（可空）
 *
 * @param toCharacterId 终点角色 ID（可空）
 *
 * @param fromRef 起点角色引用（可空）
 *
 * @param toRef 终点角色引用（可空）
 *
 * @param fromName 起点角色名（可空）
 *
 * @param toName 终点角色名（可空）
 *
 * @param relationType 关系类型（可空=相识）
 *
 * @param relationState 关系状态（{@code intimate} 等，可空）
 *
 * @param affinity 好感（可空）
 *
 * @param relationId 关系行 ID（可空；加宽——世界图谱把关系当边渲染，边要有稳定键，
 *        否则同一对角色之间两条关系（如「师徒」+「亲缘」）在前端会并成一条）
 *
 * @param trust 信任（可空；加宽——图谱的关系边要同时显示好感与信任，两列本就同表）
 *
 * @param description 关系描述（可空；加宽——同上，图谱工具提示直接展示原文）
 */
public record CharacterRelationView(Long fromCharacterId, Long toCharacterId, String fromRef, String toRef,
                                    String fromName, String toName, String relationType, String relationState,
                                    Integer affinity, Long relationId, Integer trust, String description) {
}
