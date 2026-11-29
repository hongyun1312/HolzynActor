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

import com.holzyn.actor.domain.agent.thinking.service.PlanningService;
import com.holzyn.actor.shared.port.WorldEnginePlanningPort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * {@link WorldEnginePlanningPort} 的 agent 实现（P2b）：转调 {@link PlanningService}。
 */
@Component
@RequiredArgsConstructor
public class WorldEnginePlanningPortAdapter implements WorldEnginePlanningPort {

    private final PlanningService planningService;

    @Override
    public int sweepGoalLifecycle(long projectId, long gameSecond) {
        return planningService.sweepGoalLifecycle(projectId, gameSecond);
    }

    @Override
    public String ensurePlanDay(long projectId, String characterRef, long gameHour) {
        return planningService.ensurePlanDay(projectId, characterRef, gameHour);
    }

    @Override
    public int generateGoal(long projectId, String characterRef, long gameHour) {
        return planningService.generateGoal(projectId, characterRef, gameHour);
    }
}
