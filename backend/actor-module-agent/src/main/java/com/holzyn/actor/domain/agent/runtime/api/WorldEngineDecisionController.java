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

package com.holzyn.actor.domain.agent.runtime.api;

import com.holzyn.actor.domain.agent.runtime.service.DecisionLedgerService;
import com.holzyn.actor.domain.agent.runtime.service.DecisionRetryService;
import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.shared.error.R;
import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.shared.port.project.ProjectPort;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 世界引擎的决策统计端点（P2b：配置端点已迁 world，本类只保留读 agent 决策表的接口）。
 */
@RestController
@RequestMapping("/api/worlds/{projectId}/world-engine")
@RequiredArgsConstructor
public class WorldEngineDecisionController {

    private final ProjectPort projectPort;
    private final IdentityPort currentUserProvider;
    private final DecisionLedgerService decisionLedgerService;

    /** 决策重试服务（未装配时端点返回空统计）。 */
    private DecisionRetryService decisionRetryService;

    /** 注入决策重试服务（可缺失）。 */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setDecisionRetryService(DecisionRetryService decisionRetryService) {
        this.decisionRetryService = decisionRetryService;
    }

    /**
     * 决策来源统计。
     *
     * @param projectId 项目 ID
     *
     * @param gameDay 游戏日（缺省=最近一次 tick 统计的游戏日）
     *
     * @return 决策来源统计
     */
    @GetMapping("/decision-stats")
    public R<Map<String, Object>> decisionStats(@PathVariable("projectId") Long projectId,
                                                @RequestParam(name = "gameDay", required = false) Long gameDay) {
        requireProject(projectId);
        Long day = gameDay;
        if (day == null) {
            var recent = decisionLedgerService.recentTickStats(projectId, 1);
            day = recent.isEmpty() ? 0L : (recent.get(0).get("gameSecond") == null ? 0L
                    : Math.floorDiv((Long) recent.get(0).get("gameSecond"), 86400L));
        }
        return R.ok(decisionLedgerService.dayStats(projectId, day));
    }

    /**
     * 决策重试队列统计。
     *
     * @param projectId 项目 ID
     *
     * @return 重试队列统计
     */
    @GetMapping("/decision-retries")
    public R<Map<String, Object>> decisionRetries(@PathVariable("projectId") Long projectId) {
        requireProject(projectId);
        if (decisionRetryService == null) {
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("projectId", projectId);
            out.put("enabled", false);
            out.put("unit", "decision-retry-job");
            return R.ok(out);
        }
        return R.ok(decisionRetryService.stats(projectId));
    }

    /**
     * 最近 N 轮 tick 预算统计。
     *
     * @param projectId 项目 ID
     *
     * @param limit 条数上限（缺省 10）
     *
     * @return 最近 N 轮 tick 统计
     */
    @GetMapping("/tick-stats")
    public R<Map<String, Object>> tickStats(@PathVariable("projectId") Long projectId,
                                            @RequestParam(name = "limit", required = false) Integer limit) {
        requireProject(projectId);
        int lim = limit == null || limit <= 0 ? 10 : Math.min(limit, 100);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("projectId", projectId);
        out.put("rows", decisionLedgerService.recentTickStats(projectId, lim));
        out.put("unit", "tick-stat");
        return R.ok(out);
    }

    /** 项目归属校验。 */
    private void requireProject(Long projectId) {
        if (!projectPort.existsForUser(projectId, currentUserProvider.currentUserId())) {
            throw new BizException(404, "项目不存在或无权访问");
        }
    }
}
