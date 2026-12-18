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

package com.holzyn.actor.domain.agent.plugin;

import com.holzyn.actor.domain.agent.perception.PerceptionService;
import com.holzyn.actor.domain.agent.runtime.StimulusLogService;
import com.holzyn.actor.shared.dto.agent.StimulusLogView;
import com.holzyn.actor.shared.port.agent.PerceptionSnapshotPort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.List;

/**
 * Read-only implementation of {@link PerceptionSnapshotPort} for the debug console (P140 + P141).
 *
 * The snapshot path calls {@code buildPerception} and never {@code buildPerceptionText}: the latter
 * publishes a sandbox thought bubble, and looking at an NPC must not leave a trace in the world.
 *
 * The stimulus path rebuilds every ring-buffer entry as an immutable record. Handing out the entry
 * itself would expose a mutable bean, turning a diagnostic buffer into shared writable state.
 */
@Component
@RequiredArgsConstructor
public class PerceptionSnapshotAdapter implements PerceptionSnapshotPort {

    private final PerceptionService perceptionService;
    private final StimulusLogService stimulusLogService;
    private final ObjectMapper objectMapper;

    @Override
    public String perceptionJson(long projectId, String characterRef, Long gameSecond) {
        var vo = perceptionService.buildPerception(projectId, characterRef, gameSecond);
        if (vo == null) {
            return null;
        }
        return objectMapper.writeValueAsString(vo);
    }

    @Override
    public List<StimulusLogView> recentStimuli(long projectId, int limit) {
        List<StimulusLogService.Entry> rows = stimulusLogService.recent(projectId, limit);
        if (rows == null) {
            return new ArrayList<>(0);
        }
        List<StimulusLogView> out = new ArrayList<>(rows.size());
        for (StimulusLogService.Entry e : rows) {
            out.add(new StimulusLogView(e.getId(), e.getGameSecond(), e.getRealTime(), e.getType(),
                    e.getNpcRef(), e.getStimulusText(), e.getResult(), e.getDetail()));
        }
        return out;
    }
}
