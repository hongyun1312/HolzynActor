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

package com.holzyn.actor.shared.dto.world;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 世界帧结构化快照（剩余次批：从 {@code WorldFrameParse.FrameJson} 上收到契约层）。
 *
 * <p><b>谁产出</b>：world 的世界帧解析/读取（{@code WorldFrameParse} + {@code WorldFramePort}）。
 * <b>谁消费</b>：agent 的环境刺激（帧 diff → NPC 可感知变化）、unity 的帧变更上报适配器。</p>
 *
 * <p><b>为什么整棵树都搬上来</b>：帧 diff 需要逐段比较天气/宏观事件/信息包/环境变化——
 * 消费方读的是<b>结构</b>，不是某一列。只搬一个「摘要字符串」会让 diff 逻辑留在生产方，
 * 而 diff 的语义（哪些变化值得惊动 NPC）属于刺激侧，不属于帧生产侧。</p>
 *
 * <p><b>为什么 {@code weather} 是 {@code Map} 而不是列表</b>：天气按区域键（区域名）索引，
 * diff 时按键对齐两个快照；换成列表会让每次 diff 都先建一次索引。这是<b>字段</b>而不是端口签名，
 * 契约禁则（{@code ContractGuardTest} 的「签名禁 Map」）约束的是方法参数。</p>
 *
 * @param gameDay 帧所属游戏日
 *
 * @param weather 区域 → 天气条目（可空 Map）
 *
 * @param macroEvents 宏观事件（可空列表）
 *
 * @param infoPackages 信息包（可空列表）
 *
 * @param environmentChanges 环境变化（可空列表）
 *
 * @param previousDaySummary 前日摘要（可空）
 *
 * @param ongoingEvents 进行中事件（可空列表）
 */
public record WorldFrameSnapshot(
        Long gameDay,
        Map<String, WeatherEntry> weather,
        List<MacroEvent> macroEvents,
        List<InfoPackage> infoPackages,
        List<EnvChange> environmentChanges,
        String previousDaySummary,
        List<OngoingEvent> ongoingEvents
) {

    /**
     * 空帧（所有集合为空）。
     *
     * @param gameDay 帧所属游戏日
     *
     * @return 空帧
     */
    public static WorldFrameSnapshot empty(Long gameDay) {
        return new WorldFrameSnapshot(gameDay, new LinkedHashMap<>(), new ArrayList<>(), new ArrayList<>(),
                new ArrayList<>(), null, new ArrayList<>());
    }

    /**
     * 天气条目（按区域键）。
     *
     * @param condition 天气状况（晴/雨/雪…）
     *
     * @param temperature 温度（可空）
     *
     * @param wind 风向（可空）
     */
    public record WeatherEntry(String condition, Double temperature, String wind) {
    }

    /**
     * 宏观事件。
     *
     * @param eventId 事件 ID（AI 生成，可空）
     *
     * @param type 类型
     *
     * @param location 发生地点（可空）
     *
     * @param severity 严重度 1~5
     *
     * @param summary 摘要（非空）
     *
     * @param startDay 起始游戏日（可空）
     *
     * @param durationDays 持续天数（可空）
     *
     * @param affectedArea 影响区域（可空列表）
     */
    public record MacroEvent(String eventId, String type, String location, int severity, String summary,
                             Long startDay, Long durationDays, List<String> affectedArea) {
    }

    /**
     * 信息包。
     *
     * @param infoId 信息 ID（可空）
     *
     * @param origin 来源
     *
     * @param content 内容
     *
     * @param reliability 可信度（可空）
     *
     * @param spreadChannels 传播渠道（可空列表）
     *
     * @param spreadSpeedDaysPerKm 传播速度（天/公里，可空）
     *
     * @param validUntilDay 有效期至（游戏日，可空）
     *
     * @param distortionRules 失真规则（可空列表）
     *
     * @param visibilityCondition 可见条件（可空）
     */
    public record InfoPackage(String infoId, String origin, String content, Double reliability,
                              List<String> spreadChannels, Double spreadSpeedDaysPerKm, Long validUntilDay,
                              List<String> distortionRules, VisibilityCondition visibilityCondition) {
    }

    /**
     * 社会层过滤条件。
     *
     * @param profession 职业白名单（可空列表）
     *
     * @param affiliation 归属白名单（可空列表）
     *
     * @param location 地点白名单（可空列表）
     */
    public record VisibilityCondition(List<String> profession, List<String> affiliation, List<String> location) {
    }

    /**
     * 环境变化。
     *
     * @param scene 场景
     *
     * @param change 变化描述
     *
     * @param effect 影响（可空）
     */
    public record EnvChange(String scene, String change, String effect) {
    }

    /**
     * 进行中事件。
     *
     * @param type 类型
     *
     * @param location 地点（可空）
     *
     * @param summary 摘要
     *
     * @param startDay 起始游戏日（可空）
     */
    public record OngoingEvent(String type, String location, String summary, Long startDay) {
    }
}
