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

package com.holzyn.actor.domain.agent.thinking.api;

import com.holzyn.actor.domain.agent.thinking.service.PlanningService;
import com.holzyn.actor.shared.error.R;
import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.shared.util.NpcRefs;
import com.holzyn.actor.support.task.TaskRuntime;
import com.holzyn.actor.support.task.TaskSnapshot;
import com.holzyn.actor.support.task.TaskSpec;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Task-backed AI goal generation for one character.
 */
@RestController
@RequestMapping("/api/worlds/{projectId}/characters/{characterId}/goals")
@RequiredArgsConstructor
public class GoalRunController {

    private final PlanningService planningService;
    private final TaskRuntime taskRuntime;
    private final IdentityPort identityPort;

    @PostMapping("/generate/runs")
    public R<TaskSnapshot> generate(@PathVariable Long projectId, @PathVariable Long characterId) {
        Long userId = identityPort.currentUserId();
        TaskSpec spec = TaskSpec.of("character-goal-generate", userId,
                "character:" + characterId + ":goals", "character-goal-generate:" + characterId);
        return R.ok(taskRuntime.submit(spec,
                task -> task.complete(planningService.generateGoal(projectId, NpcRefs.of(characterId), null))).snapshot());
    }
}
