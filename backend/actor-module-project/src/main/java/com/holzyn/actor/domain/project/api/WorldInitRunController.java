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

import com.holzyn.actor.domain.project.dto.WorldInitRunRequest;
import com.holzyn.actor.domain.project.service.WorldInitRunService;
import com.holzyn.actor.shared.error.R;
import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.support.task.TaskSnapshot;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Starts backend-owned world initialization runs; progress is read from the shared task endpoints. */
@RestController
@RequestMapping("/api/worlds")
@RequiredArgsConstructor
public class WorldInitRunController {

    private final WorldInitRunService runService;
    private final IdentityPort identityPort;

    @PostMapping("/{projectId}/init/runs")
    public R<TaskSnapshot> start(@PathVariable Long projectId,
                                 @RequestBody(required = false) WorldInitRunRequest request) {
        Long userId = identityPort.currentUserId();
        return R.ok(runService.start(userId, projectId, request).snapshot());
    }
}
