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

import com.holzyn.actor.domain.agent.initiative.service.NpcInitiativeService;
import com.holzyn.actor.domain.agent.learning.LearningService;
import com.holzyn.actor.domain.agent.runtime.IdleFrequencyService;
import com.holzyn.actor.domain.agent.runtime.SolitudeService;
import com.holzyn.actor.domain.agent.runtime.WaitPlanService;
import com.holzyn.actor.domain.agent.thinking.service.PlanningService;
import com.holzyn.actor.shared.port.world.WorldEngineMindPort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Agent side of {@link WorldEngineMindPort}: the engine asks, the character mind answers.
 *
 * <p>It is a pure delegation surface on purpose. The six services keep their own rules; what this
 * class adds is one wiring point instead of six, so a missing dependency or a bean-cycle shows up
 * once rather than as a phase that silently stops running.</p>
 */
@Component
@RequiredArgsConstructor
public class WorldEngineMindAdapter implements WorldEngineMindPort {

    private final IdleFrequencyService idleFrequencyService;
    private final NpcInitiativeService npcInitiativeService;
    private final LearningService learningService;
    private final PlanningService planningService;
    private final SolitudeService solitudeService;
    private final WaitPlanService waitPlanService;

    @Override
    public boolean shouldSkipPeriodic(long projectId, String npcRef, long gameSecond) {
        return idleFrequencyService.shouldSkipPeriodic(projectId, npcRef, gameSecond);
    }

    @Override
    public int scan(long projectId, long gameSecond) {
        return npcInitiativeService.scan(projectId, gameSecond);
    }

    @Override
    public void scheduleConsolidation(long projectId, long gameHour) {
        learningService.scheduleConsolidation(projectId, gameHour);
    }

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

    @Override
    public String solitudeSegment(long projectId, String npcRef) {
        return solitudeService.solitudeSegment(projectId, npcRef);
    }

    @Override
    public void runDueWaitPlans(long projectId, long gameSecond) {
        waitPlanService.runDueWaitPlans(projectId, gameSecond);
    }
}
