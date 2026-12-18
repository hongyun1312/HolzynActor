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

package com.holzyn.actor.domain.debug.api;

import com.holzyn.actor.shared.port.platform.PromptInspectionPort;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.ObjectMapper;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Prompt 工程调试接口。
 *
 * <p><b>数据源</b>：模板规格注册表（场景/版本/输出契约/温度/输出上限）
 * + 各场景指标（调用次数/token 消耗/前缀缓存命中/格式合规率/一致性抽样）+ 最近合规/告警事件。</p>
 *
 * <p><b></b>：四个端点改走 {@link PromptInspectionPort}（P137）。报表本身是
 * 「引擎自己定义的形状」，端口给 JSON 文本、这里解析成结构返回——HTTP 契约（字段名与顺序）
 * 一字未变，前端零改动。</p>
 */
@Slf4j
@RestController
@RequestMapping("/api/debug/prompt-metrics")
@RequiredArgsConstructor
public class PromptMetricsController {

    /** 告警事件返回条数（与页面「最近 20 条」一致） */
    private static final int ALERT_LIMIT = 20;

    private final PromptInspectionPort promptInspectionPort;
    private final ObjectMapper objectMapper;

    /**
     * 综合状态（调试页一次性加载：规格表 + 全场景统计 + 最近事件）。
     */
    @GetMapping
    public Map<String, Object> status() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("specs", specs());
        out.put("stats", stats());
        out.put("recentAlerts", alerts());
        return out;
    }

    /**
     * 模板规格注册表（场景/版本/输出契约/默认温度/输出上限）。
     *
     * @return 规格行列表
     */
    @GetMapping("/specs")
    public List<Map<String, Object>> specs() {
        return readList(promptInspectionPort.specTableJson());
    }

    /**
     * 各场景统计快照（调用/token/缓存/合规率/一致性）。
     *
     * @return 统计行列表
     */
    @GetMapping("/stats")
    public List<Map<String, Object>> stats() {
        return readList(promptInspectionPort.metricsSnapshotJson());
    }

    /**
     * 最近合规/告警事件（新→旧）。
     *
     * @return 事件列表
     */
    @GetMapping("/alerts")
    public List<Map<String, Object>> alerts() {
        return readList(promptInspectionPort.recentAlertsJson(ALERT_LIMIT));
    }

    /**
     * JSON 数组 → 结构列表（解析失败返回空列表：调试页宁可少一块也不该整页 500）。
     *
     * @param json 端口返回的 JSON 数组
     *
     * @return 列表
     */
    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> readList(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, List.class);
        } catch (Exception e) {
            log.warn("[Prompt 工程] 报表 JSON 解析失败：{}", e.getMessage());
            return List.of();
        }
    }
}
