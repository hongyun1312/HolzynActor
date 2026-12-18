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

import com.holzyn.actor.domain.action.service.ActionSseHub;
import com.holzyn.actor.domain.agent.runtime.BudgetGuard;
import com.holzyn.actor.shared.dto.world.WorldEngineConfigView;
import com.holzyn.actor.shared.port.agent.AgentRuntimeAdminPort;
import com.holzyn.actor.shared.port.world.WorldEngineConfigPort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * {@link AgentRuntimeAdminPort}（P138）的过渡实现：读 agent 的引擎配置行、预算窗口与行动流订阅数。
 *
 * <p><b>为什么预算窗口自己拼 JSON 而不是暴露 {@code BudgetGuard}</b>：预算的「窗口存在」
 * 语义（{@code hasWindow}）与「剩余/已用/总额」三件套必须一起给出，否则调用方看到
 * {@code remaining=-1} 无法区分「没开窗」与「额度耗尽」。这层归一化归提供方，
 * 与 P138 的接口注释同一条理由。</p>
 */
@Component
@RequiredArgsConstructor
public class AgentRuntimeAdminAdapter implements AgentRuntimeAdminPort {

    private final WorldEngineConfigPort engineConfigPort;
    private final BudgetGuard budgetGuard;
    private final ActionSseHub actionSseHub;
    private final com.holzyn.actor.domain.agent.thinking.service.PlanningService planningService;
    private final ObjectMapper objectMapper;

    @Override
    public String engineConfigJson(long projectId) {
        WorldEngineConfigView e = engineConfigPort.viewOf(projectId);
        if (e == null) {
            return null;
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("runMode", e.runMode());
        m.put("budgetPerTick", e.budgetPerTick());
        m.put("maxStepHours", e.maxStepHours());
        m.put("lastAiBudgetResetAt", e.lastAiBudgetResetAt() == null
                ? null : e.lastAiBudgetResetAt().toString());
        return objectMapper.writeValueAsString(m);
    }

    @Override
    public boolean hasEngineConfig(long projectId) {
        return engineConfigPort.exists(projectId);
    }

    @Override
    public String budgetWindowsJson(long projectId) {
        int tickTotal = budgetGuard.budgetTotal(projectId);
        Map<String, Object> tick = new LinkedHashMap<>();
        tick.put("hasWindow", tickTotal >= 0);
        tick.put("remaining", budgetGuard.remaining(projectId));
        tick.put("used", budgetGuard.used(projectId));
        tick.put("total", tickTotal < 0 ? 0 : tickTotal);
        Map<String, Object> episode = new LinkedHashMap<>();
        episode.put("hasWindow", budgetGuard.hasEpisodeWindow(projectId));
        episode.put("remaining", budgetGuard.remainingEpisode(projectId));
        episode.put("used", budgetGuard.episodeUsed(projectId));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("tick", tick);
        out.put("episode", episode);
        return objectMapper.writeValueAsString(out);
    }

    @Override
    public int actionStreamSubscribers() {
        return actionSseHub.size();
    }

    @Override
    public String planTodayText(long projectId, String characterRef) {
        String plan = planningService.planToday(projectId, characterRef);
        return plan == null ? "" : plan;
    }
}
