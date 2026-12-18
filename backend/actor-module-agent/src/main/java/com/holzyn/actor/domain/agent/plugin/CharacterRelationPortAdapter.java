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

package com.holzyn.actor.domain.agent.plugin;

import com.holzyn.actor.domain.agent.learning.service.RelationDynamicsService;
import com.holzyn.actor.shared.port.character.CharacterRelationPort;

/**
 * {@link CharacterRelationPort} 的过渡实现：世界效果层 → 关系动态学。
 *
 * <p><b>为什么直接委托、不做任何加工</b>：关系表是单一写入口，建行/镜像基线/显著性整形/
 * 状态机/事件发布都在动态学服务内部。适配器一旦在这里补一次钳制或补一次建行，
 * 「关系怎么变」就有了第二份定义（迁移前两处曾各钳一次，实测出现一边 55 一边 0 的单边塌陷）。</p>
 *
 * <p><b>为什么没有 {@code available()}</b>：动态学服务是无条件装配的 {@code @Service}，
 * 开关（{@code relationsEnabled}）是<b>写入时</b>的语义，不是装配语义——
 * 把开关折进可用性会让「关掉动态学」变成「关掉世界」，行为差得远。</p>
 */
public class CharacterRelationPortAdapter implements CharacterRelationPort {

    private final RelationDynamicsService relationDynamicsService;

    /**
     * 构造。
     *
     * @param relationDynamicsService 关系动态学服务
     */
    public CharacterRelationPortAdapter(RelationDynamicsService relationDynamicsService) {
        this.relationDynamicsService = relationDynamicsService;
    }

    @Override
    public void updateRelation(long projectId, String fromRef, String toRef,
                               int affinityDelta, int trustDelta, String reason) {
        relationDynamicsService.updateRelation(projectId, fromRef, toRef, affinityDelta, trustDelta, reason);
    }
}
