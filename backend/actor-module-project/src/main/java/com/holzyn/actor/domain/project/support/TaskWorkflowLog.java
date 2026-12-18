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

package com.holzyn.actor.domain.project.support;

import com.holzyn.actor.domain.project.service.WorkflowLog;
import com.holzyn.actor.support.task.TaskHandle;
import com.holzyn.actor.support.sse.SseLifecycle;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;

/** Publishes workflow logs and progress into a task buffer instead of an HTTP emitter. */
public class TaskWorkflowLog implements WorkflowLog {

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm:ss");

    private final TaskHandle task;
    private final String tag;

    public TaskWorkflowLog(TaskHandle task, String tag) {
        this.task = task;
        this.tag = tag;
    }

    @Override
    public void info(String message) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("level", "info");
        data.put("message", message);
        data.put("time", LocalTime.now().format(TIME_FMT));
        data.put("tag", tag);
        task.emit(SseLifecycle.EVENT_LOG, data);
    }

    @Override
    public void stage(String name, int index, int total) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("name", name);
        data.put("index", index);
        data.put("total", total);
        task.emit(SseLifecycle.EVENT_STAGE, data);
    }

    @Override
    public void progress(String label, int current, int total) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("label", label);
        data.put("current", current);
        data.put("total", total);
        data.put("time", LocalTime.now().format(TIME_FMT));
        task.emit(SseLifecycle.EVENT_PROGRESS, data);
    }
}
