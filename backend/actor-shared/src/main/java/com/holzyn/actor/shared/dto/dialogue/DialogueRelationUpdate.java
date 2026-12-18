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

package com.holzyn.actor.shared.dto.dialogue;

/**
 * 一次关系沉淀写回（P54 的写入口）。
 *
 * <p><b>谁消费</b>：world 的对话抽取（{@code dialog_digest} 从对话里抽出关系 delta 后写回玩家关系）。
 * <b>谁提供</b>：dialogue（{@code actor_player_relation} 的唯一写入口
 * {@code PlayerProfileService}）。</p>
 *
 * <p><b>为什么 delta 是 {@code Integer} 而不是 {@code int}</b>：{@code null} 与 {@code 0} 在原语义里
 * 含义不同——前者是「这轮没抽到该维度」，后者是「抽到了但为 0」。换成基本类型后两者都是 0，
 * 幂等语义（version 是否 +1）会跟着变。</p>
 *
 * <p><b>为什么 {@code stage} / {@code note} / {@code stateSummary} 保留原样的「空串语义」</b>：
 * 空串在原实现里分别表示「保持现状」与「清空备注」，两者不等价。契约不做归一会丢信息。</p>
 *
 * @param projectId 项目 ID
 *
 * @param userId 用户 ID
 *
 * @param characterRef 对谈角色引用
 *
 * @param affinityDelta 好感 delta（{@code null}/0=不改）
 *
 * @param trustDelta 信任 delta（{@code null}/0=不改）
 *
 * @param stage 关系阶段（{@code null}/空串=保持现状）
 *
 * @param note 备注（{@code null}=不改；空串=清空）
 *
 * @param stateSummary 关系状态摘要（{@code null}/空串=保持现状）
 */
public record DialogueRelationUpdate(
        long projectId,
        long userId,
        String characterRef,
        Integer affinityDelta,
        Integer trustDelta,
        String stage,
        String note,
        String stateSummary
) {
}
