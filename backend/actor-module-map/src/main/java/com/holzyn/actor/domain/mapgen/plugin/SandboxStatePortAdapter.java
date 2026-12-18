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

package com.holzyn.actor.domain.mapgen.plugin;

import com.holzyn.actor.domain.sandbox.service.WorldSandboxStateService;
import com.holzyn.actor.shared.port.map.SandboxStatePort;

/**
 * {@link SandboxStatePort} 的实现（P68）。
 *
 * <p><b>为什么是纯委托</b>：{@code WorldSandboxStateService} 已经是沙盘状态编排的唯一入口
 * （场景解析、人群过滤、载荷组装都在里面），端口只负责把「谁在调」从 map 的实现类换成契约。
 * 适配器里若再加一层判断（比如「没订阅者就不推」），就会与 legacy 调用点产生两套行为。</p>
 *
 * <p><b>服务缺席时</b>：读方法静默跳过、写方法 no-op。纯对话/纯推演单测的上下文里没有沙盘仓储，
 * 让「同步沙盘」变成硬依赖会把一半既有测试拖进 Spring 装配。</p>
 */
public class SandboxStatePortAdapter implements SandboxStatePort {

    /** 沙盘状态服务（可空） */
    private final WorldSandboxStateService sandboxStateService;

    /**
     * 构造器。
     *
     * @param sandboxStateService 沙盘状态服务（可空）
     */
    public SandboxStatePortAdapter(WorldSandboxStateService sandboxStateService) {
        this.sandboxStateService = sandboxStateService;
    }

    @Override
    public void syncProjectStates(long projectId) {
        if (sandboxStateService != null) {
            sandboxStateService.syncProjectStates(projectId);
        }
    }

    @Override
    public void syncSpecialStates(long projectId) {
        if (sandboxStateService != null) {
            sandboxStateService.syncSpecialStates(projectId);
        }
    }

    @Override
    public void syncCrowdStates(long projectId, Long gameSecond) {
        if (sandboxStateService != null) {
            sandboxStateService.syncCrowdStates(projectId, gameSecond);
        }
    }

    @Override
    public void setMoveState(long projectId, String npcRef, String state) {
        if (sandboxStateService != null) {
            sandboxStateService.setMoveState(projectId, npcRef, state);
        }
    }

    @Override
    public void onNpcMoved(long projectId, String npcRef, String npcType, String locationName,
                           String actionText, Long gameSecond) {
        if (sandboxStateService != null) {
            sandboxStateService.onNpcMoved(projectId, npcRef, npcType, locationName, actionText, gameSecond);
        }
    }

    @Override
    public void publishThought(long projectId, String npcRef, String text, String source, Long gameSecond) {
        if (sandboxStateService != null) {
            sandboxStateService.publishThought(projectId, npcRef, text, source, gameSecond);
        }
    }

    @Override
    public void publishJoin(long projectId, String npcRef, String npcType, String name) {
        if (sandboxStateService != null) {
            sandboxStateService.publishJoin(projectId, npcRef, npcType, name);
        }
    }

    @Override
    public void publishLeave(long projectId, String npcRef, String npcType, String name) {
        if (sandboxStateService != null) {
            sandboxStateService.publishLeave(projectId, npcRef, npcType, name);
        }
    }

    @Override
    public void publishClock(long projectId, Integer paused) {
        if (sandboxStateService != null) {
            sandboxStateService.publishClock(projectId, paused);
        }
    }
}
