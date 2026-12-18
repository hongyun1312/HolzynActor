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

import java.util.concurrent.atomic.AtomicBoolean;

/** Closing a subscription removes only this listener; it never cancels the task. */
public final class TaskSubscription implements AutoCloseable {
    private final Runnable closeAction;
    private final AtomicBoolean closed = new AtomicBoolean();

    TaskSubscription(Runnable closeAction) {
        this.closeAction = closeAction == null ? () -> { } : closeAction;
    }

    public boolean isClosed() {
        return closed.get();
    }

    @Override
    public void close() {
        if (closed.compareAndSet(false, true)) {
            closeAction.run();
        }
    }
}
