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
 * 角色档案只读视图（P01 的最小投影）。
 *
 * <p>只收「渲染一句身份描述」用得到的字段：姓名/种族/职业/归属/常在位置/详情摘要。
 * 实体上的性格、背景、关系网等列不进视图——搬一次 25 列的实体会把 npc 的表结构钉进冻结面。</p>
 *
 * @param characterId 角色 ID（{@code actor_profile.id}）
 *
 * @param projectId 归属项目（可空）
 *
 * @param name 姓名（可空）
 *
 * @param race 种族（可空）
 *
 * @param occupation 职业（可空）
 *
 * @param affiliation 归属（可空）
 *
 * @param location 常在位置（可空）
 *
 * @param detail 详情摘要（可空）
 *
 * @param deleted 软删标记（0=未删）
 */
public record CharacterView(Long characterId, Long projectId, String name, String race, String occupation,
                            String affiliation, String location, String detail, Integer deleted) {
}
