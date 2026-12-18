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
 * 角色活动状态快照（P76 的只读投影）。
 *
 * <p><b>谁提供</b>：{@code npc} 插件（{@code NpcActivityStateService.activityByRef}）。
 * <b>谁消费</b>：map 的沙盘状态同步（把「行动文本」对齐成「活动状态 + 移动状态」）。</p>
 *
 * <p><b>为什么返回列表而不是 {@code Map<String, ActivitySnapshot>}</b>：契约签名禁 {@code Map}
 * （{@code ContractGuardTest} 的签名宽度规则）。原接口用 Map 只是「按 ref 查」的便利，
 * 消费方遍历一次建索引即可；返回列表还顺带保证了顺序（按角色 ID 升序）。</p>
 *
 * @param npcRef 角色引用
 *
 * @param state 活动状态（{@code idle}/{@code walk}/{@code work}…）
 *
 * @param lastAction 最近一次行动文本（可空）
 */
public record ActivitySnapshot(
        String npcRef,
        String state,
        String lastAction
) {
}
