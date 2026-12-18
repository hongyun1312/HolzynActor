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
 * 世界引擎单轮预算统计视图（P2b；{@code actor_world_engine_tick_stat} 的只读投影）。
 *
 * @param gameSecond 本轮推进到的游戏秒
 *
 * @param budgetTotal 本轮预算总量
 *
 * @param budgetUsed 本轮实际消耗
 *
 * @param exhaustedDecisions 预算耗尽降级决策数
 *
 * @param aiDecisions AI 决策数
 *
 * @param fallbackDecisions 程序化兜底决策数
 *
 * @param missingDecisions 决策缺失数
 *
 * @param createdAt 落库时刻
 */
public record WorldEngineTickStatView(
        Long gameSecond,
        Integer budgetTotal,
        Integer budgetUsed,
        Integer exhaustedDecisions,
        Integer aiDecisions,
        Integer fallbackDecisions,
        Integer missingDecisions,
        LocalDateTime createdAt
) {
}
