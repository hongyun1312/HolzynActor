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

package com.holzyn.actor.domain.world.fact.service;

import com.holzyn.actor.domain.world.fact.entity.ActorWorldFact;
import com.holzyn.actor.shared.dto.world.WorldFactView;

/**
 * 事实实体 → 契约视图的单一转换点（剩余次批）。
 *
 * <p><b>为什么独立成类</b>：事实视图同时被 {@code WorldFactPortAdapter}（对外端口）与
 * {@code WorldFactDecisionSignal}（决策链内部判定）使用；两处各写一份字段映射，
 * 一旦实体加列就会「端口看得见、决策看不见」，且字段顺序错位不会被编译器发现
 * （全是 {@code Long} / {@code String}）。</p>
 */
public final class WorldFactViews {

    private WorldFactViews() {
    }

    /**
     * 实体 → 视图。
     *
     * @param fact 事实实体（可空）
     *
     * @return 视图；实体为 null 时返回 null
     */
    public static WorldFactView toView(ActorWorldFact fact) {
        if (fact == null) {
            return null;
        }
        return new WorldFactView(fact.getId(), fact.getProjectId(), fact.getFactType(), fact.getFactKey(),
                fact.getName(), fact.getStateText(), fact.getAttributesJson(), fact.getLocationId(),
                fact.getLocationName(), fact.getVisibility(), fact.getAuthority(), fact.getVersion(),
                fact.getValidFromGameSecond(), fact.getValidToGameSecond(), fact.getStatus(),
                fact.getSourceEventId());
    }
}
