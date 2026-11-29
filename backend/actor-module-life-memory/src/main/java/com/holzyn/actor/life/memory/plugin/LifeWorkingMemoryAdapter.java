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

package com.holzyn.actor.life.memory.plugin;

import com.holzyn.actor.life.memory.service.LifeMemoryRenderer;
import com.holzyn.actor.life.memory.service.LifeMemoryWriter;
import com.holzyn.actor.shared.port.WorkingMemoryPort;

/**
 * 生活记忆的 L1 工作记忆实现。
 *
 * <p><b>三类槽位分开</b>：感知（刚看到）、任务（要去做）、情境（这场戏的背景知识）各有不同的
 * 存活时长与淘汰权重。合成一类会出现"刚看到的景象三天后还在脑子里"，或"要做的事一转身就没了"。</p>
 */
public class LifeWorkingMemoryAdapter implements WorkingMemoryPort {

    /** 感知条目存活时长（游戏秒，6 游戏时）。 */
    private static final long PERCEPTION_TTL = 6 * 3600L;

    /** 情境条目存活时长（游戏秒，1 游戏日）。 */
    private static final long CONTEXT_TTL = 86400L;

    private final LifeMemoryWriter writer;

    private final LifeMemoryRenderer renderer;

    public LifeWorkingMemoryAdapter(LifeMemoryWriter writer, LifeMemoryRenderer renderer) {
        this.writer = writer;
        this.renderer = renderer;
    }

    @Override
    public boolean writePerception(Long projectId, String characterRef, String content, Integer importanceHint) {
        if (projectId == null) {
            return false;
        }
        return writer.recordWorking(projectId, characterRef, "perception", content, importanceHint,
                "perception", PERCEPTION_TTL).isPresent();
    }

    @Override
    public boolean writeTask(Long projectId, String characterRef, String content, Integer importanceHint) {
        if (projectId == null) {
            return false;
        }
        return writer.recordWorking(projectId, characterRef, "intention", content, importanceHint,
                "task", null).isPresent();
    }

    @Override
    public boolean writeContext(Long projectId, String characterRef, String content, Integer importanceHint) {
        if (projectId == null) {
            return false;
        }
        return writer.recordWorking(projectId, characterRef, "context", content, importanceHint,
                "context", CONTEXT_TTL).isPresent();
    }

    @Override
    public String injectWorkingSegment(Long projectId, String characterRef) {
        if (projectId == null || characterRef == null) {
            return "";
        }
        return renderer.workingSegment(projectId, characterRef);
    }
}
