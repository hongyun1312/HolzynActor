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

import java.util.Objects;

/**
 * Task ownership and deduplication identity.
 *
 * A non-null key coalesces concurrent submissions until the active task reaches a terminal state.
 * Scope describes the business resource for active-task lookup and never grants access by itself.
 */
public record TaskSpec(String kind, Long ownerId, String scope, String key) {
    public TaskSpec {
        if (kind == null || kind.isBlank()) {
            throw new IllegalArgumentException("Task kind is required");
        }
        Objects.requireNonNull(scope, "Task scope is required");
        if (scope.isBlank()) {
            throw new IllegalArgumentException("Task scope is required");
        }
    }

    public static TaskSpec of(String kind, Long ownerId, String scope, String key) {
        return new TaskSpec(kind, ownerId, scope, key);
    }
}
