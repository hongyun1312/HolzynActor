package com.holzyn.actor.domain.project.service;

import com.holzyn.actor.domain.project.dto.WorldInitRunRequest;
import com.holzyn.actor.domain.project.model.WorldInitStep;
import com.holzyn.actor.domain.project.vo.WorldInitResultVO;
import com.holzyn.actor.domain.project.vo.WorldInitStatusVO;
import com.holzyn.actor.domain.project.vo.WorldInitStepVO;
import com.holzyn.actor.support.task.TaskHandle;
import com.holzyn.actor.support.task.TaskRuntime;
import com.holzyn.actor.support.task.TaskStatus;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class WorldInitRunServiceTest {

    private final TaskRuntime runtime = new TaskRuntime(Executors.newVirtualThreadPerTaskExecutor());

    @Test
    void continuesAllSelectedStepsWithoutAnySubscriber() throws Exception {
        WorldInitService initService = mock(WorldInitService.class);
        when(initService.status(1L)).thenReturn(pendingStatus());
        when(initService.runStep(anyLong(), eq(1L), anyString(), anyBoolean(), any(), any()))
                .thenAnswer(invocation -> new WorldInitResultVO(1L, 1, 1, 1, 1, 1, "day 1", 0));
        WorldInitRunService service = new WorldInitRunService(initService, runtime);
        TaskHandle handle = service.start(7L, 1L, new WorldInitRunRequest(null, null, null, 6, 6,
                true, true, false, false));
        await(() -> runtime.snapshot(handle.taskId()).status() == TaskStatus.SUCCEEDED);

        verify(initService, times(9)).runStep(anyLong(), eq(1L), anyString(), anyBoolean(), any(), any());
        verify(initService, never()).runStep(anyLong(), eq(1L), eq(WorldInitStep.MACRO.code()), anyBoolean(), any(), any());
        verify(initService, times(1)).skipStep(1L, WorldInitStep.MACRO.code());
        verify(initService, times(1)).skipStep(1L, WorldInitStep.KNOWLEDGE.code());
        assertEquals(WorldInitRunService.TASK_KIND, runtime.snapshot(handle.taskId()).kind());
    }

    @Test
    void cancellationWaitsForCurrentStepAndStartsNoLaterStep() throws Exception {
        WorldInitService initService = mock(WorldInitService.class);
        when(initService.status(1L)).thenReturn(pendingStatus());
        CountDownLatch inFirstStep = new CountDownLatch(1);
        CountDownLatch releaseFirstStep = new CountDownLatch(1);
        when(initService.runStep(anyLong(), eq(1L), anyString(), anyBoolean(), any(), any()))
                .thenAnswer(invocation -> {
                    String code = invocation.getArgument(2);
                    if (WorldInitStep.WORLDVIEW.code().equals(code)) {
                        inFirstStep.countDown();
                        releaseFirstStep.await(5, TimeUnit.SECONDS);
                    }
                    return new WorldInitResultVO(1L, 1, 0, 0, 0, 0, "day 1", 0);
                });
        WorldInitRunService service = new WorldInitRunService(initService, runtime);
        TaskHandle handle = service.start(7L, 1L, new WorldInitRunRequest(null, null, null, 6, 6,
                true, true, false, false));
        await(inFirstStep);
        runtime.cancel(handle.taskId());
        releaseFirstStep.countDown();
        await(() -> runtime.snapshot(handle.taskId()).status() == TaskStatus.CANCELLED);

        verify(initService, times(1)).runStep(anyLong(), eq(1L), anyString(), anyBoolean(), any(), any());
        verify(initService, never()).runStep(anyLong(), eq(1L), eq(WorldInitStep.LOCATIONS.code()), anyBoolean(), any(), any());
    }

    private static WorldInitStatusVO pendingStatus() {
        List<WorldInitStepVO> steps = Arrays.stream(WorldInitStep.values())
                .map(step -> new WorldInitStepVO(step.code(), step.label(), step.index(), step.required(),
                        step.desc(), WorldInitStepVO.STATUS_PENDING, false, 0, null, 0, (LocalDateTime) null))
                .toList();
        return new WorldInitStatusVO(1L, "world", false, false, false, 0, steps.size(), 0, 7,
                WorldInitStep.WORLDVIEW.code(), "pending", steps);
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

    private static void await(CountDownLatch latch) throws Exception {
        await(() -> latch.getCount() == 0);
    }
}
