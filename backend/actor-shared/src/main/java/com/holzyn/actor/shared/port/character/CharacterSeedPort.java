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

package com.holzyn.actor.shared.port.character;

import com.holzyn.actor.shared.dto.character.CharacterSeedCommand;
import com.holzyn.actor.shared.contract.FrozenApi;
import com.holzyn.actor.shared.port.CharacterQueryPort;

/**
 * 角色落库写入口（P47）。
 *
 * <p><b>谁提供</b>：{@code npc} 插件（{@code actor_profile} 的唯一写入口）。
 * <b>谁消费</b>：worldgen（角色生成后的自动落库）。</p>
 *
 * <p><b>为什么读侧在{@link CharacterQueryPort}之外单开一个 {@code existingOfProject}</b>：
 * 幂等判定要的是「这个名字在不在」，不是「这个角色长什么样」。{@code CharacterQueryPort}
 * 的 {@code characterOf/byProject} 会装配 20+ 字段视图（含关系、目标、脑内状态），
 * 生成 40 个角色就要读 40 次全字段。这里只要 id + name 两列。</p>
 *
 * <p><b>为什么 {@code create} 返回 {@code long} 而不是视图</b>：调用方只需要新 ID 回填
 * 「created + characterId」；把刚写入的行再读一遍会多一次查询，且在同一个事务里读到的
 * 可能还是旧快照（取决于实现）。</p>
 *
 * <p><b>事务边界</b>：{@code create} <b>不开事务</b>（§5.4 T2），落在调用方事务里——
 * worldgen 的角色落库是一次事务内的批量插入（40 个角色要么都进，要么都不进）。</p>
 */
@FrozenApi(since = "1.2.0", owner = "npc", status = FrozenApi.Status.DRAFT,
        note = "P47；npc 侧最小写面（单行创建）；读面统一在 CharacterQueryPort")
public interface CharacterSeedPort {

    /**
     * 创建一个角色行。
     *
     * @param command 角色内容
     *
     * @return 新角色 ID
     */
    long create(CharacterSeedCommand command);
}
