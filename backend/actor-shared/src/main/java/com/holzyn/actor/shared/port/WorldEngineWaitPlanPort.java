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
 * 世界引擎等待计划钩子（P2b；agent 提供实现）。
 *
 * <p>「等到某时刻再做」的计划由角色行动层维护；world 每小时把到点计划唤醒。</p>
 */
@FrozenApi(since = "1.3.0", owner = "agent", status = FrozenApi.Status.DRAFT,
        note = "P2b；替代 WorldEngine 直连 WaitPlanService")
public interface WorldEngineWaitPlanPort {

    /**
     * 执行到点的等待计划。
     *
     * @param projectId 项目 ID
     *
     * @param gameSecond 当前游戏秒
     */
    void runDueWaitPlans(long projectId, long gameSecond);
}
