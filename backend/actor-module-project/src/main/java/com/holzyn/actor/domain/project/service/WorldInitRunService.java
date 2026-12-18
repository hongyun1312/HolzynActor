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

package com.holzyn.actor.domain.project.service;

import com.holzyn.actor.domain.project.dto.WorldInitRunRequest;
import com.holzyn.actor.domain.project.model.WorldInitStep;
import com.holzyn.actor.domain.project.support.TaskWorkflowLog;
import com.holzyn.actor.domain.project.vo.WorldInitResultVO;
import com.holzyn.actor.domain.project.vo.WorldInitStatusVO;
import com.holzyn.actor.domain.project.vo.WorldInitStepVO;
import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.support.sse.SseLifecycle;
import com.holzyn.actor.support.task.TaskHandle;
import com.holzyn.actor.support.task.TaskRuntime;
import com.holzyn.actor.support.task.TaskSpec;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Owns the multi-step world initialization loop in the backend.
 *
 * Existing step services remain authoritative for ordering, validation, writes and completion status.
 * This service only decides which step is next, records progress on a task, and stops at a step boundary
 * when cancellation is requested. A duplicate start joins the active run for the same world.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class WorldInitRunService {

    public static final String TASK_KIND = "world-init-run";

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm:ss");

    private final WorldInitService initService;
    private final TaskRuntime taskRuntime;

    public static String scopeOf(Long projectId) {
        return "project:" + projectId + ":init";
    }

    public TaskHandle start(Long userId, Long projectId, WorldInitRunRequest input) {
        if (projectId == null) {
            throw new BizException(400, "缺少世界 ID");
        }
        WorldInitRunRequest request = input == null
                ? new WorldInitRunRequest(null, null, null, null, null, null, null, null, null)
                : input;
        WorldInitStep onlyStep = parseStep(request.onlyStep(), "单步执行");
        WorldInitStep fromStep = parseStep(request.fromStep(), "起始");
        initService.status(projectId);
        String scope = scopeOf(projectId);
        TaskSpec spec = TaskSpec.of(TASK_KIND, userId, scope, TASK_KIND + ":" + projectId);
        return taskRuntime.submit(spec, task -> runSteps(task, userId, projectId, request, fromStep, onlyStep));
    }

    private void runSteps(TaskHandle task, Long userId, Long projectId, WorldInitRunRequest request,
                          WorldInitStep fromStep, WorldInitStep onlyStep) {
        boolean rebuild = Boolean.TRUE.equals(request.rebuild());
        WorldInitService.InitRunOptions options = new WorldInitService.InitRunOptions(
                request.castCount() == null ? -1 : request.castCount(),
                request.npcCount() == null ? -1 : request.npcCount());
        TaskWorkflowLog logSink = new TaskWorkflowLog(task, "初始化向导");
        int startIndex = (onlyStep != null ? onlyStep : fromStep) == null
                ? 1
                : (onlyStep != null ? onlyStep : fromStep).index();
        List<WorldInitStep> selected = onlyStep != null
                ? List.of(onlyStep)
                : Arrays.stream(WorldInitStep.values()).filter(step -> step.index() >= startIndex).toList();
        WorldInitStatusVO finalStatus = initService.status(projectId);

        for (WorldInitStep step : selected) {
            if (task.isCancellationRequested()) {
                break;
            }
            if (onlyStep == null && !step.required() && !optionalEnabled(step, request)) {
                emitStep(task, step, "skipping", Map.of());
                try {
                    initService.skipStep(projectId, step.code());
                    emitStep(task, step, "skipped", Map.of("reason", "disabled"));
                    logLine(task, "info", "第 " + step.index() + " 步「" + step.label() + "」未启用，已跳过");
                } catch (RuntimeException error) {
                    logLine(task, "warn", "第 " + step.index() + " 步「" + step.label() + "」跳过未生效：" + message(error));
                }
                finalStatus = initService.status(projectId);
                continue;
            }
            WorldInitStepVO current = findStep(finalStatus, step.code());
            if (!rebuild && current != null && isSettled(current)) {
                emitStep(task, step, "skipped", Map.of("reason", "already-satisfied"));
                logLine(task, "info", "第 " + step.index() + " 步「" + step.label() + "」已完成，跳过");
                continue;
            }
            emitStep(task, step, "running", Map.of());
            try {
                WorldInitResultVO result = initService.runStep(userId, projectId, step.code(), rebuild, logSink, options);
                finalStatus = initService.status(projectId);
                WorldInitStepVO updated = findStep(finalStatus, step.code());
                Map<String, Object> detail = new LinkedHashMap<>();
                detail.put("itemCount", updated == null ? 0 : updated.itemCount());
                detail.put("result", result);
                emitStep(task, step, "done", detail);
            } catch (RuntimeException error) {
                if (task.isCancellationRequested()) {
                    // The AI result already paid for by the current step is kept; no later step starts.
                    finalStatus = initService.status(projectId);
                    break;
                }
                emitStep(task, step, "failed", Map.of("message", message(error)));
                logLine(task, "error", "第 " + step.index() + " 步「" + step.label() + "」失败：" + message(error));
                if (step.required()) {
                    throw error instanceof BizException business ? business : new BizException(500, message(error));
                }
                finalStatus = initService.status(projectId);
            }
        }
        task.complete(finalStatus);
    }

    private static void emitStep(TaskHandle task, WorldInitStep step, String state, Map<String, Object> extra) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("code", step.code());
        data.put("index", step.index());
        data.put("state", state);
        data.put("time", LocalTime.now().format(TIME_FMT));
        data.putAll(extra);
        task.emit("step", data);
    }

    private static void logLine(TaskHandle task, String level, String message) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("level", level);
        data.put("message", message);
        data.put("time", LocalTime.now().format(TIME_FMT));
        data.put("tag", "初始化向导");
        task.emit(SseLifecycle.EVENT_LOG, data);
    }

    private static WorldInitStep parseStep(String code, String label) {
        if (code == null || code.isBlank()) {
            return null;
        }
        return WorldInitStep.of(code.trim())
                .orElseThrow(() -> new BizException(400, "未知的" + label + "初始化步骤：" + code));
    }

    private static boolean optionalEnabled(WorldInitStep step, WorldInitRunRequest request) {
        return switch (step) {
            case FAMILY -> request.includeFamily() == null || request.includeFamily();
            case WORLD_MAP -> request.includeMap() == null || request.includeMap();
            case MACRO -> Boolean.TRUE.equals(request.includeMacro());
            case KNOWLEDGE -> Boolean.TRUE.equals(request.includeKnowledge());
            default -> true;
        };
    }

    private static WorldInitStepVO findStep(WorldInitStatusVO status, String code) {
        if (status == null || status.steps() == null) {
            return null;
        }
        for (WorldInitStepVO step : status.steps()) {
            if (code.equals(step.code())) {
                return step;
            }
        }
        return null;
    }

    private static boolean isSettled(WorldInitStepVO step) {
        return WorldInitStepVO.STATUS_DONE.equals(step.status())
                || WorldInitStepVO.STATUS_SKIPPED.equals(step.status());
    }

    private static String message(Throwable error) {
        String text = error == null ? null : error.getMessage();
        return text == null || text.isBlank() ? "执行失败" : text;
    }
}
