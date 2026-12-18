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

import com.holzyn.actor.domain.world.service.WorldEvolutionMechanismService;
import com.holzyn.actor.shared.error.R;
import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.support.task.TaskHandle;
import com.holzyn.actor.support.task.TaskRuntime;
import com.holzyn.actor.support.task.TaskSnapshot;
import com.holzyn.actor.support.task.TaskSpec;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Backend-owned continuous evolution playback.
 *
 * Subscribers only observe buffered events; leaving a page never sets the stop flag. Explicit task
 * cancellation stops at the next cooperative beat boundary while the legacy stream remains separate.
 */
@RestController
@RequestMapping("/api/evolutions/{evolutionId}")
@RequiredArgsConstructor
public class EvolutionRunController {

    private final WorldEvolutionMechanismService evolutionService;
    private final TaskRuntime taskRuntime;
    private final IdentityPort identityPort;

    @PostMapping("/stream/runs")
    public R<TaskSnapshot> stream(@PathVariable Long evolutionId) {
        Long userId = identityPort.currentUserId();
        TaskSpec spec = TaskSpec.of("world-evolution-stream", userId,
                "evolution:" + evolutionId, "evolution-stream:" + evolutionId);
        return R.ok(taskRuntime.submit(spec, task -> execute(task, evolutionId, userId)).snapshot());
    }

    private void execute(TaskHandle task, Long evolutionId, Long userId) {
        AtomicReference<String> failure = new AtomicReference<>();
        AtomicReference<Object> finished = new AtomicReference<>();
        AtomicBoolean alive = new AtomicBoolean(true);
        task.onCancel(() -> alive.set(false));
        WorldEvolutionMechanismService.EventSink sink = (name, data) -> {
            if (task.isCancellationRequested()) {
                return false;
            }
            if ("error".equals(name)) {
                Object message = data instanceof Map<?, ?> map ? map.get("message") : null;
                failure.compareAndSet(null, message == null ? "Evolution playback failed" : String.valueOf(message));
                return !task.isCancellationRequested();
            }
            if ("finished".equals(name)) {
                finished.set(data);
            }
            task.emit(name, data);
            return !task.isCancellationRequested();
        };
        try {
            evolutionService.runStream(evolutionId, userId, sink, alive);
        } catch (RuntimeException error) {
            if (task.isCancellationRequested()) {
                return;
            }
            if (failure.get() == null) {
                failure.set(error.getMessage() == null ? "Evolution playback failed" : error.getMessage());
            }
        }
        if (task.isCancellationRequested()) {
            return;
        }
        if (failure.get() != null) {
            throw new IllegalStateException(failure.get());
        }
        Object payload = finished.get();
        task.complete(payload == null ? Map.of("evolutionId", evolutionId) : payload);
    }
}
