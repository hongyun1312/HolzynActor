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
 * 中观组织成员关系视图（P47 的只读投影）。
 *
 * <p><b>谁提供</b>：{@code world} 插件（{@code actor_meso_membership} 的行）。<b>谁消费</b>：
 * character（关系拓扑：一个角色只画一条主要归属）。</p>
 *
 * <p><b>为什么 {@code role} 必带</b>：同一角色可能在多个组织里（村民 + 行会学徒），关系拓扑要挑
 * 「主要」那一条——优先级规则（组长 &gt; 骨干 &gt; 普通成员）是<b>消费方的展示口径</b>，
 * 不是 world 的写入事实，所以契约只给角色原文，挑哪条由调用方决定。反过来若让 world 返回
 * 「主要组织」，图谱页与关系图的口径会分叉。</p>
 *
 * @param actorId 角色 ID
 *
 * @param groupId 组织 ID
 *
 * @param role 组内角色（leader / core / member；可空按 member 处理）
 */
public record WorldMesoMembershipView(long actorId, long groupId, String role) {
}
