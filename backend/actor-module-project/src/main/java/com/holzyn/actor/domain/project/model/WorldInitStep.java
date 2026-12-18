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

package com.holzyn.actor.domain.project.model;

import java.util.Optional;

/**
 * World initialisation steps. The enum order is the execution order and the only place that defines it.
 *
 * A single table is the point: the wizard rail, the backend gate and the status rows all have to agree on
 * what step N is, whether it is required and whether it can be skipped. Three copies drift apart silently,
 * because nothing tests their agreement, and adding a step turns into three edits.
 *
 * Required steps decide whether the world can run at all; a world missing one of them is an empty shell, so
 * an unfinished required step means "not initialised". Optional steps may be missing, the world still runs,
 * and the user may skip them explicitly.
 *
 * Gate rule: before step N runs, every required step with a lower index must be done. Optional steps never
 * gate, otherwise skipping the family step would block world time forever.
 *
 * Module: domain/project (project and world initialisation).
 */
public enum WorldInitStep {

    /** Worldview: everything the world runs on is derived from it, so it comes first. */
    WORLDVIEW("worldview", "世界观设定", "World setting", true, 1,
            "编辑并保存世界观设定（核心字段与自由文本）。这是后续所有步骤的唯一输入源。",
            "Edit and save the world setting (core fields and free text). Every later step reads it."),

    /** Locations: structured places extracted from the geography section; maps and homes depend on them. */
    LOCATIONS("locations", "世界观地点", "World places", true, 2,
            "根据世界观「地理设定」由 AI 提取结构化地点并入库（需要先完成第 1 步）。",
            "The model extracts structured places from the geography section (requires step 1)."),

    /** Cast: roster, relation web and per-character depth in one task, so the three cannot half-land. */
    CAST("cast", "角色阵容与关系网", "Cast and relations", true, 3,
            "由 AI 生成核心角色阵容与彼此的关系网（每位核心角色 2–4 条关系，并列出需要补位的附属角色），"
                    + "随后写入逐角色深度档案；已有角色时跳过，不覆盖手工建的角色。",
            "The model designs the core cast and how they relate (two to four relations each, plus the"
                    + " supporting roles that fill the gaps), then writes a depth archive per character."
                    + " Existing characters are skipped, never overwritten."),

    /** Character cards: the eleven-dimension profile the decision layer reads. */
    CHARACTERS("characters", "角色卡", "Character cards", true, 4,
            "为项目内角色生成结构化角色档案（11 维）。没有角色时请先在角色页创建角色。",
            "Generate the structured eleven-dimension profile of every character. Create characters first"
                    + " when the world has none."),

    /** Residents: fill the open relation slots first, then add residents that bring new relations. */
    NPCS("npcs", "普通居民（补位）", "Residents", true, 5,
            "先按关系网留下的空位补生成居民，再生成带新关系的居民；需要先有地点与角色卡。",
            "Residents are generated into the gaps the relation web left open, then more residents that"
                    + " add relations of their own. Requires places and character cards."),

    /** Relations: write the designed edges, then validate the whole topology and fix what can be fixed. */
    RELATIONS("relations", "关系校验与落边", "Relation check", true, 6,
            "把关系网与补位得到的关系写成关系边，再按关系目录校验整张拓扑（端点、每人上限、年龄带、"
                    + "阵容内禁列、补位覆盖），能改的当场改，改不了的写进日志。",
            "Writes the designed relations as edges, then validates the whole topology against the relation"
                    + " catalogue (endpoints, per-person limits, age bands, roles that must not be listed,"
                    + " gap coverage). What can be fixed is fixed, the rest is logged."),

    /** Family: archive only. Kinship edges are owned by the relation web and the resident fill step. */
    FAMILY("family", "家族与基因", "Family and genes", false, 7,
            "降级为基因建档：只补性别/年龄/阶段并建立基因档案，不再按姓氏聚户，也不新建婚姻与亲子关系"
                    + "（可选，缺了不影响世界运行）。",
            "Reduced to a genetic record: sex, age and life stage are filled in and a genome is stored."
                    + " Households are no longer grouped by surname and no marriage or parentage edge is"
                    + " created. Optional; the world runs without it."),

    /** Map: one dwelling per person, because the world has no household structure to group by. */
    WORLD_MAP("world_map", "世界地图与住所", "World map and homes", false, 8,
            "生成世界地图区域，并按人分配住所（不再按户同居共宅；可选，AI 不可用时自动走机制兜底）。",
            "Generates the map regions and gives every person a dwelling (no shared households; optional,"
                    + " falls back to the mechanical path when the model is unavailable)."),

    /** World time: the clock is where the engine starts advancing, so it must be set. */
    WORLD_TIME("world_time", "世界时间", "World time", true, 9,
            "根据历史脉络与时代背景推断当前世界历时间并设置（不从零开始）。",
            "Infers the current world date from the history and era sections and sets it. The world does"
                    + " not start at year one."),

    /** Macro template: optional, and absent entirely in world modes that do not use one. */
    MACRO("macro", "宏观社会模板", "Macro template", false, 10,
            "推导宏观社会模板并落 init 快照（可选；仪表盘宏观视图依赖它）。",
            "Derives the macro social template and stores the init snapshot (optional; the dashboard macro"
                    + " view reads it)."),

    /** Knowledge: vectorised world setting and character knowledge cards. */
    KNOWLEDGE("knowledge", "知识向量化", "Knowledge index", false, 11,
            "把世界观设定与角色知识卡同步为知识文档并向量化（可选；未配置向量服务会自动降级）。",
            "Syncs the world setting and the character knowledge cards into knowledge documents and"
                    + " vectorises them (optional; degrades when no embedding model is configured).");

    /** Step code, stored in actor_world_init_step.step_code and shared with the interface. */
    private final String code;

    /** Label shown in the wizard rail and in logs. */
    private final String label;

    /** English label, used when the world or the interface is English. */
    private final String labelEn;

    /** True when an unfinished step means the world is not initialised. */
    private final boolean required;

    /** Execution order, 1-based and strictly increasing; drives both the gate and the display order. */
    private final int index;

    /** Guidance shown in the wizard panel of the current step. */
    private final String desc;

    /** English guidance, used when the world or the interface is English. */
    private final String descEn;

    WorldInitStep(String code, String label, String labelEn, boolean required, int index, String desc,
                  String descEn) {
        this.code = code;
        this.label = label;
        this.labelEn = labelEn;
        this.required = required;
        this.index = index;
        this.desc = desc;
        this.descEn = descEn;
    }

    public String code() {
        return code;
    }

    public String label() {
        return label;
    }

    /**
     * Label in the given language.
     *
     * @param language world or interface language, null treated as the default
     *
     * @return English label for {@code en-US}, the Chinese label otherwise
     */
    public String label(com.holzyn.actor.shared.view.ContentLanguage language) {
        return language == com.holzyn.actor.shared.view.ContentLanguage.EN_US ? labelEn : label;
    }

    public boolean required() {
        return required;
    }

    public int index() {
        return index;
    }

    public String desc() {
        return desc;
    }

    /**
     * Guidance in the given language.
     *
     * @param language world or interface language, null treated as the default
     *
     * @return English guidance for {@code en-US}, the Chinese guidance otherwise
     */
    public String desc(com.holzyn.actor.shared.view.ContentLanguage language) {
        return language == com.holzyn.actor.shared.view.ContentLanguage.EN_US ? descEn : desc;
    }

    /**
     * Resolves a step by code.
     *
     * @param code step code, case-insensitive and trimmed
     *
     * @return the step, or empty when the code is unknown
     */
    public static Optional<WorldInitStep> of(String code) {
        if (code == null) {
            return Optional.empty();
        }
        String normalized = code.trim().toLowerCase(java.util.Locale.ROOT);
        for (WorldInitStep step : values()) {
            if (step.code.equals(normalized)) {
                return Optional.of(step);
            }
        }
        return Optional.empty();
    }

    /**
     * Whether this step is listed in the given world mode.
     *
     * Daily worlds have no macro template, so the step is hidden rather than shown as skipped: there is no
     * choice to make, and showing one only makes the user think they missed a step.
     *
     * @param mode world mode, null treated as a normal world
     *
     * @return true when the mode needs this step
     */
    public boolean visibleIn(com.holzyn.actor.shared.view.WorldMode mode) {
        if (this == MACRO) {
            return mode == null || !mode.skipsMacroTemplate();
        }
        return true;
    }

    /**
     * Number of steps listed in the given mode; the interface progress denominator and init_total share it.
     *
     * @param mode world mode, null treated as a normal world
     *
     * @return visible step count
     */
    public static int visibleCount(com.holzyn.actor.shared.view.WorldMode mode) {
        int n = 0;
        for (WorldInitStep step : values()) {
            if (step.visibleIn(mode)) {
                n++;
            }
        }
        return n;
    }

    /** Total number of steps; the interface progress denominator and init_total share it. */
    public static int total() {
        return values().length;
    }
}
