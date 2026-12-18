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

package com.holzyn.actor.domain.world.engine.api;

import com.holzyn.actor.domain.world.engine.WorldEngine;
import com.holzyn.actor.shared.dto.world.WorldEngineConfigView;
import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.shared.error.R;
import com.holzyn.actor.shared.port.ai.AiIntensityPort;
import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.shared.port.project.ProjectPort;
import com.holzyn.actor.shared.port.world.WorldEngineConfigPort;
import com.holzyn.actor.shared.util.RunModes;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 世界引擎配置控制器（P2b：从 agent 迁入 world）。
 *
 * <p>表 {@code actor_world_engine} 归 world，配置读写随实体/仓库一起归位；
 * 决策台账/重试统计仍由 agent 的 {@code WorldEngineDecisionController} 提供
 * （它们读 agent 的决策表与重试表，不属于世界配置）。</p>
 */
@RestController
@RequestMapping("/api/worlds/{projectId}/world-engine")
@RequiredArgsConstructor
public class WorldEngineController {

    private final WorldEngineConfigPort engineConfigPort;
    private final ProjectPort projectPort;
    private final IdentityPort currentUserProvider;
    private final AiIntensityPort aiIntensityPort;
    private final WorldEngine worldEngine;

    /**
     * 读取世界引擎配置（run_mode + ai_intensity）。
     *
     * @param projectId 项目 ID
     *
     * @return 引擎配置
     */
    @GetMapping
    public R<Map<String, Object>> get(@PathVariable("projectId") Long projectId) {
        requireProject(projectId);
        WorldEngineConfigView engine = engineConfigPort.viewOf(projectId);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("projectId", projectId);
        out.put("runMode", engine == null ? RunModes.STANDARD : RunModes.normalize(engine.runMode()));
        out.put("runModeLabel", RunModes.label(String.valueOf(out.get("runMode"))));
        out.put("budgetPerTick", engine == null || engine.budgetPerTick() == null
                ? 5 : engine.budgetPerTick());
        out.put("maxStepHours", engine == null || engine.maxStepHours() == null
                ? 24 : engine.maxStepHours());
        String intensity = aiIntensityPort.intensityOf(projectId);
        out.put("aiIntensity", intensity);
        out.put("aiIntensityLabel", AiIntensityPort.label(intensity));
        return R.ok(out);
    }

    /**
     * 时间回补可观测（tick 队列统计）。
     *
     * @param projectId 项目 ID
     *
     * @return 时间回补统计
     */
    @GetMapping("/time-metrics")
    public R<Map<String, Object>> timeMetrics(@PathVariable("projectId") Long projectId) {
        requireProject(projectId);
        Map<String, Object> m = worldEngine.timeBacklogSnapshot(projectId);
        if (m == null) {
            m = new LinkedHashMap<>();
            m.put("projectId", projectId);
            m.put("committedGameSecond", 0L);
            m.put("currentBacklogGameSeconds", 0L);
            m.put("peakBacklogGameSeconds", 0L);
            m.put("deferredRounds", 0L);
            m.put("droppedGameSeconds", 0L);
            m.put("queueCapacityGameSeconds", 0L);
            m.put("unit", "game-seconds");
        }
        return R.ok(m);
    }

    /**
     * 更新 run_mode / ai_intensity。
     *
     * @param projectId 项目 ID
     *
     * @param body 请求体（runMode / aiIntensity 至少一项）
     *
     * @return 更新后的配置
     */
    @PutMapping
    public R<Map<String, Object>> update(@PathVariable("projectId") Long projectId,
                                         @RequestBody Map<String, Object> body) {
        requireProject(projectId);
        String runMode = body == null ? null : (String) body.get("runMode");
        String aiIntensity = body == null ? null : (String) body.get("aiIntensity");
        if ((runMode == null || runMode.isBlank()) && (aiIntensity == null || aiIntensity.isBlank())) {
            throw new BizException(400, "runMode（minimal/standard/ultimate）或 aiIntensity"
                    + "（programmatic/light/full/max）至少一项");
        }
        String normalized = runMode == null || runMode.isBlank() ? null : RunModes.normalize(runMode);
        String normalizedIntensity = aiIntensity == null || aiIntensity.isBlank() ? null
                : AiIntensityPort.normalize(aiIntensity);
        if (normalized != null) {
            engineConfigPort.setRunMode(projectId, normalized);
        }
        if (normalizedIntensity != null) {
            // 走 AI 强度契约而不是直接写配置行：agent 侧闸门缓存必须同步失效，
            // 否则 PUT 后 GET 仍会读到旧档位（P2a 前由控制器直接调 gate.setIntensity 保证）。
            aiIntensityPort.setIntensity(projectId, normalizedIntensity);
        }
        WorldEngineConfigView engine = engineConfigPort.viewOf(projectId);
        String effectiveIntensity = normalizedIntensity == null
                ? aiIntensityPort.intensityOf(projectId) : normalizedIntensity;
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("projectId", projectId);
        out.put("runMode", engine == null ? RunModes.STANDARD : engine.runMode());
        out.put("runModeLabel", RunModes.label(engine == null ? null : engine.runMode()));
        out.put("aiIntensity", effectiveIntensity);
        out.put("aiIntensityLabel", AiIntensityPort.label(effectiveIntensity));
        return R.ok(out);
    }

    /** 项目归属校验（单用户 id=1，project 存在性 + 归属）。 */
    private void requireProject(Long projectId) {
        if (!projectPort.existsForUser(projectId, currentUserProvider.currentUserId())) {
            throw new BizException(404, "项目不存在或无权访问");
        }
    }
}
