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

package com.holzyn.actor.domain.unity.service;

import com.holzyn.actor.shared.dto.world.WorldEventCommand;
import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.shared.port.map.SandboxSsePort;
import com.holzyn.actor.shared.port.agent.StimulusPort;
import com.holzyn.actor.shared.port.world.WorldEnvironmentPort;
import com.holzyn.actor.shared.port.world.WorldEventPublishPort;
import com.holzyn.actor.shared.port.world.WorldRuntimePort;
import com.holzyn.actor.shared.util.Seasons;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Unity 环境数据适配服务（U 轨道 U1 服务端对接层，§6 插件化预留切换点 2 兑现）。
 *
 * <p><b>环境数据源切换</b>：Unity 上报 {@code environment{weather, temperature?, wind?}} → 本服务
 * 就地改写当前 active 世界帧 weather_json（condition=上报天气文本，temperature/wind 显式上报则覆盖）
 * ——与 {@code WeatherSwitchService}（沙盘天气切换）<b>同语义</b>：不新建帧、不依赖 AI；联动三件事：</p>
 * <ul>
 * <li><b>环境刺激</b>——事务提交后异步 diff（复用 {@code EnvironmentStimulusService.onFrameChanged}，
 * 帧指纹幂等），NPC 感知 Unity 端天气变化做出真实反应；</li>
 * <li><b>世界事件</b>——发布 kind=world / source=unity 事件（重要度 2：仅可视化，
 * NPC 反应唯一来源=环境刺激通道，防双触发）；</li>
 * <li><b>SSE weather 推送</b>——经沙盘广播契约（前端/Unity 下行同步更新天气表现）。</li>
 * </ul>
 *
 * <p><b> 的解耦（本类曾是 收口的最大障碍）</b>：此前它同时持有世界帧仓储、事件总线、
 * 环境刺激服务、沙盘 SSE 中枢、环境上下文服务与季节工具——<b>跨四个域</b>。现在这些全部收敛到
 * 六个契约上：</p>
 * <ul>
 * <li>{@link WorldEnvironmentPort}：读/写生效帧天气 + 环境描写预生成（world 单一写入口）；</li>
 * <li>{@link WorldRuntimePort#currentGameSecond}：当前游戏秒（不再自己注入时钟服务）；</li>
 * <li>{@link WorldEventPublishPort}：天气变化事件（world 事件表唯一写入口）；</li>
 * <li>{@link StimulusPort#onEnvironmentChanged}：帧天气 diff → NPC 环境刺激（agent 域）；</li>
 * <li>{@link SandboxSsePort}：weather 下行（沙盘总线旁路）；</li>
 * <li>{@code shared.util.Seasons}：季节换算（纯算术，不再是 world 的类）。</li>
 * </ul>
 *
 * <p>⚠️ 帧不存在（世界尚未推进出每日帧）时上报仅记日志不落库（与天气切换同口径：
 * 环境权威生效前提=已有世界帧载体）。</p>
 */
@Slf4j
@Service
public class UnityEnvironmentService {

    /** 天气变化事件类别/来源（kind=world 引擎世界事件；source=unity 区分 Unity 上报） */
    private static final String KIND_WEATHER = "world";
    private static final String SOURCE_WEATHER = "unity";

    /** 事件重要度 2：低于实时决策事件阈值 3 与帧紧急更新阈值 4——仅可视化不触发双通道决策 */
    private static final int EVENT_IMPORTANCE = 2;

    /** 默认生效区域（帧内无此区域则取首个区域，仍无则新建「主区域」；与天气切换同口径） */
    private static final String REGION_DEFAULT = "主区域";

    /** 上报天气文本长度上限（防异常大文本写库） */
    private static final int CONDITION_MAX_LEN = 20;

    /** 异步联动执行器（虚拟线程：环境刺激含真实 AI 调用，不占 WS 容器线程） */
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    private final WorldEnvironmentPort environmentPort;
    private final ObjectMapper objectMapper;
    private final WorldEventPublishPort eventPublishPort;
    private final IdentityPort identityPort;
    private final WorldRuntimePort worldRuntimePort;

    /** 环境刺激通道（帧变化 → 天气 diff → NPC 环境刺激；null=跳过） */
    private final StimulusPort stimulusPort;

    /** 沙盘广播（weather 事件推送，Unity 下行同源；null=跳过） */
    private final SandboxSsePort sandboxSsePort;

    public UnityEnvironmentService(WorldEnvironmentPort environmentPort, ObjectMapper objectMapper,
                                   WorldEventPublishPort eventPublishPort, IdentityPort identityPort,
                                   WorldRuntimePort worldRuntimePort, StimulusPort stimulusPort,
                                   SandboxSsePort sandboxSsePort) {
        this.environmentPort = environmentPort;
        this.objectMapper = objectMapper;
        this.eventPublishPort = eventPublishPort;
        this.identityPort = identityPort;
        this.worldRuntimePort = worldRuntimePort;
        this.stimulusPort = stimulusPort;
        this.sandboxSsePort = sandboxSsePort;
    }

    /**
     * 环境上报入口（WS environment 消息消费）。
     *
     * @param projectId 项目 ID
     *
     * @param weather 天气文本（必填，如 晴/雨/雪/阴/雷雨/小雪…，≤20 字）
     *
     * @param temperature 气温（℃；可空=保留帧温）
     *
     * @param wind 风力描述（可空=保留帧风）
     *
     * @return 处理结果（status: invalid/no_frame/applied）
     */
    @Transactional
    public UnityEnvironmentResult applyEnvironmentReport(Long projectId, String weather, Double temperature, String wind) {
        if (projectId == null || weather == null || weather.isBlank()) {
            return new UnityEnvironmentResult("invalid", null, null, "environment 缺少有效 weather");
        }
        String cond = weather.trim();
        if (cond.length() > CONDITION_MAX_LEN) {
            cond = cond.substring(0, CONDITION_MAX_LEN);
        }
        // lambda 需 effectively final（cond 在上方可能被截断重赋值，此处固化日志快照）
        final String logCond = cond;
        String oldWeatherJson = environmentPort.activeWeatherJson(projectId);
        if (oldWeatherJson == null) {
            log.warn("[Unity环境] 无生效世界帧，上报仅记日志: project={} weather={}", projectId, logCond);
            return new UnityEnvironmentResult("no_frame", null, null, "尚无生效世界帧（请先推进世界）");
        }
        Long nowSecond = worldRuntimePort.currentGameSecond(projectId);

        // ① 就地改写 weather_json（保留未上报字段；与天气切换同语义）
        ObjectNode weatherNode = parseWeather(oldWeatherJson);
        String region = REGION_DEFAULT;
        if (!weatherNode.has(REGION_DEFAULT)) {
            Iterator<Map.Entry<String, JsonNode>> it = weatherNode.properties().iterator();
            if (it.hasNext()) {
                region = it.next().getKey();
            } else {
                weatherNode.putObject(REGION_DEFAULT);
            }
        }
        ObjectNode entry = weatherNode.get(region) instanceof ObjectNode on ? on : weatherNode.putObject(region);
        String old = textOf(entry.get("condition"));
        entry.put("condition", cond);
        if (temperature != null) {
            entry.put("temperature", Math.round(temperature * 10.0) / 10.0);
        }
        if (wind != null && !wind.isBlank()) {
            entry.put("wind", wind.trim());
        }
        String newWeatherJson = toJson(weatherNode);
        environmentPort.overrideWeather(projectId, newWeatherJson);
        log.info("[Unity环境] 帧天气覆盖：project={} 区域={} 「{}」→「{}」 温度={}℃ 风={} second={}",
                projectId, region, blankTo(old, "未知"), cond, temperature, wind, nowSecond);

        // ② 事务提交后异步联动（环境刺激 + 世界事件 + SSE 推送 + 润色预生成；毫秒级返回）
        // （lambda 需 effectively final：region/cond 可能被上文的截断/回退逻辑重赋值，此处固化快照）
        final String effRegion = region;
        final String effCond = cond;
        final Double effTemperature = temperature;
        final String effWind = textOf(entry.get("wind"));
        scheduleAfterCommit(() -> fireSideEffects(projectId, effRegion, effCond, effTemperature,
                effWind, oldWeatherJson, newWeatherJson, nowSecond));

        return new UnityEnvironmentResult("applied", cond, temperature,
                "环境上报已生效：「" + cond + "」（帧 weather_json 就地覆盖）");
    }

    /** 事务提交后异步联动（无事务时同步执行——对齐天气切换 scheduleAfterCommit 语义）。 */
    private void scheduleAfterCommit(Runnable task) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    executor.execute(() -> runSafe(task));
                }
            });
        } else {
            executor.execute(() -> runSafe(task));
        }
    }

    /** 提交后联动集合（SSE 推送独立异步最先提交 → 环境刺激 → 事件 → 润色；全部隔离失败不影响上报本身）。 */
    private void fireSideEffects(Long projectId, String region, String cond, Double temperature,
                                 String wind, String oldWeatherJson, String newWeatherJson, Long nowSecond) {
        // ② SSE weather 推送——独立异步任务**最先提交**（最高实时性：不排队在环境刺激/事件
        // 处理之后——onFrameChanged 含 DB 写与 AI 触发链，引擎大事务/感知重试风暴期间
        // 实测可阻塞 10s+，排队会连带延迟实时天气推送与 Unity 下行）
        if (sandboxSsePort != null) {
            executor.execute(() -> runSafe(
                    () -> pushWeather(projectId, region, cond, temperature, wind, nowSecond)));
        } else {
            log.warn("[Unity环境] sandboxSsePort 未装配，SSE weather 推送跳过: project={}", projectId);
        }
        // ① 环境刺激挂钩：帧天气变化 diff → NPC 感知（复用 onFrameChanged：帧指纹幂等）
        if (stimulusPort != null) {
            try {
                stimulusPort.onEnvironmentChanged(projectId, oldWeatherJson, newWeatherJson, nowSecond);
            } catch (Exception e) {
                log.warn("[Unity环境] 环境刺激挂钩失败（隔离继续）: project={} : {}", projectId, e.getMessage());
            }
        }
        // ③ 世界事件（重要度 2：仅可视化；NPC 反应唯一来源=环境刺激通道）
        try {
            Long userId = identityPort == null ? 1L : identityPort.currentUserId();
            eventPublishPort.publish(userId, projectId, new WorldEventCommand(
                    KIND_WEATHER,
                    SOURCE_WEATHER,
                    "global",
                    "天气变化：" + cond,
                    region + "天气由「" + blankTo(oldWeatherJson, "未知") + "」变为「" + cond + "」"
                            + (temperature != null ? "，气温约 " + temperature + "℃" : ""),
                    EVENT_IMPORTANCE,
                    nowSecond == null ? 0L : nowSecond / 3600L,
                    "unity-env:" + projectId + ":" + nowSecond + ":" + cond
                            + ":" + (System.nanoTime() % 100000L)));
        } catch (Exception e) {
            log.warn("[Unity环境] 世界事件发布失败（隔离继续）: project={} : {}", projectId, e.getMessage());
        }
        // ④ 环境描写 AI 润色预生成（异步零阻塞；预算内）
        try {
            environmentPort.warmupContext(projectId, nowSecond);
        } catch (Exception e) {
            log.warn("[Unity环境] 润色预生成失败（隔离继续）: project={} : {}", projectId, e.getMessage());
        }
    }

    /** 独立异步天气推送（fireSideEffects 最先提交；载荷同天气切换口径，SSE 与 Unity 下行同源）。 */
    private void pushWeather(Long projectId, String region, String cond, Double temperature,
                             String wind, Long nowSecond) {
        String season = Seasons.seasonOf(nowSecond);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("region", region);
        m.put("condition", cond);
        m.put("temperature", temperature);
        m.put("wind", wind);
        m.put("gameSecond", nowSecond);
        m.put("season", season);
        m.put("seasonName", Seasons.displayName(season));
        m.put("feelsLikeC", temperature == null ? null
                : Math.round((temperature + phaseOffset(nowSecond)) * 10.0) / 10.0);
        m.put("message", "天气变化：" + cond);
        m.put("source", SOURCE_WEATHER);
        sandboxSsePort.publish(projectId, SandboxSsePort.EVENT_WEATHER, toJson(m));
        log.info("[Unity环境] SSE weather 已推送: project={} region={} condition={} second={}",
                projectId, region, cond, nowSecond);
    }

    /** 时段体感修正（对齐 EnvironmentContextService.PHASE_FEELS_LIKE_OFFSET 口径）。 */
    private static int phaseOffset(Long gameSecond) {
        long s = gameSecond == null ? 0L : gameSecond;
        int hour = (int) Math.floorMod(s / 3600L, 24L);
        if (hour >= 20 || hour <= 5) {
            return -3;
        }
        if (hour >= 6 && hour <= 8) {
            return -1;
        }
        if (hour >= 17 && hour <= 19) {
            return -2;
        }
        return 0;
    }

    // ==================== 工具 ====================

    /** 解析 weather_json（非法/为空返回空 ObjectNode）。 */
    private ObjectNode parseWeather(String json) {
        try {
            if (json == null || json.isBlank()) {
                return objectMapper.createObjectNode();
            }
            JsonNode node = objectMapper.readTree(json);
            if (node != null && node.isObject()) {
                return (ObjectNode) node;
            }
            return objectMapper.createObjectNode();
        } catch (Exception e) {
            log.warn("[Unity环境] weather_json 解析失败，按空重建: {}", e.getMessage());
            return objectMapper.createObjectNode();
        }
    }

    private String toJson(Object node) {
        try {
            return objectMapper.writeValueAsString(node);
        } catch (Exception e) {
            throw new BizException(500, "天气序列化失败");
        }
    }

    private static String textOf(JsonNode n) {
        if (n == null || n.isNull() || !n.isTextual()) {
            return null;
        }
        String t = n.asText();
        return t == null || t.isBlank() ? null : t.trim();
    }

    private static String blankTo(String s, String def) {
        return s == null || s.isBlank() ? def : s;
    }

    private void runSafe(Runnable task) {
        try {
            task.run();
        } catch (Exception e) {
            log.warn("[Unity环境] 提交后联动任务失败（隔离继续）: {}", e.getMessage());
        }
    }

    /** 执行器关闭（应用退出释放虚拟线程池）。 */
    @PreDestroy
    void shutdown() {
        executor.shutdown();
    }

    /**
     * 环境上报处理结果（测试/日志断言用）。
     *
     * @param status 状态：invalid/no_frame/applied
     *
     * @param condition 生效天气文本（无效时为 null）
     *
     * @param temperature 生效气温（未上报时为 null）
     *
     * @param message 说明
     */
    public record UnityEnvironmentResult(String status, String condition, Double temperature, String message) {
        /** 便捷判断：是否生效 */
        public boolean applied() {
            return "applied".equals(status);
        }
    }
}
