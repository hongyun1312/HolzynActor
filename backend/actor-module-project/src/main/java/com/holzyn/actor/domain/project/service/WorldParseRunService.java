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

import com.holzyn.actor.domain.project.support.TaskWorkflowLog;
import com.holzyn.actor.domain.project.vo.WorldParseResultVO;
import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.support.task.TaskHandle;
import com.holzyn.actor.support.task.TaskRuntime;
import com.holzyn.actor.support.task.TaskSpec;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * Owns uploaded document parsing after the multipart request has returned.
 *
 * Uploaded bytes are copied into task-owned strings before submission, because the servlet request may
 * clean temporary multipart files as soon as its response finishes.
 */
@Service
@RequiredArgsConstructor
public class WorldParseRunService {

    public static final String TASK_KIND = "world-import";
    public static final String SCOPE = "world-import";

    private final WorldParseService parseService;
    private final TaskRuntime taskRuntime;

    public TaskHandle start(Long userId, MultipartFile[] files, boolean expand, String worldMode) {
        if (files == null || files.length == 0) {
            throw new BizException(400, "请至少上传一个文件");
        }
        List<String> texts = new ArrayList<>();
        List<String> names = new ArrayList<>();
        for (MultipartFile file : files) {
            if (file == null || file.isEmpty()) {
                continue;
            }
            String name = file.getOriginalFilename();
            if (!isTextFile(name)) {
                throw new BizException(400, "仅支持 txt / md / markdown 文本文件：" + name);
            }
            try {
                byte[] bytes = file.getBytes();
                texts.add(new String(bytes, StandardCharsets.UTF_8));
                names.add(name);
            } catch (Exception error) {
                throw new BizException(400, "文件读取失败：" + name);
            }
        }
        if (texts.isEmpty()) {
            throw new BizException(400, "未读取到有效文件内容");
        }
        List<String> frozenTexts = List.copyOf(texts);
        List<String> frozenNames = List.copyOf(names);
        TaskSpec spec = TaskSpec.of(TASK_KIND, userId, SCOPE,
                TASK_KIND + ":" + Objects.toString(userId, "anonymous"));
        return taskRuntime.submit(spec, task -> {
            WorldParseResultVO result = parseService.parseAndCreate(userId, frozenTexts, frozenNames, expand,
                    worldMode, new TaskWorkflowLog(task, "工作流"));
            task.complete(result);
        });
    }

    private static boolean isTextFile(String name) {
        if (name == null) {
            return false;
        }
        String lower = name.toLowerCase(Locale.ROOT);
        return lower.endsWith(".txt") || lower.endsWith(".md") || lower.endsWith(".markdown");
    }
}
