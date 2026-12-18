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

package com.holzyn.actor.support.task;

import java.util.concurrent.CancellationException;

/** Caller-facing handle used to publish progress and read cooperative cancellation. */
public final class TaskHandle {
    private final TaskRuntime runtime;
    private final long taskId;

    TaskHandle(TaskRuntime runtime, long taskId) {
        this.runtime = runtime;
        this.taskId = taskId;
    }

    public long taskId() {
        return taskId;
    }

    public TaskSnapshot snapshot() {
        return runtime.snapshot(taskId);
    }

    public void emit(String name, Object data) {
        runtime.emit(taskId, name, data);
    }

    /** Marks success explicitly; a work function may instead return and let the runtime finish it. */
    public void complete(Object result) {
        runtime.complete(taskId, result);
    }

    public boolean isCancellationRequested() {
        return runtime.isCancellationRequested(taskId);
    }

    /** Registers a cooperative cancellation callback; runs immediately when cancellation already won. */
    public void onCancel(Runnable listener) {
        runtime.onCancel(taskId, listener);
    }

    public void throwIfCancelled() {
        if (isCancellationRequested()) {
            throw new CancellationException("Task cancellation requested");
        }
    }
}
