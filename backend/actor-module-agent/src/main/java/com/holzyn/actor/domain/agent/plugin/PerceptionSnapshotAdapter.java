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
import com.holzyn.actor.shared.port.PerceptionSnapshotPort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/**
 * {@link PerceptionSnapshotPort}（P140）的过渡实现：只读 {@code buildPerception}。
 *
 * <p><b>为什么不走 {@code buildPerceptionText}</b>：那条路径会向沙盘发布「想法气泡」
 * （{@code publishPerceptionThought}），而调试台看一眼不该在世界里留下痕迹。
 * 契约刻意只暴露无副作用的快照方法——这条边界在端口注释里写着，实现照做即可。</p>
 */
@Component
@RequiredArgsConstructor
public class PerceptionSnapshotAdapter implements PerceptionSnapshotPort {

    private final PerceptionService perceptionService;
    private final ObjectMapper objectMapper;

    @Override
    public String perceptionJson(long projectId, String characterRef, Long gameSecond) {
        var vo = perceptionService.buildPerception(projectId, characterRef, gameSecond);
        if (vo == null) {
            return null;
        }
        return objectMapper.writeValueAsString(vo);
    }
}
