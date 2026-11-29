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

package com.holzyn.actor.domain.world.engine.plugin;

import com.holzyn.actor.domain.world.engine.WorldEngine;
import com.holzyn.actor.shared.port.WorldAdvancePort;
import tools.jackson.databind.ObjectMapper;

/**
 * {@link WorldAdvancePort} 的过渡实现：手动推进端点 + 后台定时推进 → 世界引擎（/）。
 *
 * <p><b>为什么返回 JSON 文本</b>：推进结果是面向界面的账目（{@code status/advancedHours/...}），
 * 字段随运维口径演进，固化成 record 每加一项指标都要动契约；而 {@code Map} 在契约层被禁。
 * 序列化放在本层，控制器按需读回（与前端 JSON 结构完全一致，线上字节不变）。</p>
 *
 * <p><b>为什么批量推进是无参的</b>：容器只知道「该跑一轮」，不知道「哪些世界在跑」——
 * 筛选（{@code world_running}）与暂停跳过都是引擎内部的判断。见
 * {@link WorldAdvancePort#advanceRunningWorlds()}。</p>
 */
public class WorldAdvancePortAdapter implements WorldAdvancePort {

    private final WorldEngine worldEngine;

    private final ObjectMapper objectMapper;

    /**
     * 构造。
     *
     * @param worldEngine 世界引擎（唯一推进入口）
     *
     * @param objectMapper JSON 映射器
     */
    public WorldAdvancePortAdapter(WorldEngine worldEngine, ObjectMapper objectMapper) {
        this.worldEngine = worldEngine;
        this.objectMapper = objectMapper;
    }

    @Override
    public void advanceRunningWorlds() {
        // 1:1 直调引擎的扫描入口（R4a-A2 迁移前是 EngineScheduler.worldScan 里的同一句），
        // 不加工、不吞异常：推进失败要炸在定时器日志里，而不是变成「静默少推进一轮」。
        worldEngine.scanAndAdvance();
    }

    @Override
    public String advanceProjectForce(long projectId, boolean force) {
        return objectMapper.writeValueAsString(worldEngine.advanceProjectForce(projectId, force));
    }

    @Override
    public String advanceProjectTo(long projectId, long targetGameSecond) {
        java.util.Map<String, Object> result = worldEngine.advanceProjectExternal(projectId, targetGameSecond);
        return String.valueOf(result.getOrDefault("status", "?"));
    }
}
