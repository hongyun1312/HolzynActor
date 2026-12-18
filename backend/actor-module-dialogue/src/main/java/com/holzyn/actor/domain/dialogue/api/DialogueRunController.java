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

import com.holzyn.actor.domain.dialogue.dto.DialogueChatRequestDTO;
import com.holzyn.actor.domain.dialogue.service.DialogueChatService;
import com.holzyn.actor.domain.dialogue.service.DialogueGroupChatService;
import com.holzyn.actor.domain.dialogue.service.DialogueSessionService;
import com.holzyn.actor.shared.error.BizException;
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
import java.util.concurrent.atomic.AtomicReference;

/**
 * One user-initiated dialogue turn is owned by the backend task runtime.
 *
 * Socket writes no longer decide whether generation continues or persists. Only explicit cancellation
 * makes the sink return false, preserving the existing rule that a stopped reply is not stored.
 */
@RestController
@RequestMapping("/api/worlds/{projectId}/dialogue")
@RequiredArgsConstructor
public class DialogueRunController {

    private final DialogueSessionService sessionService;
    private final DialogueChatService chatService;
    private final DialogueGroupChatService groupChatService;
    private final TaskRuntime taskRuntime;
    private final IdentityPort identityPort;

    @PostMapping("/sessions/{sessionId}/chat/runs")
    public R<TaskSnapshot> chat(@PathVariable Long projectId, @PathVariable Long sessionId,
                                @RequestBody(required = false) DialogueChatRequestDTO dto) {
        String content = requireContent(dto);
        Long userId = identityPort.currentUserId();
        return R.ok(start(userId, projectId, sessionId, "dialogue-chat", (task, failure) -> chatService.chat(
                projectId, userId, sessionId, content, sink(task, failure))));
    }

    @PostMapping("/sessions/{sessionId}/regenerate/runs")
    public R<TaskSnapshot> regenerate(@PathVariable Long projectId, @PathVariable Long sessionId,
                                      @RequestBody(required = false) Map<String, Object> body) {
        Long messageId = body == null || body.get("messageId") == null
                ? null
                : Long.valueOf(String.valueOf(body.get("messageId")));
        Long userId = identityPort.currentUserId();
        return R.ok(start(userId, projectId, sessionId, "dialogue-regenerate", (task, failure) -> chatService.regenerate(
                projectId, userId, sessionId, messageId, sink(task, failure))));
    }

    @PostMapping("/sessions/{sessionId}/group/chat/runs")
    public R<TaskSnapshot> groupChat(@PathVariable Long projectId, @PathVariable Long sessionId,
                                     @RequestBody(required = false) DialogueChatRequestDTO dto) {
        String content = requireContent(dto);
        Long userId = identityPort.currentUserId();
        return R.ok(start(userId, projectId, sessionId, "dialogue-group-chat", (task, failure) -> groupChatService.groupChat(
                projectId, userId, sessionId, content, sink(task, failure))));
    }

    private TaskSnapshot start(Long userId, Long projectId, Long sessionId, String kind, Turn turn) {
        sessionService.get(projectId, sessionId);
        TaskSpec spec = TaskSpec.of(kind, userId, "dialogue-session:" + sessionId,
                "dialogue-turn:" + sessionId);
        return taskRuntime.submit(spec, task -> {
            AtomicReference<String> failure = new AtomicReference<>();
            try {
                turn.run(task, failure);
            } catch (RuntimeException error) {
                if (task.isCancellationRequested()) {
                    return;
                }
                failure.compareAndSet(null, error.getMessage() == null ? "对话处理失败" : error.getMessage());
            }
            if (task.isCancellationRequested()) {
                return;
            }
            if (failure.get() != null) {
                throw new IllegalStateException(failure.get());
            }
            task.complete(Map.of("sessionId", sessionId));
        }).snapshot();
    }

    private static DialogueChatService.SseSink sink(com.holzyn.actor.support.task.TaskHandle task,
                                                    AtomicReference<String> failure) {
        return (name, data) -> {
            if (task.isCancellationRequested()) {
                return false;
            }
            task.emit(name, data);
            if ("error".equals(name)) {
                Object message = data instanceof Map<?, ?> map ? map.get("message") : null;
                failure.set(message == null ? "对话处理失败" : String.valueOf(message));
            }
            return !task.isCancellationRequested();
        };
    }

    private static String requireContent(DialogueChatRequestDTO dto) {
        String content = dto == null ? null : dto.content();
        if (content == null || content.isBlank()) {
            throw new BizException(400, "发言不能为空");
        }
        return content;
    }

    @FunctionalInterface
    private interface Turn {
        void run(com.holzyn.actor.support.task.TaskHandle task, AtomicReference<String> failure);
    }
}
