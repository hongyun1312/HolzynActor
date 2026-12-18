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

package com.holzyn.actor.domain.debug.service;

import com.holzyn.actor.shared.dto.platform.UsageLogBrief;
import com.holzyn.actor.shared.port.platform.UsageQueryPort;
import com.holzyn.actor.shared.util.AiUsageTexts;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 调试用量聚合服务（调试前端用量图页）。
 * <p>职责：复用现有 {@code actor_usage_log} 用量数据，按 天/场景/项目 三维聚合
 * （tokenIn/tokenOut/次数/平均耗时），供 ECharts 趋势/占比/分布图表直接消费。</p>
 * <p>数据源与主前端「AI 用量」页一致（同一张表），仅做只读聚合。</p>
 * <p>：明细改由 {@link UsageQueryPort} 提供（表归 platform，聚合口径留在调试台），
 * 场景中文名与缓存未命中重算走 {@link AiUsageTexts} 共用口径。</p>
 */
@Service
public class DebugUsageStatsService {

    /** 默认统计范围（近 30 天） */
    private static final int DEFAULT_DAYS = 30;

    /** 本地单用户模式的归属用户（与主前端用量页一致） */
    private static final long LOCAL_USER_ID = 1L;

    private final UsageQueryPort usageQueryPort;

    public DebugUsageStatsService(UsageQueryPort usageQueryPort) {
        this.usageQueryPort = usageQueryPort;
    }

    /**
     * 用量聚合统计。
     *
     * @param days 统计范围（天，默认 30；<=0 按 30）
     */
    public Map<String, Object> stats(int days) {
        int rangeDays = days <= 0 ? DEFAULT_DAYS : Math.min(days, 365);
        LocalDateTime start = LocalDate.now().minusDays(rangeDays - 1L).atStartOfDay();
        LocalDateTime end = LocalDateTime.now();
        List<UsageLogBrief> logs = usageQueryPort.logsBetween(LOCAL_USER_ID, start, end);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("rangeDays", rangeDays);
        out.put("total", total(logs));
        out.put("byDay", byDay(logs, start.toLocalDate()));
        out.put("byScene", byScene(logs));
        out.put("byProject", byProject(logs));
        return out;
    }

    /**
     * 总量汇总。
     *
     * @param logs 用量明细列表
     */
    private Map<String, Object> total(List<UsageLogBrief> logs) {
        Map<String, Object> m = new LinkedHashMap<>();
        long count = logs.size();
        long tokenIn = logs.stream().mapToLong(l -> l.tokenIn() == null ? 0 : l.tokenIn()).sum();
        long tokenOut = logs.stream().mapToLong(l -> l.tokenOut() == null ? 0 : l.tokenOut()).sum();
        long cacheHit = logs.stream().mapToLong(l -> l.cacheHitTokens() == null ? 0 : l.cacheHitTokens()).sum();
        long cacheMiss = logs.stream().mapToLong(l -> AiUsageTexts.effectiveMiss(l.tokenIn(),
                l.cacheHitTokens(), l.cacheMissTokens())).sum();
        long duration = logs.stream().mapToLong(l -> l.durationMs() == null ? 0 : l.durationMs()).sum();
        m.put("count", count);
        m.put("tokenIn", tokenIn);
        m.put("tokenOut", tokenOut);
        m.put("cacheHit", cacheHit);
        m.put("cacheMiss", cacheMiss);
        m.put("durationMs", duration);
        m.put("avgDurationMs", count == 0 ? 0 : Math.round(duration * 10.0 / count) / 10.0);
        return m;
    }

    /**
     * 按天聚合（含 0 值日期补齐，趋势图连续）。
     *
     * @param logs 用量明细列表
     *
     * @param fromDate 范围起始日
     */
    private List<Map<String, Object>> byDay(List<UsageLogBrief> logs, LocalDate fromDate) {
        Map<LocalDate, Acc> acc = new LinkedHashMap<>();
        for (UsageLogBrief l : logs) {
            LocalDate day = l.createdAt() == null ? LocalDate.now() : l.createdAt().toLocalDate();
            acc.computeIfAbsent(day, k -> new Acc()).add(l);
        }
        LocalDate today = LocalDate.now();
        List<Map<String, Object>> list = new ArrayList<>();
        for (LocalDate d = fromDate; !d.isAfter(today); d = d.plusDays(1)) {
            Acc a = acc.getOrDefault(d, new Acc());
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("date", d.toString());
            m.put("tokenIn", a.tokenIn);
            m.put("tokenOut", a.tokenOut);
            m.put("count", a.count);
            m.put("avgDurationMs", a.count == 0 ? 0 : Math.round(a.durationMs * 10.0 / a.count) / 10.0);
            list.add(m);
        }
        return list;
    }

    /**
     * 按场景聚合（中文标签，按调用次数降序）。
     *
     * @param logs 用量明细列表
     */
    private List<Map<String, Object>> byScene(List<UsageLogBrief> logs) {
        Map<String, Acc> acc = new LinkedHashMap<>();
        for (UsageLogBrief l : logs) {
            acc.computeIfAbsent(l.scene(), k -> new Acc()).add(l);
        }
        return acc.entrySet().stream()
                .map(e -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("scene", e.getKey());
                    m.put("sceneName", AiUsageTexts.sceneName(e.getKey()));
                    m.put("count", e.getValue().count);
                    m.put("tokenIn", e.getValue().tokenIn);
                    m.put("tokenOut", e.getValue().tokenOut);
                    m.put("avgDurationMs", e.getValue().count == 0 ? 0
                            : Math.round(e.getValue().durationMs * 10.0 / e.getValue().count) / 10.0);
                    return m;
                })
                .sorted(Comparator.comparingLong((Map<String, Object> m) -> (long) m.get("count")).reversed())
                .collect(Collectors.toList());
    }

    /**
     * 按项目聚合（projectId 维度，按 token 合计降序；项目名留待 Controller 补全映射）。
     *
     * @param logs 用量明细列表
     */
    private List<Map<String, Object>> byProject(List<UsageLogBrief> logs) {
        Map<Long, Acc> acc = new LinkedHashMap<>();
        for (UsageLogBrief l : logs) {
            Long pid = l.projectId() == null ? 0L : l.projectId();
            acc.computeIfAbsent(pid, k -> new Acc()).add(l);
        }
        return acc.entrySet().stream()
                .map(e -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("projectId", e.getKey());
                    m.put("count", e.getValue().count);
                    m.put("tokenIn", e.getValue().tokenIn);
                    m.put("tokenOut", e.getValue().tokenOut);
                    m.put("durationMs", e.getValue().durationMs);
                    return m;
                })
                .sorted(Comparator.comparingLong((Map<String, Object> m) -> (long) m.get("tokenIn")).reversed())
                .collect(Collectors.toList());
    }

    /**
     * 聚合累加器（内部）。
     */
    private static final class Acc {
        long count;
        long tokenIn;
        long tokenOut;
        long durationMs;

        void add(UsageLogBrief l) {
            count++;
            tokenIn += l.tokenIn() == null ? 0 : l.tokenIn();
            tokenOut += l.tokenOut() == null ? 0 : l.tokenOut();
            durationMs += l.durationMs() == null ? 0 : l.durationMs();
        }
    }
}
