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
 * 世界引擎主动性钩子（P2b；agent 提供实现）。
 *
 * <p>世界每小时扫描一次角色主动性（目标/关系/处境触发），world 不拥有动机模型。</p>
 */
@FrozenApi(since = "1.3.0", owner = "agent", status = FrozenApi.Status.DRAFT,
        note = "P2b；替代 WorldEngine 直连 NpcInitiativeService")
public interface WorldEngineInitiativePort {

    /**
     * 扫描一轮主动性。
     *
     * @param projectId 项目 ID
     *
     * @param gameSecond 当前游戏秒
     *
     * @return 触发数量
     */
    int scan(long projectId, long gameSecond);
}
