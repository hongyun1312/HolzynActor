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

package com.holzyn.actor.shared.dto.decision;

/**
 * 决策重试作业视图（P154；实体 {@code ActorDecisionRetry} 不出 agent）。
 *
 * <p><b>为什么需要它</b>：世界引擎重跑决策需要 {@code projectId/characterId/userId/
 * gameSecond/attemptCount}；不回传视图，world 侧就只能再查一次库，或让 JPA 实体穿过契约。
 * 视图只带「重跑所需 + 日志可读」的列，状态机、退避、错误原因仍留在提供方。</p>
 *
 * @param id 作业 ID
 *
 * @param projectId 项目 ID
 *
 * @param characterId 角色 ID
 *
 * @param characterRef 统一角色引用（{@code npc:{id}}；可空）
 *
 * @param userId 归属用户 ID（可空）
 *
 * @param gameSecond 原定决策时刻（游戏秒；重试成功回填到该位置）
 *
 * @param attemptCount 已尝试次数（初始 0）
 */
public record DecisionRetryJobView(
        Long id,
        Long projectId,
        Long characterId,
        String characterRef,
        Long userId,
        long gameSecond,
        int attemptCount) {
}
