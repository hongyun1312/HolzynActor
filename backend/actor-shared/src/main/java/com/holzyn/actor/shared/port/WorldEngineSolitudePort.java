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
 * 世界引擎独处段钩子（P2b；agent 提供实现）。
 *
 * <p>角色决策前要追加【独处】段，这是角色心智文本；world 只把它拼进决策输入。</p>
 */
@FrozenApi(since = "1.3.0", owner = "agent", status = FrozenApi.Status.DRAFT,
        note = "P2b；替代 WorldEngine 直连 SolitudeService")
public interface WorldEngineSolitudePort {

    /**
     * 生成角色的独处段文本。
     *
     * @param projectId 项目 ID
     *
     * @param npcRef 角色引用
     *
     * @return 独处段（可空/空串表示无）
     */
    String solitudeSegment(long projectId, String npcRef);
}
