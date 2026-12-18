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

package com.holzyn.actor.domain.project.api;

import com.holzyn.actor.domain.project.dto.WorldMetaDraftDTO;
import com.holzyn.actor.domain.project.service.WorldMetaSuggestService;
import com.holzyn.actor.shared.error.R;
import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.support.task.TaskHandle;
import com.holzyn.actor.support.task.TaskRuntime;
import com.holzyn.actor.support.task.TaskSnapshot;
import com.holzyn.actor.support.task.TaskSpec;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Task-backed world naming suggestions.
 *
 * Each submission returns a task snapshot whose terminal result holds the suggested name and summary.
 */
@RestController
@RequestMapping("/api/worlds")
@RequiredArgsConstructor
public class WorldMetaRunController {

    private final WorldMetaSuggestService metaSuggestService;
    private final TaskRuntime taskRuntime;
    private final IdentityPort identityPort;

    @PostMapping("/{id}/meta-suggest/runs")
    public R<TaskSnapshot> suggest(@PathVariable Long id) {
        Long userId = identityPort.currentUserId();
        TaskSpec spec = TaskSpec.of("world-meta-suggest", userId,
                "world-meta:" + id, "world-meta-suggest:" + id + ":" + userId);
        return R.ok(taskRuntime.submit(spec,
                task -> task.complete(metaSuggestService.suggest(userId, id))).snapshot());
    }

    @PostMapping("/meta-suggest/runs")
    public R<TaskSnapshot> suggestFromDraft(@RequestBody(required = false) WorldMetaDraftDTO body) {
        Long userId = identityPort.currentUserId();
        TaskSpec spec = TaskSpec.of("world-meta-suggest-draft", userId, "world-meta:draft", null);
        return R.ok(taskRuntime.submit(spec,
                task -> task.complete(metaSuggestService.suggestFromDraft(userId, null, body))).snapshot());
    }
}
