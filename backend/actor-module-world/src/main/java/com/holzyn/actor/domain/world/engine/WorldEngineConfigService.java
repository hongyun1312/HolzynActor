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

package com.holzyn.actor.domain.world.engine;

import com.holzyn.actor.domain.world.engine.entity.ActorWorldEngine;
import com.holzyn.actor.shared.dto.world.WorldEngineConfigView;
import com.holzyn.actor.shared.port.world.WorldEngineConfigPort;
import com.holzyn.actor.shared.util.RunModes;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 世界引擎配置服务（P2b；{@code actor_world_engine} 在 world 构件内的唯一读写实现）。
 *
 * <p>只做配置行的读写，不推进世界、不调 AI；端口实现不开事务，单行保存交给
 * Spring Data 的短事务（AGENTS §5.4 T2）。</p>
 */
@Service
@RequiredArgsConstructor
public class WorldEngineConfigService implements WorldEngineConfigPort {

    private final ActorWorldEngineRepository engineRepository;

    @Override
    public String runModeOf(long projectId) {
        return engineRepository.findByProjectId(projectId)
                .map(ActorWorldEngine::getRunMode)
                .map(RunModes::normalize)
                .orElse(RunModes.STANDARD);
    }

    @Override
    public WorldEngineConfigView viewOf(long projectId) {
        return engineRepository.findByProjectId(projectId)
                .map(e -> new WorldEngineConfigView(
                        e.getProjectId(), e.getBudgetPerTick(), e.getMaxStepHours(),
                        e.getRunMode(), e.getAiIntensity(), e.getRealtimeDecisionEnabled(),
                        e.getLastAiBudgetResetAt()))
                .orElse(null);
    }

    @Override
    public String intensityOf(long projectId) {
        return engineRepository.findByProjectId(projectId)
                .map(ActorWorldEngine::getAiIntensity)
                .orElse("full");
    }

    @Override
    public boolean exists(long projectId) {
        return engineRepository.findByProjectId(projectId).isPresent();
    }

    @Override
    public void setIntensity(long projectId, String level) {
        ActorWorldEngine engine = loadOrCreate(projectId);
        engine.setAiIntensity(level);
        engineRepository.save(engine);
    }

    @Override
    public void setRunMode(long projectId, String runMode) {
        ActorWorldEngine engine = loadOrCreate(projectId);
        engine.setRunMode(runMode);
        engineRepository.save(engine);
    }

    @Override
    public boolean realtimeDecisionEnabled(long projectId) {
        return engineRepository.findByProjectId(projectId)
                .map(e -> Integer.valueOf(1).equals(e.getRealtimeDecisionEnabled()))
                .orElse(false);
    }

    @Override
    public void setRealtimeDecisionEnabled(long projectId, boolean enabled) {
        ActorWorldEngine engine = loadOrCreate(projectId);
        engine.setRealtimeDecisionEnabled(enabled ? 1 : 0);
        engineRepository.save(engine);
    }

    /** 无配置行时懒创建（默认值由实体 {@code prePersist} 补齐）。 */
    private ActorWorldEngine loadOrCreate(long projectId) {
        return engineRepository.findByProjectId(projectId).orElseGet(() -> {
            ActorWorldEngine e = new ActorWorldEngine();
            e.setProjectId(projectId);
            return e;
        });
    }
}
