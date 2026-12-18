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
 * 角色引用视图（P47 的只读投影）。
 *
 * <p><b>谁提供</b>：{@code npc} 插件（{@code actor_profile} 未删除行）。
 * <b>谁消费</b>：worldgen（角色落库的幂等索引：同项目同名跳过）。</p>
 *
 * <p><b>为什么只有 id + name</b>：幂等判定只需要「这个名字在不在」，落库后才用 id 回填结果。
 * 复用 {@code CharacterView}（20+ 字段）会为了一次判重把整张角色档案读出来——
 * 生成一个有 40 个角色的世界，就是 40 次全字段读取。</p>
 *
 * @param id 角色 ID
 *
 * @param name 角色名（原始名，调用方按去空格+小写归一后比较）
 */
public record CharacterRefView(Long id, String name) {
}
