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

import java.time.LocalDateTime;

/**
 * 世界引擎配置视图（P2b；{@code actor_world_engine} 的只读投影）。
 *
 * <p>为什么只给 agent 一个视图而不是实体：P2b 把实体与仓库搬进 world 构件后，
 * agent 侧的强度闸门、激活闸门、规划/反思回退都只能通过契约读配置，
 * 实体不能跨构件暴露（AGENTS §8.1.9）。</p>
 *
 * @param projectId 项目 ID
 *
 * @param budgetPerTick 每 tick AI 预算
 *
 * @param maxStepHours 单次推进步长封顶（游戏小时）
 *
 * @param runMode 运行模式（minimal/standard/ultimate）
 *
 * @param aiIntensity AI 强度（programmatic/light/full/max）
 *
 * @param realtimeDecisionEnabled 手动常开标记（0/1）
 *
 * @param lastAiBudgetResetAt 最近一次预算重置时刻
 */
public record WorldEngineConfigView(
        Long projectId,
        Integer budgetPerTick,
        Integer maxStepHours,
        String runMode,
        String aiIntensity,
        Integer realtimeDecisionEnabled,
        LocalDateTime lastAiBudgetResetAt
) {
}
