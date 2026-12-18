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

package com.holzyn.actor.domain.worldgen.model;

import com.holzyn.actor.shared.view.WorldMode;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 世界观生成维度常量与映射。
 *
 * <p>职责：集中维护两套世界观构建维度（正常版六维 / 日常版六维）、链式顺序、中文标签，
 * 以及 build 工作流 Agent 语义名（agents.json 的 agentType，如 {@code novel-worldbuilder-corelaws}）
 * 到维度键的映射——真实 Agent 执行器（Schema 校验维度键）、落库映射服务、合并渲染器共用，
 * 避免口径分裂。</p>
 *
 * <p><b>为什么按世界模式分档而不是共用六维</b>：正常版的第三维是「社会权力（种族/阶层/势力/权力格局）」，
 * 日常版要的恰恰是它的反面——家庭、街坊、营生与日常动线。把两者硬塞进同一个维度键，
 * 提示词与落库映射里就必然出现「日常世界也要写势力」的分支，而分支正是越界的入口。
 * 分档后日常版根本不存在 {@code society} 这个维度键，落库也没有可写的势力分节。</p>
 *
 * <p>说明：Agent 语义名末段为「corelaws/spacetime/historyculture」（无下划线），而产物维度键
 * 带下划线（core_laws/space_time/history_culture），不可用字符串切分推导，必须显式映射。</p>
 */
public final class WorldGenDimensions {

    private WorldGenDimensions() {
    }

    /** 正常版六维链式生成顺序 */
    public static final List<String> ORDER = List.of(
            "core_laws", "space_time", "society", "history_culture", "existence", "information");

    /** 日常版六维链式生成顺序（第三维换成「人际与营生」） */
    public static final List<String> DAILY_ORDER = List.of(
            "core_laws", "space_time", "daily_life", "history_culture", "existence", "information");

    /** 维度键 → 中文标签（前端预览/日志展示；LinkedHashMap 保证链式生成顺序，勿用 Map.of 无序） */
    public static final Map<String, String> LABELS = new java.util.LinkedHashMap<>();
    static {
        LABELS.put("core_laws", "核心法则");
        LABELS.put("space_time", "时空地理");
        LABELS.put("society", "社会权力");
        LABELS.put("history_culture", "历史文化");
        LABELS.put("existence", "存在基础");
        LABELS.put("information", "信息传播");
    }

    /** 日常版维度键 → 中文标签 */
    public static final Map<String, String> DAILY_LABELS = new java.util.LinkedHashMap<>();
    static {
        DAILY_LABELS.put("core_laws", "核心法则");
        DAILY_LABELS.put("space_time", "时空地理");
        DAILY_LABELS.put("daily_life", "人际与营生");
        DAILY_LABELS.put("history_culture", "历史文化");
        DAILY_LABELS.put("existence", "存在基础");
        DAILY_LABELS.put("information", "信息传播");
    }

    /** build 工作流 Agent 语义名 → 维度键（显式映射，见类注释） */
    public static final Map<String, String> AGENT_TYPE_TO_DIM_KEY = Map.of(
            "novel-worldbuilder-corelaws", "core_laws",
            "novel-worldbuilder-spacetime", "space_time",
            "novel-worldbuilder-society", "society",
            "novel-worldbuilder-historyculture", "history_culture",
            "novel-worldbuilder-existence", "existence",
            "novel-worldbuilder-information", "information");

    /** 日常版 build 工作流 Agent 语义名 → 维度键（第三维是营生而不是权力） */
    public static final Map<String, String> DAILY_AGENT_TYPE_TO_DIM_KEY = Map.of(
            "novel-worldbuilder-corelaws", "core_laws",
            "novel-worldbuilder-spacetime", "space_time",
            "novel-worldbuilder-dailylife", "daily_life",
            "novel-worldbuilder-historyculture", "history_culture",
            "novel-worldbuilder-existence", "existence",
            "novel-worldbuilder-information", "information");

    /** 日常版工作流编码（与 {@code WorldGenWorkflowSeeder.CODE_BUILD_DAILY_V1} 同源值） */
    private static final String CODE_BUILD_DAILY = "worldgen_build_daily_v1";

    /**
     * 由工作流编码判断维度档。
     *
     * @param workflowCode 工作流编码（可空）
     *
     * @return 世界模式档（未知按正常）
     */
    public static WorldMode profileOf(String workflowCode) {
        return CODE_BUILD_DAILY.equals(workflowCode) ? WorldMode.DAILY : WorldMode.NORMAL;
    }

    /**
     * 某模式下的维度顺序。
     *
     * @param mode 世界模式（可空按正常）
     *
     * @return 维度键顺序（不可变）
     */
    public static List<String> orderOf(WorldMode mode) {
        return mode == WorldMode.DAILY ? DAILY_ORDER : ORDER;
    }

    /**
     * 某模式下的维度标签表（顺序即渲染与预览顺序）。
     *
     * @param mode 世界模式（可空按正常）
     *
     * @return 维度键 → 中文标签（不可变）
     */
    public static Map<String, String> labelsOf(WorldMode mode) {
        if (mode != WorldMode.DAILY) {
            return LABELS;
        }
        Map<String, String> ordered = new LinkedHashMap<>();
        for (String key : DAILY_ORDER) {
            ordered.put(key, DAILY_LABELS.getOrDefault(key, key));
        }
        return java.util.Collections.unmodifiableMap(ordered);
    }

    /**
     * 由 Agent 语义名解析维度键（未命中返回 null）。
     *
     * @param agentType Agent 语义名（如 novel-worldbuilder-corelaws）
     *
     * @return 维度键（core_laws/...）或 null
     */
    public static String dimKeyOf(String agentType) {
        if (agentType == null) {
            return null;
        }
        String daily = DAILY_AGENT_TYPE_TO_DIM_KEY.get(agentType);
        return daily != null ? daily : AGENT_TYPE_TO_DIM_KEY.get(agentType);
    }

    /**
     * 判断维度键是否属于构建集（两档并集）。
     *
     * @param dimKey 维度键
     *
     * @return true=是
     */
    public static boolean isBuildDimension(String dimKey) {
        return LABELS.containsKey(dimKey) || DAILY_LABELS.containsKey(dimKey);
    }

    /**
     * 判断维度键是否属于某模式的构建集。
     *
     * @param dimKey 维度键
     *
     * @param mode   世界模式（可空按正常）
     *
     * @return true=属于该模式
     */
    public static boolean isBuildDimension(String dimKey, WorldMode mode) {
        return labelsOf(mode).containsKey(dimKey);
    }
}
