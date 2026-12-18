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

import com.holzyn.actor.domain.agent.prompt.PromptContractType;
import com.holzyn.actor.domain.agent.prompt.PromptMetricsService;
import com.holzyn.actor.domain.agent.prompt.PromptSpecRegistry;
import com.holzyn.actor.shared.port.platform.PromptInspectionPort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * {@link PromptInspectionPort}（P137）的过渡实现：读 agent 的 prompt 规格注册表与指标服务。
 *
 * <p><b>为什么住在 legacy 的 transition 包</b>：它必须看见 agent 构件的实现类，
 * 而契约消费者（ops）只许看见 {@code shared}。这条依赖是「搬家期间」的标准形态，
 * 把 prompt 领域整体下沉后本类消失（规格表与指标服务届时直接实现契约）。</p>
 *
 * <p><b>为什么指标与告警走 JSON 文本</b>：见 P137 的接口注释——报表形状归提供方所有。</p>
 */
@Component
@RequiredArgsConstructor
public class PromptInspectionAdapter implements PromptInspectionPort {

    /** 告警事件缺省条数（limit<=0 时） */
    private static final int DEFAULT_ALERT_LIMIT = 100;

    private final PromptMetricsService promptMetricsService;
    private final ObjectMapper objectMapper;

    @Override
    public String specTableJson() {
        List<Map<String, Object>> rows = new ArrayList<>();
        PromptSpecRegistry.all().entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .forEach(e -> {
                    PromptSpecRegistry.PromptSpec s = e.getValue();
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("scene", e.getKey());
                    row.put("version", s.version());
                    row.put("contract", s.contract().name());
                    row.put("maxOutputTokens", s.maxOutputTokens());
                    row.put("temperature", s.temperature());
                    rows.add(row);
                });
        return objectMapper.writeValueAsString(rows);
    }

    @Override
    public boolean isJsonContract(String code) {
        return PromptSpecRegistry.spec(code) != null
                && PromptSpecRegistry.contractOf(code) == PromptContractType.SCHEMA_JSON;
    }

    @Override
    public double temperatureOf(String code) {
        return PromptSpecRegistry.temperatureOf(code);
    }

    @Override
    public int maxOutputTokensOf(String code) {
        return PromptSpecRegistry.maxOutputTokensOf(code);
    }

    @Override
    public String metricsSnapshotJson() {
        return objectMapper.writeValueAsString(promptMetricsService.snapshotAll());
    }

    @Override
    public String recentAlertsJson(int limit) {
        int cap = limit <= 0 ? DEFAULT_ALERT_LIMIT : limit;
        List<PromptMetricsService.MetricEvent> all = promptMetricsService.recentAlerts();
        List<PromptMetricsService.MetricEvent> top = all.size() <= cap ? all : List.copyOf(all.subList(0, cap));
        return objectMapper.writeValueAsString(top);
    }
}
