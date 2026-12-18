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

import com.holzyn.actor.shared.contract.FrozenApi;
import com.holzyn.actor.shared.port.CharacterQueryPort;


/**
 * 角色关系动态更新契约（world 效果层的 {@code relation.delta} 收口）。
 *
 * <p><b>为什么只有一个写方法</b>：关系表是<b>单一写入口</b>（动态学服务内部负责建行、
 * 镜像基线、显著性整形、状态机与事件发布）。世界侧需要的只是「给这对关系加一点好感和信任」，
 * 任何把中间量（旧值、整形后的增量、状态名）暴露出来的读方法，都会诱使调用方自己算一遍。
 * 因此这里只开写面；读面走 {@link CharacterQueryPort#relationsOfProject}。</p>
 *
 * <p><b>为什么增量是两个而不是一个</b>：效果 op 的 {@code relation.delta} 允许分别给
 * {@code affinity}/{@code trust}（信任不再恒等于好感的一半）。单增量重载是旧口径的糖，
 * 契约只保留精确形状，糖留在调用方。</p>
 */
@FrozenApi(since = "1.2.0", owner = "agent", status = FrozenApi.Status.DRAFT,
        note = "第 141 次：world EffectApplier 不再直连 RelationDynamicsService")
public interface CharacterRelationPort {

    /**
     * 好感/信任精确更新（两个增量分别钳制）。
     *
     * @param projectId     项目 ID
     *
     * @param fromRef       发起方统一角色引用（{@code npc:{id}} / {@code player:{id}}）
     *
     * @param toRef         目标方统一角色引用
     *
     * @param affinityDelta 好感增量（提供方钳制到 -100~100）
     *
     * @param trustDelta    信任增量（提供方钳制到 -100~100）
     *
     * @param reason        变更原因（可空）
     */
    void updateRelation(long projectId, String fromRef, String toRef,
                        int affinityDelta, int trustDelta, String reason);
}
