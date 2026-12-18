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

import com.holzyn.actor.support.sse.SseLifecycle;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Delivers a task's sequenced events to an HTTP subscriber.
 *
 * The emitter is only a view: send failures close that subscription, while publishing and task execution
 * remain owned by {@link TaskRuntime}. Successful, failed and cancelled terminal states map to result, error
 * and cancelled events so existing workflow clients can keep their fold logic.
 */
@Component
public class TaskSseBridge {

    public static final String EVENT_CANCELLED = "cancelled";
    public static final String EVENT_RESULT = SseLifecycle.EVENT_RESULT;
    public static final String EVENT_ERROR = SseLifecycle.EVENT_ERROR;

    private final SseLifecycle sseLifecycle;

    public TaskSseBridge(SseLifecycle sseLifecycle) {
        this.sseLifecycle = sseLifecycle;
    }

    public SseEmitter subscribe(TaskRuntime runtime, long taskId, long afterSequence) {
        AtomicReference<TaskSubscription> subscription = new AtomicReference<>();
        SseEmitter emitter = sseLifecycle.create(0L, SseLifecycle.DEFAULT_HEARTBEAT_MS, () -> close(subscription));
        TaskListener listener = new TaskListener() {
            @Override
            public void onEvent(TaskEvent event) {
                if (!send(emitter, event.sequence(), event.name(), event.data() == null ? Map.of() : event.data())) {
                    throw new SubscriberGone();
                }
            }

            @Override
            public void onTerminal(TaskSnapshot snapshot) {
                try {
                    if (snapshot.status() == TaskStatus.SUCCEEDED) {
                        Object data = snapshot.result() == null ? snapshot : snapshot.result();
                        send(emitter, snapshot.lastSequence(), EVENT_RESULT, data);
                    } else if (snapshot.status() == TaskStatus.CANCELLED) {
                        send(emitter, snapshot.lastSequence(), EVENT_CANCELLED,
                                Map.of("taskId", snapshot.taskId(), "message", safeMessage(snapshot.message(), "Task cancelled")));
                    } else {
                        send(emitter, snapshot.lastSequence(), EVENT_ERROR,
                                Map.of("taskId", snapshot.taskId(), "message",
                                        safeMessage(snapshot.message(), "Task failed")));
                    }
                    try {
                        emitter.complete();
                    } catch (Exception ignored) {
                        // Already closed by the container.
                    }
                } finally {
                    close(subscription);
                }
            }
        };
        subscription.set(runtime.subscribe(taskId, afterSequence, listener));
        if (subscription.get().isClosed()) {
            close(subscription);
        }
        return emitter;
    }

    private boolean send(SseEmitter emitter, Long sequence, String name, Object data) {
        try {
            SseEmitter.SseEventBuilder event = SseEmitter.event().name(name).data(data);
            if (sequence != null) {
                event.id(Long.toString(sequence));
            }
            emitter.send(event);
            return true;
        } catch (Exception disconnected) {
            return false;
        }
    }

    private static void close(AtomicReference<TaskSubscription> holder) {
        TaskSubscription subscription = holder.getAndSet(null);
        if (subscription != null) {
            subscription.close();
        }
    }

    private static String safeMessage(String message, String fallback) {
        return message == null || message.isBlank() ? fallback : message;
    }

    private static final class SubscriberGone extends RuntimeException {
        SubscriberGone() {
            super(null, null, false, false);
        }
    }
}
