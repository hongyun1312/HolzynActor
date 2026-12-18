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

package com.holzyn.actor.domain.world.service;

import com.holzyn.actor.domain.world.entity.ActorWorldSetting;
import com.holzyn.actor.shared.dto.world.WorldSettingView;
import com.holzyn.actor.shared.view.WorldCategory;

/**
 * Entity-to-contract mapping for the world setting.
 *
 * The port adapter and the in-module readers both need the same twenty components in the same order.
 * Keeping one mapper means a new column is added once; before this existed, readers that held the
 * entity rendered the setting by hand and only the adapter knew the contract, which is how two
 * services ended up reading the same world through different field sets.
 *
 * Mapper only: no lookup, no defaulting, no text assembly. Text assembly belongs to
 * {@code WorldSettingDigest}.
 *
 * Module: world (entity to contract bridge)
 */
public final class WorldSettingViews {

    private WorldSettingViews() {
    }

    /**
     * Maps an entity to its contract view; returns null for a null entity.
     *
     * The genre leaves as its stable code, not the stored Chinese label: the contract is read by the
     * settings form, by the gallery and by prompt builders, and only a code survives all three
     * without dragging one language into the other.
     */
    public static WorldSettingView of(ActorWorldSetting setting) {
        if (setting == null) {
            return null;
        }
        return new WorldSettingView(setting.getId(), setting.getProjectId(), setting.getVersion(),
                setting.getName(), WorldCategory.codeOf(setting.getGenre()), setting.getWorldMode(),
                setting.getContentLanguage(), setting.getEra(), setting.getGeography(),
                setting.getFactions(), setting.getMagicSystem(), setting.getCulture(), setting.getHistory(),
                setting.getFreeText(), setting.getCommonKnowledge(), setting.getCommonKnowledgeAt(),
                setting.getStatus(), setting.getWorldgenTaskId(), setting.getCreatedAt(), setting.getUpdatedAt());
    }
}
