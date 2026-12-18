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

package com.holzyn.actor.domain.dialogue.api;

import com.holzyn.actor.domain.dialogue.service.ReplySuggestionService;
import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.shared.error.R;
import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.shared.port.project.ProjectPort;
import com.holzyn.actor.support.task.TaskRuntime;
import com.holzyn.actor.support.task.TaskSnapshot;
import com.holzyn.actor.support.task.TaskSpec;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Task-backed reply suggestion generation; completed batches remain readable through existing GET routes.
 */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class ReplySuggestionRunController {

    private final ReplySuggestionService suggestionService;
    private final ProjectPort projectPort;
    private final TaskRuntime taskRuntime;
    private final IdentityPort identityPort;

    @PostMapping("/worlds/{projectId}/dialogue/sessions/{sessionId}/suggestions/runs")
    public R<TaskSnapshot> dialogue(@PathVariable Long projectId, @PathVariable Long sessionId) {
        Long userId = identityPort.currentUserId();
        if (!projectPort.existsForUser(projectId, userId)) {
            throw new BizException(404, "项目不存在或无权访问");
        }
        TaskSpec spec = TaskSpec.of("dialogue-suggestions", userId,
                "dialogue-session:" + sessionId, "dialogue-suggestions:" + sessionId);
        return R.ok(taskRuntime.submit(spec,
                task -> task.complete(suggestionService.suggestForDialogue(projectId, userId, sessionId))).snapshot());
    }

    @PostMapping("/conversations/{id}/suggestions/runs")
    public R<TaskSnapshot> conversation(@PathVariable Long id) {
        Long userId = identityPort.currentUserId();
        TaskSpec spec = TaskSpec.of("conversation-suggestions", userId,
                "conversation:" + id, "conversation-suggestions:" + id);
        return R.ok(taskRuntime.submit(spec,
                task -> task.complete(suggestionService.suggestForConversation(userId, id))).snapshot());
    }
}
