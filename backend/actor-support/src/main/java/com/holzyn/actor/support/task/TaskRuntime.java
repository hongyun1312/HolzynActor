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

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * In-process owner of user tasks.
 *
 * Tasks, their buffered events and terminal results live independently of HTTP emitters. A disconnected
 * subscriber is removed after its bounded queue fills; the producer keeps running. Explicit cancellation is
 * cooperative and only the task owner's request can set the flag. Process restart does not recover tasks.
 */
@Component
public class TaskRuntime {

    @FunctionalInterface
    public interface TaskWork {
        void run(TaskHandle handle) throws Exception;
    }

    private static final int EVENT_BUFFER_LIMIT = 1000;
    private static final int SUBSCRIBER_QUEUE_LIMIT = 1024;
    private static final int TERMINAL_TASK_LIMIT = 1000;

    private final Executor executor;
    private final AtomicLong ids = new AtomicLong();
    private final ConcurrentHashMap<Long, TaskRecord> tasks = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Long> activeKeys = new ConcurrentHashMap<>();

    @Autowired
    public TaskRuntime() {
        this(Executors.newVirtualThreadPerTaskExecutor());
    }

    public TaskRuntime(Executor executor) {
        this.executor = Objects.requireNonNull(executor, "executor");
    }

    public TaskHandle submit(TaskSpec spec, TaskWork work) {
        return submit(spec, executor, work);
    }

    public TaskHandle submit(TaskSpec spec, Executor target, TaskWork work) {
        Objects.requireNonNull(spec, "spec");
        Objects.requireNonNull(target, "target");
        Objects.requireNonNull(work, "work");
        pruneTerminalTasks();
        TaskRecord task;
        synchronized (activeKeys) {
            if (spec.key() != null) {
                Long existingId = activeKeys.get(spec.key());
                TaskRecord existing = existingId == null ? null : tasks.get(existingId);
                if (existing != null && !existing.isTerminal()) {
                    return new TaskHandle(this, existing.id);
                }
                if (existingId != null) {
                    activeKeys.remove(spec.key(), existingId);
                }
            }
            long id = ids.incrementAndGet();
            task = new TaskRecord(id, spec);
            tasks.put(id, task);
            if (spec.key() != null) {
                activeKeys.put(spec.key(), id);
            }
        }
        TaskHandle handle = new TaskHandle(this, task.id);
        try {
            target.execute(() -> runWork(task, handle, work));
        } catch (RuntimeException rejected) {
            finish(task, TaskStatus.FAILED, null, message(rejected, "Task could not be scheduled"));
        }
        return handle;
    }

    private void runWork(TaskRecord task, TaskHandle handle, TaskWork work) {
        synchronized (task.lock) {
            if (task.status.terminal()) {
                return;
            }
            task.status = TaskStatus.RUNNING;
            task.updatedAt = System.currentTimeMillis();
        }
        try {
            work.run(handle);
            synchronized (task.lock) {
                if (task.status.terminal()) {
                    return;
                }
            }
            if (task.cancelRequested) {
                finish(task, TaskStatus.CANCELLED, null, "Task cancelled");
            } else {
                finish(task, TaskStatus.SUCCEEDED, null, null);
            }
        } catch (CancellationException cancelled) {
            finish(task, TaskStatus.CANCELLED, null, "Task cancelled");
        } catch (Throwable error) {
            finish(task, TaskStatus.FAILED, null, message(error, "Task failed"));
        }
    }

    public TaskSnapshot snapshot(long taskId) {
        TaskRecord task = requireTask(taskId);
        synchronized (task.lock) {
            return task.snapshot();
        }
    }

    public Optional<TaskSnapshot> find(long taskId) {
        TaskRecord task = tasks.get(taskId);
        if (task == null) {
            return Optional.empty();
        }
        synchronized (task.lock) {
            return Optional.of(task.snapshot());
        }
    }

    public List<TaskSnapshot> listActive(Long ownerId, String scope, String kind) {
        List<TaskSnapshot> out = new ArrayList<>();
        for (TaskRecord task : tasks.values()) {
            synchronized (task.lock) {
                if (task.status.terminal()) {
                    continue;
                }
                if (!Objects.equals(task.spec.ownerId(), ownerId)) {
                    continue;
                }
                if (scope != null && !scope.equals(task.spec.scope())) {
                    continue;
                }
                if (kind != null && !kind.equals(task.spec.kind())) {
                    continue;
                }
                out.add(task.snapshot());
            }
        }
        out.sort(Comparator.comparingLong(TaskSnapshot::createdAt).reversed());
        return out;
    }

    public Optional<TaskSnapshot> findActive(Long ownerId, String scope, String kind) {
        List<TaskSnapshot> active = listActive(ownerId, scope, kind);
        return active.isEmpty() ? Optional.empty() : Optional.of(active.get(0));
    }

    public void emit(long taskId, String name, Object data) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Event name is required");
        }
        TaskRecord task = requireTask(taskId);
        TaskEvent event;
        List<Subscriber> listeners;
        synchronized (task.lock) {
            if (task.status.terminal()) {
                return;
            }
            event = new TaskEvent(taskId, ++task.lastSequence, name, data, System.currentTimeMillis());
            task.events.addLast(event);
            while (task.events.size() > EVENT_BUFFER_LIMIT) {
                task.events.removeFirst();
            }
            task.updatedAt = event.createdAt();
            listeners = List.copyOf(task.subscribers);
        }
        SubscriberSignal signal = new SubscriberSignal(event, null);
        for (Subscriber listener : listeners) {
            listener.offer(signal);
        }
    }

    public void complete(long taskId, Object result) {
        TaskRecord task = requireTask(taskId);
        if (task.isTerminal()) {
            return;
        }
        if (task.cancelRequested) {
            finish(task, TaskStatus.CANCELLED, result, "Task cancelled");
        } else {
            finish(task, TaskStatus.SUCCEEDED, result, null);
        }
    }

    public boolean cancel(long taskId) {
        TaskRecord task = requireTask(taskId);
        List<Runnable> listeners;
        synchronized (task.lock) {
            if (task.status.terminal()) {
                return false;
            }
            if (task.cancelRequested) {
                return true;
            }
            task.cancelRequested = true;
            task.status = TaskStatus.CANCELLING;
            task.updatedAt = System.currentTimeMillis();
            listeners = List.copyOf(task.cancellationListeners);
            task.cancellationListeners.clear();
        }
        for (Runnable listener : listeners) {
            try {
                listener.run();
            } catch (RuntimeException ignored) {
                // A cancellation observer cannot veto or break the transition.
            }
        }
        return true;
    }

    public void onCancel(long taskId, Runnable listener) {
        Objects.requireNonNull(listener, "listener");
        TaskRecord task = requireTask(taskId);
        boolean immediate;
        synchronized (task.lock) {
            if (task.cancelRequested) {
                immediate = true;
            } else if (task.status.terminal()) {
                immediate = false;
            } else {
                task.cancellationListeners.add(listener);
                immediate = false;
            }
        }
        if (immediate) {
            try {
                listener.run();
            } catch (RuntimeException ignored) {
                // A cancellation observer cannot veto or break the transition.
            }
        }
    }

    public boolean isCancellationRequested(long taskId) {
        return requireTask(taskId).cancelRequested;
    }

    public TaskSubscription subscribe(long taskId, long afterSequence, TaskListener listener) {
        Objects.requireNonNull(listener, "listener");
        if (afterSequence < 0) {
            throw new IllegalArgumentException("Sequence must not be negative");
        }
        TaskRecord task = requireTask(taskId);
        TaskSnapshot terminal;
        List<TaskEvent> replay;
        Subscriber subscriber = null;
        synchronized (task.lock) {
            replay = task.events.stream()
                    .filter(event -> event.sequence() > afterSequence)
                    .toList();
            if (task.status.terminal()) {
                terminal = task.snapshot();
            } else {
                terminal = null;
                subscriber = new Subscriber(listener, this, task);
                for (TaskEvent event : replay) {
                    subscriber.offer(new SubscriberSignal(event, null));
                }
                subscriber.start();
                task.subscribers.add(subscriber);
            }
        }
        if (terminal != null) {
            try {
                for (TaskEvent event : replay) {
                    listener.onEvent(event);
                }
                listener.onTerminal(terminal);
            } catch (RuntimeException ignored) {
                // A failed delivery cannot change a terminal task.
            }
            return new TaskSubscription(null);
        }
        TaskSubscription subscription = subscriber.subscription;
        if (subscriber.isClosed()) {
            subscription.close();
        }
        return subscription;
    }

    private void finish(TaskRecord task, TaskStatus status, Object result, String message) {
        List<Subscriber> listeners;
        TaskSnapshot snapshot;
        synchronized (task.lock) {
            if (task.status.terminal()) {
                return;
            }
            if (status == TaskStatus.SUCCEEDED && task.cancelRequested) {
                status = TaskStatus.CANCELLED;
                message = "Task cancelled";
            }
            task.status = status;
            task.result = result;
            task.message = message;
            task.updatedAt = System.currentTimeMillis();
            listeners = List.copyOf(task.subscribers);
            task.subscribers.clear();
            task.cancellationListeners.clear();
            snapshot = task.snapshot();
        }
        releaseKey(task);
        SubscriberSignal signal = new SubscriberSignal(null, snapshot);
        for (Subscriber listener : listeners) {
            listener.offer(signal);
        }
    }

    private void releaseKey(TaskRecord task) {
        String key = task.spec.key();
        if (key != null) {
            activeKeys.remove(key, task.id);
        }
    }

    private TaskRecord requireTask(long taskId) {
        TaskRecord task = tasks.get(taskId);
        if (task == null) {
            throw new java.util.NoSuchElementException("Task not found: " + taskId);
        }
        return task;
    }

    private void pruneTerminalTasks() {
        if (tasks.size() <= TERMINAL_TASK_LIMIT + 512) {
            return;
        }
        List<TaskRecord> terminal = tasks.values().stream()
                .filter(TaskRecord::isTerminal)
                .sorted(Comparator.comparingLong(task -> task.updatedAt))
                .toList();
        int removeCount = terminal.size() - (TERMINAL_TASK_LIMIT - 1) / 2;
        for (int i = 0; i < removeCount; i++) {
            tasks.remove(terminal.get(i).id);
        }
    }

    private static String message(Throwable error, String fallback) {
        String text = error == null ? null : error.getMessage();
        return text == null || text.isBlank() ? fallback : text;
    }

    private static final class TaskRecord {
        final long id;
        final TaskSpec spec;
        final long createdAt;
        final Object lock = new Object();
        final Deque<TaskEvent> events = new ArrayDeque<>();
        final CopyOnWriteArrayList<Subscriber> subscribers = new CopyOnWriteArrayList<>();
        final CopyOnWriteArrayList<Runnable> cancellationListeners = new CopyOnWriteArrayList<>();
        volatile TaskStatus status = TaskStatus.QUEUED;
        volatile long updatedAt;
        volatile long lastSequence;
        volatile boolean cancelRequested;
        volatile Object result;
        volatile String message;
        TaskRecord(long id, TaskSpec spec) {
            this.id = id;
            this.spec = spec;
            this.createdAt = System.currentTimeMillis();
            this.updatedAt = createdAt;
        }

        boolean isTerminal() {
            return status.terminal();
        }

        TaskSnapshot snapshot() {
            return new TaskSnapshot(id, spec.kind(), spec.ownerId(), spec.scope(), spec.key(), status,
                    createdAt, updatedAt, lastSequence, result, message);
        }
    }

    private record SubscriberSignal(TaskEvent event, TaskSnapshot terminal) {
    }

    private static final class Subscriber {
        private final TaskListener listener;
        private final TaskRuntime runtime;
        private final TaskRecord task;
        private final BlockingQueue<SubscriberSignal> queue = new LinkedBlockingQueue<>(SUBSCRIBER_QUEUE_LIMIT);
        private final AtomicBoolean closed = new AtomicBoolean();
        private final TaskSubscription subscription;
        private Thread worker;

        Subscriber(TaskListener listener, TaskRuntime runtime, TaskRecord task) {
            this.listener = listener;
            this.runtime = runtime;
            this.task = task;
            this.subscription = new TaskSubscription(this::close);
        }

        void start() {
            worker = Thread.ofVirtual().name("task-" + task.id + "-subscriber").unstarted(this::pump);
            worker.start();
        }

        boolean isClosed() {
            return closed.get();
        }

        void offer(SubscriberSignal signal) {
            if (closed.get()) {
                return;
            }
            if (!queue.offer(signal)) {
                close();
            }
        }

        private void pump() {
            try {
                while (!closed.get()) {
                    SubscriberSignal signal = queue.take();
                    if (signal.event() != null) {
                        listener.onEvent(signal.event());
                    } else if (signal.terminal() != null) {
                        try {
                            listener.onTerminal(signal.terminal());
                        } finally {
                            subscription.close();
                        }
                        return;
                    }
                }
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            } catch (RuntimeException failed) {
                subscription.close();
            }
        }

        private void close() {
            if (closed.compareAndSet(false, true)) {
                runtime.removeSubscriber(task, this);
                if (worker != null) {
                    worker.interrupt();
                }
            }
        }
    }

    private void removeSubscriber(TaskRecord task, Subscriber subscriber) {
        task.subscribers.remove(subscriber);
    }
}
