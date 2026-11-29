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
 * 世界引擎学习周期钩子（P2b；agent 提供实现）。
 *
 * <p>世界的记忆/反思巩固节奏由世界边界触发，但学习与反思是角色心智；
 * world 只负责「到点了」，不拥有学习实现。</p>
 */
@FrozenApi(since = "1.3.0", owner = "agent", status = FrozenApi.Status.DRAFT,
        note = "P2b；替代 WorldEngine 直连 LearningService")
public interface WorldEngineLearningPort {

    /**
     * 调度一次周期巩固（具体是否执行由实现按学习配置判断）。
     *
     * @param projectId 项目 ID
     *
     * @param gameHour 当前游戏小时
     */
    void scheduleConsolidation(long projectId, long gameHour);
}
