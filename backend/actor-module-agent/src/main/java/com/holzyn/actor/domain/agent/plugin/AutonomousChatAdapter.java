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

import com.holzyn.actor.domain.agent.roleplay.AutonomousChatService;
import com.holzyn.actor.shared.dto.project.ProjectView;
import com.holzyn.actor.shared.port.dialogue.AutonomousChatPort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.util.Map;

/**
 * {@link AutonomousChatPort}（P139）的过渡实现：转调 agent 的群聊剧集服务。
 *
 * <p><b>为什么返回值原样序列化</b>：{@code triggerEpisodeForTest} 的返回是运行期说明
 * （是否触发/剧集 ID/参与者/被拒原因），字段随调度策略演进，且评估台整段落盘；
 * 见 P139 的接口注释。</p>
 */
@Component
@RequiredArgsConstructor
public class AutonomousChatAdapter implements AutonomousChatPort {

    private final AutonomousChatService autonomousChatService;
    private final ObjectMapper objectMapper;

    @Override
    public int runningEpisodeCount() {
        return autonomousChatService.runningEpisodeCount();
    }

    @Override
    public String triggerEpisodeJson(long projectId, long userId, Long locationId, String locationName) {
        Map<String, Object> result = autonomousChatService.triggerEpisodeForTest(
                projectId, userId, locationId, locationName);
        return objectMapper.writeValueAsString(result == null ? Map.of() : result);
    }

    @Override
    public void triggerProbabilityAsync(ProjectView project, long hour) {
        autonomousChatService.triggerProbabilityAsync(project, hour);
    }
}
