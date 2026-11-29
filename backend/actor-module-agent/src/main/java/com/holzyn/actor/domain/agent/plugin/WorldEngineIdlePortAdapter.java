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

package com.holzyn.actor.domain.agent.plugin;

import com.holzyn.actor.domain.agent.runtime.IdleFrequencyService;
import com.holzyn.actor.shared.port.WorldEngineIdlePort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * {@link WorldEngineIdlePort} 的 agent 实现（P2b）：转调空闲降频判定。
 */
@Component
@RequiredArgsConstructor
public class WorldEngineIdlePortAdapter implements WorldEngineIdlePort {

    private final IdleFrequencyService idleFrequencyService;

    @Override
    public boolean shouldSkipPeriodic(long projectId, String npcRef, long gameSecond) {
        return idleFrequencyService.shouldSkipPeriodic(projectId, npcRef, gameSecond);
    }
}
