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

package com.holzyn.actor.domain.assistant.api;

import com.holzyn.actor.domain.assistant.dto.AssistantChatRequestDTO;
import com.holzyn.actor.domain.assistant.service.AssistantChatService;
import com.holzyn.actor.domain.assistant.service.AssistantSessionService;
import com.holzyn.actor.shared.error.BizException;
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

import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Backend-owned one-turn assistant execution.
 *
 * A session has at most one active turn; duplicate submissions join that task. Stream subscribers
 * observe buffered events and disconnect without cancelling the turn; only task cancellation stops it.
 */
@RestController
@RequestMapping("/api/assistant/worlds/{projectId}/sessions/{sessionId}")
@RequiredArgsConstructor
public class AssistantRunController {

    private final AssistantSessionService sessionService;
    private final AssistantChatService chatService;
    private final TaskRuntime taskRuntime;
    private final IdentityPort identityPort;

    @PostMapping("/chat/runs")
    public R<TaskSnapshot> chat(@PathVariable Long projectId, @PathVariable Long sessionId,
                                @RequestBody(required = false) AssistantChatRequestDTO dto) {
        String question = dto == null ? null : dto.question();
        if (question == null || question.isBlank()) {
            throw new BizException(400, "问题不能为空");
        }
        String mode = dto.mode();
        sessionService.get(projectId, sessionId);
        Long userId = identityPort.currentUserId();
        TaskSpec spec = TaskSpec.of("assistant-chat", userId,
                "assistant-session:" + sessionId, "assistant-turn:" + sessionId);
        return R.ok(taskRuntime.submit(spec, task -> execute(task, projectId, sessionId, question, mode)).snapshot());
    }

    private void execute(TaskHandle task, Long projectId, Long sessionId, String question, String mode) {
        AtomicReference<String> failure = new AtomicReference<>();
        AtomicReference<Object> result = new AtomicReference<>();
        AssistantChatService.SseSink sink = new AssistantChatService.SseSink() {
            @Override
            public boolean send(String name, Object data) {
                if (task.isCancellationRequested()) {
                    return false;
                }
                if ("error".equals(name)) {
                    Object message = data instanceof Map<?, ?> map ? map.get("message") : null;
                    failure.compareAndSet(null, message == null ? "Assistant reply failed" : String.valueOf(message));
                    return !task.isCancellationRequested();
                }
                if ("done".equals(name)) {
                    result.set(data);
                }
                task.emit(name, data);
                return !task.isCancellationRequested();
            }

            @Override
            public boolean isCancelled() {
                return task.isCancellationRequested();
            }
        };
        try {
            chatService.chat(projectId, sessionId, question, mode, sink);
        } catch (RuntimeException error) {
            if (task.isCancellationRequested()) {
                return;
            }
            if (failure.get() == null) {
                failure.set(error.getMessage() == null ? "Assistant reply failed" : error.getMessage());
            }
        }
        if (task.isCancellationRequested()) {
            return;
        }
        if (failure.get() != null) {
            throw new IllegalStateException(failure.get());
        }
        Object payload = result.get();
        task.complete(payload == null ? Map.of("sessionId", sessionId) : payload);
    }
}
