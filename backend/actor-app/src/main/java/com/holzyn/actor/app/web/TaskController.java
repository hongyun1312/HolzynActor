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

package com.holzyn.actor.app.web;

import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.shared.error.R;
import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.support.task.TaskRuntime;
import com.holzyn.actor.support.task.TaskSnapshot;
import com.holzyn.actor.support.task.TaskSseBridge;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;
import java.util.Objects;

/** Shared read, attach and cancel endpoints for in-process user tasks. */
@RestController
@RequestMapping("/api/tasks")
@RequiredArgsConstructor
public class TaskController {

    private final TaskRuntime taskRuntime;
    private final TaskSseBridge taskSseBridge;
    private final IdentityPort identityPort;

    @GetMapping
    public R<List<TaskSnapshot>> active(@RequestParam(required = false) String scope,
                                        @RequestParam(required = false) String kind) {
        Long ownerId = identityPort.currentUserId();
        return R.ok(taskRuntime.listActive(ownerId, scope, kind));
    }

    @GetMapping("/{taskId}")
    public R<TaskSnapshot> task(@PathVariable Long taskId) {
        return R.ok(requireOwned(taskId));
    }

    @GetMapping(value = "/{taskId}/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(@PathVariable Long taskId,
                             @RequestParam(required = false) Long after,
                             @RequestHeader(value = "Last-Event-ID", required = false) String lastEventId) {
        requireOwned(taskId);
        long cursor = lastEventId != null && !lastEventId.isBlank()
                ? parseCursor(lastEventId)
                : after != null ? after : 0L;
        return taskSseBridge.subscribe(taskRuntime, taskId, Math.max(0L, cursor));
    }

    @PostMapping("/{taskId}/cancel")
    public R<TaskSnapshot> cancel(@PathVariable Long taskId) {
        requireOwned(taskId);
        taskRuntime.cancel(taskId);
        return R.ok(taskRuntime.snapshot(taskId));
    }

    private TaskSnapshot requireOwned(Long taskId) {
        TaskSnapshot snapshot = taskRuntime.find(taskId)
                .orElseThrow(() -> new BizException(404, "任务不存在或已过期"));
        Long ownerId = identityPort.currentUserId();
        if (ownerId == null || !Objects.equals(ownerId, snapshot.ownerId())) {
            throw new BizException(403, "无权访问该任务");
        }
        return snapshot;
    }

    private static long parseCursor(String lastEventId) {
        if (lastEventId == null || lastEventId.isBlank()) {
            return 0L;
        }
        try {
            return Long.parseLong(lastEventId.trim());
        } catch (NumberFormatException ignored) {
            return 0L;
        }
    }
}
