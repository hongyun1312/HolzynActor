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

package com.holzyn.actor.shared.port;

import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 世界引擎跨日规划钩子（P2b；agent 提供实现）。
 *
 * <p>世界每小时/跨日要推动角色目标与日计划，但规划是角色心智，归 agent；
 * world 只按游戏时刻调用。P2b 把 {@code WorldEngine} 搬进 world 后，这是它
 * 不再直连 {@code PlanningService} 的出口。</p>
 */
@FrozenApi(since = "1.3.0", owner = "agent", status = FrozenApi.Status.DRAFT,
        note = "P2b；WorldEngine 跨日规划三入口")
public interface WorldEnginePlanningPort {

    /**
     * 清理到期的目标生命周期。
     *
     * @param projectId 项目 ID
     *
     * @param gameSecond 当前游戏秒
     *
     * @return 处理数量
     */
    int sweepGoalLifecycle(long projectId, long gameSecond);

    /**
     * 确保角色当日计划存在（缺失则生成）。
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 角色引用
     *
     * @param gameHour 当前游戏小时
     *
     * @return 计划文本（可空）
     */
    String ensurePlanDay(long projectId, String characterRef, long gameHour);

    /**
     * 为无目标角色生成目标。
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 角色引用
     *
     * @param gameHour 当前游戏小时
     *
     * @return 生成数量
     */
    int generateGoal(long projectId, String characterRef, long gameHour);
}
