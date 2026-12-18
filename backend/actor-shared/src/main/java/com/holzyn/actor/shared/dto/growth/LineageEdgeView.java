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

package com.holzyn.actor.shared.dto.growth;

/**
 * 谱系边（{@link com.holzyn.actor.shared.port.growth.GrowthLineagePort#edgesOfProject}）。
 *
 * <p><b>为什么是「最小三列」</b>：关系拓扑的家族维只做并查集——需要两端引用与「这条边还成不成立」
 * （已终止的婚姻不再连家）。{@code actor_growth_lineage} 的其他列（世代、来源场景、备注）
 * 对消费方没有语义，带过去只会让表结构变成契约。</p>
 *
 * @param fromRef 起点角色引用（{@code npc:{id}}）
 *
 * @param toRef 终点角色引用（{@code npc:{id}}）
 *
 * @param active 是否生效（1=生效 / 0=已终止 / null=未标注，按生效处理）
 */
public record LineageEdgeView(
        String fromRef,
        String toRef,
        Integer active) {
}
