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
import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.shared.error.R;
import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.shared.port.dialogue.ConversationPort;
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
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Task-owned player turns for single and group conversations.
 *
 * A conversation accepts one active turn at a time; duplicate submissions join that task. Subscribers
 * can reconnect from the task event buffer, while only explicit task cancellation stops generation.
 */
@RestController
@RequestMapping("/api/conversations/{conversationId}")
@RequiredArgsConstructor
public class ConversationRunController {

    private final RoleplayService roleplayService;
    private final ConversationPort conversationPort;
    private final TaskRuntime taskRuntime;
    private final IdentityPort identityPort;

    @PostMapping("/runs")
    public R<TaskSnapshot> run(@PathVariable Long conversationId, @RequestBody(required = false) Map<String, Object> body) {
        Long userId = identityPort.currentUserId();
        if (conversationPort.conversationOfOwned(conversationId, userId) == null) {
            throw new BizException(404, "会话不存在或无权访问");
        }
        Long forceCharacterId = body == null || body.get("forceCharacterId") == null
                ? null : Long.valueOf(String.valueOf(body.get("forceCharacterId")));
        TaskSpec spec = TaskSpec.of("conversation-turn", userId,
                "conversation:" + conversationId, "conversation-turn:" + conversationId);
        return R.ok(taskRuntime.submit(spec,
                task -> execute(task, conversationId, forceCharacterId, userId)).snapshot());
    }

    private void execute(TaskHandle task, Long conversationId, Long forceCharacterId, Long userId) {
        AtomicReference<String> failure = new AtomicReference<>();
        AtomicReference<Object> result = new AtomicReference<>();
        AtomicBoolean alive = new AtomicBoolean(true);
        task.onCancel(() -> alive.set(false));
        RoleplayService.EventSink sink = (name, data) -> {
            if (task.isCancellationRequested()) {
                return false;
            }
            if ("error".equals(name)) {
                Object message = data == null ? null : data.get("message");
                failure.compareAndSet(null, message == null ? "Conversation reply failed" : String.valueOf(message));
                return !task.isCancellationRequested();
            }
            if ("done".equals(name)) {
                result.set(data);
            }
            task.emit(name, data);
            return !task.isCancellationRequested();
        };
        try {
            roleplayService.runPlayerTurn(sink, conversationId, forceCharacterId, userId, alive);
        } catch (RuntimeException error) {
            if (task.isCancellationRequested()) {
                return;
            }
            if (failure.get() == null) {
                failure.set(error.getMessage() == null ? "Conversation reply failed" : error.getMessage());
            }
        }
        if (task.isCancellationRequested()) {
            return;
        }
        if (failure.get() != null) {
            throw new IllegalStateException(failure.get());
        }
        Object payload = result.get();
        task.complete(payload == null ? Map.of("conversationId", conversationId) : payload);
    }
}
