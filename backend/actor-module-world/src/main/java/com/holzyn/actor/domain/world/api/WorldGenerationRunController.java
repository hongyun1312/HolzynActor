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

package com.holzyn.actor.domain.world.api;

import com.holzyn.actor.domain.world.service.SceneService;
import com.holzyn.actor.domain.world.service.TimelineService;
import com.holzyn.actor.shared.error.R;
import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.support.task.TaskRuntime;
import com.holzyn.actor.support.task.TaskSnapshot;
import com.holzyn.actor.support.task.TaskSpec;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Task-backed AI scene and timeline event generation.
 */
@RestController
@RequestMapping("/api/worlds/{projectId}")
@RequiredArgsConstructor
public class WorldGenerationRunController {

    private final SceneService sceneService;
    private final TimelineService timelineService;
    private final TaskRuntime taskRuntime;
    private final IdentityPort identityPort;

    @PostMapping("/scenes/ai-generate/runs")
    public R<TaskSnapshot> generateScenes(@PathVariable Long projectId,
                                          @RequestBody(required = false) Map<String, Object> body) {
        Long userId = identityPort.currentUserId();
        TaskSpec spec = TaskSpec.of("scene-ai-generate", userId,
                "project:" + projectId + ":scenes", "scene-generate:" + projectId);
        return R.ok(taskRuntime.submit(spec,
                task -> task.complete(sceneService.aiGenerate(projectId, userId, body))).snapshot());
    }

    @PostMapping("/events/ai-generate/runs")
    public R<TaskSnapshot> generateEvent(@PathVariable Long projectId) {
        Long userId = identityPort.currentUserId();
        TaskSpec spec = TaskSpec.of("world-event-ai-generate", userId,
                "project:" + projectId + ":events", "event-generate:" + projectId);
        return R.ok(taskRuntime.submit(spec,
                task -> task.complete(timelineService.aiGenerateEvent(userId, projectId))).snapshot());
    }
}
