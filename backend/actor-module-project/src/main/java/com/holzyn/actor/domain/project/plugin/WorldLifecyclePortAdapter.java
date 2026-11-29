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

package com.holzyn.actor.domain.project.plugin;

import com.holzyn.actor.domain.project.service.WorkflowLog;
import com.holzyn.actor.domain.project.service.WorldInitService;
import com.holzyn.actor.domain.project.vo.WorldInitResultVO;
import com.holzyn.actor.shared.dto.WorldInitResult;
import com.holzyn.actor.shared.port.WorkflowProgress;
import com.holzyn.actor.shared.port.WorldLifecyclePort;

/**
 * 世界生命周期端口的过渡实现（R7 随 project 构件收口）。
 *
 * <p><b>为什么进度是「回调翻译」而不是复用 {@code WorkflowLog}</b>：{@code WorkflowLog} 是
 * project 领域里的内部回调（还给项目导入/解析用），把它放进契约就是把 project 的内部形状外泄。
 * 适配器做一对一翻译：{@code info → info}、{@code stage → stage}。翻译层薄到可以逐行对照，
 * 是为了让「worldgen 的进度条」与「项目导入的进度条」将来可以各走各的。</p>
 *
 * <p><b>为什么 null 进度也要接受</b>：手动重跑（运维/测试）不需要 SSE 推送；让实现里到处判空
 * 不如在边界收口一次。传 {@code null} 时适配器给一个空实现，下游永远拿到非空回调。</p>
 */
public class WorldLifecyclePortAdapter implements WorldLifecyclePort {

    /** 世界初始化服务（6 步流水线） */
    private final WorldInitService worldInitService;

    /**
     * 构造器。
     *
     * @param worldInitService 世界初始化服务
     */
    public WorldLifecyclePortAdapter(WorldInitService worldInitService) {
        this.worldInitService = worldInitService;
    }

    @Override
    public WorldInitResult runInit(long userId, long projectId, boolean rebuild, WorkflowProgress progress) {
        WorldInitResultVO vo = worldInitService.runInit(userId, projectId, rebuild, adapt(progress));
        return new WorldInitResult(vo.projectId(), vo.locations(), vo.cast(), vo.cards(), vo.npcs(),
                vo.relations(), vo.gameTimeText(), vo.vectorized());
    }

    /**
     * 契约回调 → 领域回调（{@code null} 进度给空实现）。
     *
     * @param progress 契约进度回调（可空）
     *
     * @return 领域回调（非 null）
     */
    private static WorkflowLog adapt(WorkflowProgress progress) {
        if (progress == null) {
            return new WorkflowLog() {
                @Override
                public void info(String message) {
                    // 无需推送：手动重跑的进度只进后端日志（由 WorldInitService 自己打）
                }

                @Override
                public void stage(String name, int index, int total) {
                    // 同上
                }
            };
        }
        return new WorkflowLog() {
            @Override
            public void info(String message) {
                progress.info(message);
            }

            @Override
            public void stage(String name, int index, int total) {
                progress.stage(name, index, total);
            }
        };
    }
}
