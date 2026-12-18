package com.holzyn.actor.support.task;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TaskRuntimeTest {

    private final TaskRuntime runtime = new TaskRuntime(Executors.newVirtualThreadPerTaskExecutor());

    @Test
    void subscriberCloseDoesNotStopProducerAndLateSubscriberResumesAfterCursor() throws Exception {
        CountDownLatch release = new CountDownLatch(1);
        TaskHandle handle = runtime.submit(TaskSpec.of("demo", 7L, "project:1", "demo:1"), task -> {
            task.emit("progress", 1);
            release.await(5, TimeUnit.SECONDS);
            task.emit("progress", 2);
            task.complete("done");
        });
        List<TaskEvent> firstEvents = new CopyOnWriteArrayList<>();
        TaskSubscription first = runtime.subscribe(handle.taskId(), 0, new TaskListener() {
            @Override
            public void onEvent(TaskEvent event) {
                firstEvents.add(event);
            }

            @Override
            public void onTerminal(TaskSnapshot snapshot) {
            }
        });
        await(() -> !firstEvents.isEmpty());
        first.close();
        release.countDown();
        await(() -> runtime.snapshot(handle.taskId()).status() == TaskStatus.SUCCEEDED);
        assertEquals("done", runtime.snapshot(handle.taskId()).result());

        List<TaskEvent> replay = new CopyOnWriteArrayList<>();
        List<TaskSnapshot> terminal = new CopyOnWriteArrayList<>();
        runtime.subscribe(handle.taskId(), 1, new TaskListener() {
            @Override
            public void onEvent(TaskEvent event) {
                replay.add(event);
            }

            @Override
            public void onTerminal(TaskSnapshot snapshot) {
                terminal.add(snapshot);
            }
        });
        assertEquals(1, replay.size());
        assertEquals(2L, replay.get(0).sequence());
        assertEquals(1, terminal.size());
        assertEquals(TaskStatus.SUCCEEDED, terminal.get(0).status());
    }

    @Test
    void sameKeyJoinsActiveTaskAndTerminalTaskAllowsNewRun() throws Exception {
        CountDownLatch release = new CountDownLatch(1);
        AtomicInteger executions = new AtomicInteger();
        TaskSpec spec = TaskSpec.of("build", 7L, "project:1", "build:project:1");
        TaskHandle first = runtime.submit(spec, task -> {
            executions.incrementAndGet();
            release.await(5, TimeUnit.SECONDS);
        });
        TaskHandle joined = runtime.submit(spec, task -> executions.incrementAndGet());
        assertEquals(first.taskId(), joined.taskId());
        assertEquals(1, runtime.listActive(7L, "project:1", "build").size());
        assertEquals(0, runtime.listActive(8L, "project:1", "build").size());
        release.countDown();
        await(() -> runtime.snapshot(first.taskId()).status() == TaskStatus.SUCCEEDED);
        assertEquals(1, executions.get());

        TaskHandle next = runtime.submit(spec, task -> executions.incrementAndGet());
        assertTrue(next.taskId() != first.taskId());
        await(() -> runtime.snapshot(next.taskId()).status() == TaskStatus.SUCCEEDED);
        assertEquals(2, executions.get());
    }

    @Test
    void explicitCancellationIsCooperativeAndOnlyOwnerCallerDecides() throws Exception {
        CountDownLatch running = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        TaskHandle handle = runtime.submit(TaskSpec.of("turn", 7L, "conversation:2", "turn:2"), task -> {
            running.countDown();
            release.await(5, TimeUnit.SECONDS);
            task.throwIfCancelled();
            task.complete("should-not-save");
        });
        assertTrue(running.await(5, TimeUnit.SECONDS));
        assertTrue(runtime.cancel(handle.taskId()));
        assertEquals(TaskStatus.CANCELLING, runtime.snapshot(handle.taskId()).status());
        release.countDown();
        await(() -> runtime.snapshot(handle.taskId()).status() == TaskStatus.CANCELLED);
        assertFalse(runtime.cancel(handle.taskId()));
        assertTrue(runtime.listActive(7L, null, null).isEmpty());
    }

    @Test
    void failureAndMissingTaskAreReported() throws Exception {
        TaskHandle failed = runtime.submit(TaskSpec.of("fail", 7L, "scope", "fail:1"), task -> {
            throw new IllegalStateException("provider unavailable");
        });
        await(() -> runtime.snapshot(failed.taskId()).status() == TaskStatus.FAILED);
        assertEquals("provider unavailable", runtime.snapshot(failed.taskId()).message());
        assertThrows(java.util.NoSuchElementException.class, () -> runtime.snapshot(999_999L));
        Optional<TaskSnapshot> missing = runtime.find(999_999L);
        assertTrue(missing.isEmpty());
    }

    private static void await(java.util.function.BooleanSupplier condition) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("condition was not met in time");
            }
            Thread.sleep(10);
        }
    }
}
