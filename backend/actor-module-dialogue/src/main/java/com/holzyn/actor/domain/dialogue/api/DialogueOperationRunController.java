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

import com.holzyn.actor.domain.dialogue.entity.ActorDialogueSession;
import com.holzyn.actor.domain.dialogue.service.DialogueConsolidationService;
import com.holzyn.actor.domain.dialogue.service.DialogueGreetingService;
import com.holzyn.actor.domain.dialogue.service.DialogueSessionService;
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

import java.util.List;
import java.util.Map;

/**
 * Task-backed AI operations for dialogue sessions; persisted outputs remain queryable after completion.
 */
@RestController
@RequestMapping("/api/worlds/{projectId}/dialogue/sessions/{sessionId}")
@RequiredArgsConstructor
public class DialogueOperationRunController {

    private final DialogueSessionService sessionService;
    private final DialogueGreetingService greetingService;
    private final DialogueConsolidationService consolidationService;
    private final ProjectPort projectPort;
    private final TaskRuntime taskRuntime;
    private final IdentityPort identityPort;

    @PostMapping("/greeting/runs")
    public R<TaskSnapshot> greeting(@PathVariable Long projectId, @PathVariable Long sessionId) {
        Long userId = requireProject(projectId);
        ActorDialogueSession session = sessionService.require(projectId, sessionId);
        TaskSpec spec = TaskSpec.of("dialogue-greeting", userId,
                "dialogue-session:" + sessionId, "dialogue-greeting:" + sessionId);
        return R.ok(taskRuntime.submit(spec, task -> {
            if ("group".equals(session.getType())) {
                List<Map<String, Object>> members = greetingService.generateGroup(projectId, userId, sessionId);
                if (members == null) {
                    throw new BizException(500, "开场白生成失败，请稍后重试或直接开始对话");
                }
                task.complete(Map.of("members", members));
                return;
            }
            String content = greetingService.generate(projectId, userId, sessionId);
            if (content == null) {
                throw new BizException(500, "开场白生成失败，请稍后重试或直接开始对话");
            }
            task.complete(Map.of("content", content));
        }).snapshot());
    }

    @PostMapping("/consolidate/preview/runs")
    public R<TaskSnapshot> consolidatePreview(@PathVariable Long projectId, @PathVariable Long sessionId) {
        Long userId = requireProject(projectId);
        TaskSpec spec = TaskSpec.of("dialogue-consolidation-preview", userId,
                "dialogue-session:" + sessionId, "dialogue-consolidation-preview:" + sessionId);
        return R.ok(taskRuntime.submit(spec,
                task -> task.complete(consolidationService.preview(projectId, userId, sessionId))).snapshot());
    }

    private Long requireProject(Long projectId) {
        Long userId = identityPort.currentUserId();
        if (!projectPort.existsForUser(projectId, userId)) {
            throw new BizException(404, "项目不存在或无权访问");
        }
        return userId;
    }
}
