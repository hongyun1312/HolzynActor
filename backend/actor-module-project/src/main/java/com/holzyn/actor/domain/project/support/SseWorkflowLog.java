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
import com.holzyn.actor.support.sse.SseLifecycle;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The one implementation of the workflow SSE event contract.
 *
 * Four event shapes reach the console: `log={level,message,time}`, `stage={name,index,total}`,
 * `progress={label,current,total,time}` and `error={message}`. The browser parses them once, so
 * they must be produced once: two hand-written copies (project init and world workflow) were
 * already close to drifting, and a field rename on one side would silently strip progress from
 * the other flow.
 *
 * Every send is best effort. A closed emitter means the user navigated away; it must not abort
 * the workflow that is still doing real work.
 */
@Slf4j
public class SseWorkflowLog implements WorkflowLog {

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm:ss");

    private final SseLifecycle sseLifecycle;

    private final ObjectMapper objectMapper;

    private final SseEmitter emitter;

    /** Log prefix, so a failure names the flow that lost its stream. */
    private final String tag;

    public SseWorkflowLog(SseLifecycle sseLifecycle, ObjectMapper objectMapper, SseEmitter emitter, String tag) {
        this.sseLifecycle = sseLifecycle;
        this.objectMapper = objectMapper;
        this.emitter = emitter;
        this.tag = tag;
    }

    @Override
    public void info(String message) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("level", "info");
        data.put("message", message);
        data.put("time", LocalTime.now().format(TIME_FMT));
        send(SseLifecycle.EVENT_LOG, data, "log");
    }

    @Override
    public void stage(String name, int index, int total) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("name", name);
        data.put("index", index);
        data.put("total", total);
        send(SseLifecycle.EVENT_STAGE, data, "stage");
    }

    @Override
    public void progress(String label, int current, int total) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("label", label);
        data.put("current", current);
        data.put("total", total);
        data.put("time", LocalTime.now().format(TIME_FMT));
        send(SseLifecycle.EVENT_PROGRESS, data, "progress");
    }

    /**
     * Push a terminal error event and close the stream.
     *
     * @param message player-facing message; it is the only field the console renders
     */
    public void completeWithError(String message) {
        completeWithError(sseLifecycle, objectMapper, emitter, tag, message);
    }

    /**
     * Push a terminal error event and close the stream, for call sites that fail before a
     * workflow log exists (bad request, unreadable file).
     *
     * @param sseLifecycle lifecycle that owns the emitter
     *
     * @param objectMapper mapper used to serialise the payload
     *
     * @param emitter stream to close
     *
     * @param tag log prefix naming the flow
     *
     * @param message player-facing message
     */
    public static void completeWithError(SseLifecycle sseLifecycle, ObjectMapper objectMapper,
                                         SseEmitter emitter, String tag, String message) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("message", message);
        try {
            sseLifecycle.sendJson(emitter, SseLifecycle.EVENT_ERROR, objectMapper.writeValueAsString(data));
        } catch (Exception e) {
            log.warn("[{} SSE] error 推送失败: {}", tag, e.getMessage());
        }
        try {
            emitter.complete();
        } catch (Exception ignored) {
            // Already completed or disconnected.
        }
    }

    private void send(String event, Map<String, Object> data, String what) {
        try {
            sseLifecycle.sendJson(emitter, event, objectMapper.writeValueAsString(data));
        } catch (Exception e) {
            log.warn("[{} SSE] {} 推送失败: {}", tag, what, e.getMessage());
        }
    }
}
