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

package com.holzyn.actor.domain.crowd.api;

import com.holzyn.actor.domain.crowd.dto.OrdinaryNpcGenerateDTO;
import com.holzyn.actor.domain.crowd.service.OrdinaryNpcService;
import com.holzyn.actor.domain.crowd.vo.OrdinaryNpcDraftVO;
import com.holzyn.actor.shared.error.R;
import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.support.task.TaskRuntime;
import com.holzyn.actor.support.task.TaskSnapshot;
import com.holzyn.actor.support.task.TaskSpec;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/** Backend-owned ordinary resident generation. Preview events remain sequenced in the task buffer. */
@RestController
@RequestMapping("/api/worlds")
@RequiredArgsConstructor
public class CrowdRunController {

    public static final String TASK_KIND = "ordinary-npc-generate";

    private final OrdinaryNpcService ordinaryNpcService;
    private final TaskRuntime taskRuntime;
    private final IdentityPort identityPort;

    @PostMapping("/{projectId}/ordinary-npcs/generate/runs")
    public R<TaskSnapshot> start(@PathVariable Long projectId,
                                 @RequestBody(required = false) OrdinaryNpcGenerateDTO dto) {
        int count = dto == null || dto.count() == null ? 0 : dto.count();
        Long userId = identityPort.currentUserId();
        String scope = "project:" + projectId + ":ordinary-npcs";
        TaskSpec spec = TaskSpec.of(TASK_KIND, userId, scope, TASK_KIND + ":" + projectId);
        return R.ok(taskRuntime.submit(spec, task -> {
            ordinaryNpcService.generateStream(projectId, count, new OrdinaryNpcService.GenerateProgress() {
                @Override
                public void onStart(int total, int batchSize) {
                    task.emit("start", Map.of("count", total, "batchSize", batchSize));
                }

                @Override
                public void onNpc(OrdinaryNpcDraftVO draft, int index) {
                    task.emit("npc", draftData(draft));
                }

                @Override
                public void onDone(int total, int generated, int failedBatches) {
                    task.complete(Map.of("total", total, "generated", generated, "failedBatches", failedBatches));
                }
            });
        }).snapshot());
    }

    private static Map<String, Object> draftData(OrdinaryNpcDraftVO draft) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("name", nvl(draft.name()));
        data.put("gender", nvl(draft.gender()));
        data.put("race", nvl(draft.race()));
        data.put("subRace", nvl(draft.subRace()));
        data.put("age", draft.age() == null ? "" : draft.age());
        data.put("affiliation", nvl(draft.affiliation()));
        data.put("location", nvl(draft.location()));
        data.put("occupation", nvl(draft.occupation()));
        data.put("detail", nvl(draft.detail()));
        return data;
    }

    private static String nvl(String value) {
        return value == null ? "" : value;
    }
}
