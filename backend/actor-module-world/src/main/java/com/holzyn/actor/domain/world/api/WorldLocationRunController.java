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

import com.holzyn.actor.domain.world.dto.WorldLocationDTO;
import com.holzyn.actor.domain.world.service.WorldLocationService;
import com.holzyn.actor.shared.error.R;
import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.support.task.TaskRuntime;
import com.holzyn.actor.support.task.TaskSnapshot;
import com.holzyn.actor.support.task.TaskSpec;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/** Extracts structured world locations as a backend-owned task with per-place progress events. */
@RestController
@RequestMapping("/api/worlds")
@RequiredArgsConstructor
public class WorldLocationRunController {

    public static final String TASK_KIND = "world-location-extract";

    private final WorldLocationService worldLocationService;
    private final IdentityPort identityPort;
    private final TaskRuntime taskRuntime;

    @PostMapping("/{projectId}/world-locations/extract/runs")
    public R<TaskSnapshot> start(@PathVariable Long projectId) {
        Long userId = identityPort.currentUserId();
        String scope = "project:" + projectId + ":world-locations";
        TaskSpec spec = TaskSpec.of(TASK_KIND, userId, scope, TASK_KIND + ":" + projectId);
        return R.ok(taskRuntime.submit(spec, task -> {
            worldLocationService.extractAndMergeStream(userId, projectId, new WorldLocationService.LocationProgress() {
                @Override
                public void onStart() {
                    task.emit("start", Map.of("message", "AI 提取开始"));
                }

                @Override
                public void onLocation(WorldLocationDTO dto) {
                    Map<String, Object> data = new LinkedHashMap<>();
                    data.put("name", nvl(dto.getName()));
                    data.put("type", nvl(dto.getType()));
                    data.put("intro", nvl(dto.getIntro()));
                    data.put("importance", dto.getImportance() == null ? 3 : dto.getImportance());
                    task.emit("location", data);
                }

                @Override
                public void onDone(int added, int extracted) {
                    task.complete(Map.of("added", added, "total", extracted));
                }
            });
        }).snapshot());
    }

    private static String nvl(String value) {
        return value == null ? "" : value;
    }
}
