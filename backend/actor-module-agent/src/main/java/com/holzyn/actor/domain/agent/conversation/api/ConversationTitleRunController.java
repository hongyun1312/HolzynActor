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

package com.holzyn.actor.domain.agent.conversation.api;

import com.holzyn.actor.domain.agent.roleplay.service.RoleplayService;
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
 * Task-backed AI title generation for a conversation.
 */
@RestController
@RequestMapping("/api/worlds/{projectId}/conversations")
@RequiredArgsConstructor
public class ConversationTitleRunController {

    private final RoleplayService roleplayService;
    private final TaskRuntime taskRuntime;
    private final IdentityPort identityPort;

    @PostMapping("/generate-title/runs")
    public R<TaskSnapshot> generateTitle(@PathVariable Long projectId,
                                         @RequestBody(required = false) ConversationController.ConversationTitleDTO dto) {
        Long userId = identityPort.currentUserId();
        ConversationController.ConversationTitleDTO req =
                dto == null ? new ConversationController.ConversationTitleDTO(null, null, null) : dto;
        TaskSpec spec = TaskSpec.of("conversation-title", userId,
                "conversation-title:" + projectId, "conversation-title:" + projectId + ":" + userId);
        return R.ok(taskRuntime.submit(spec, task -> {
            String title = roleplayService.generateTitle(projectId, req.characterId(),
                    req.location(), req.gameTimeText());
            task.complete(Map.of("title", title));
        }).snapshot());
    }
}
