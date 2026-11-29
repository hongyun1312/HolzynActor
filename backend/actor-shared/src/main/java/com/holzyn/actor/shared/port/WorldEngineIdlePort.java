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
 * 世界引擎空闲降频钩子（P2b；agent 提供实现）。
 *
 * <p>「刚决策过、无新刺激」的角色跳过本轮周期决策，是角色决策频率策略；
 * world 只按游戏秒询问是否跳过。</p>
 */
@FrozenApi(since = "1.3.0", owner = "agent", status = FrozenApi.Status.DRAFT,
        note = "P2b；替代 WorldEngine 直连 IdleFrequencyService")
public interface WorldEngineIdlePort {

    /**
     * 是否跳过本次周期决策。
     *
     * @param projectId 项目 ID
     *
     * @param npcRef 角色引用
     *
     * @param gameSecond 当前游戏秒
     *
     * @return true=跳过
     */
    boolean shouldSkipPeriodic(long projectId, String npcRef, long gameSecond);
}
