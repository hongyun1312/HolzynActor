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

import com.holzyn.actor.shared.view.ContentLanguage;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Labels used when the six generated dimensions are assembled into the stored world-setting text.
 *
 * <p>The dimension JSON is written by the model in the world's content language, but every heading,
 * table column and separator around it used to be a Chinese literal in the assembler. An English
 * world therefore ended up with English prose under Chinese headings ({@code ### 力量体系}), which
 * then travelled into every downstream prompt that reads the setting. One table here holds both
 * spellings so a language is a lookup, not a second assembler.</p>
 *
 * <p>Keys are stable identifiers, not display text: renaming an English label never renames a JSON
 * field. Unknown keys fall back to themselves so a newly added dimension still renders.</p>
 *
 * <p>Module: worldgen</p>
 */
public final class WorldGenLabels {

    /**
     * Key, Chinese label, English label — the single source for both languages.
     *
     * <p>Dimension keys ({@code core_laws} …) and section keys share this table because the
     * assembler looks both up through {@link #label(String)}.</p>
     */
    private static final String[][] TABLE = {
            // dimensions
            {"core_laws", "核心法则", "Core laws"},
            {"space_time", "时空地理", "Land and time"},
            {"society", "社会权力", "Power in society"},
            {"daily_life", "人际与营生", "People and trades"},
            {"history_culture", "历史文化", "History and custom"},
            {"existence", "存在基础", "Material basis"},
            {"information", "信息传播", "Information"},
            // core_laws sections
            {"power_system", "力量体系", "Power system"},
            {"axioms", "公理铁律", "Axioms"},
            {"taboos", "禁忌", "Taboos"},
            {"power_manifestation", "力量显化", "How power shows"},
            {"common_sense", "生活常识", "Common sense"},
            {"rules", "这地方认的规矩", "Rules people here keep"},
            {"rhythm", "一天的节奏", "The rhythm of a day"},
            // space_time sections
            {"world_layout", "世界格局", "World layout"},
            {"key_locations", "关键地点", "Key places"},
            {"ecology", "生态", "Ecology"},
            {"environment_texture", "环境质感", "How the place feels"},
            // society sections
            {"races", "种族", "Peoples"},
            {"class_structure", "阶层结构", "Classes"},
            {"political_system", "政治制度", "How it is governed"},
            {"forces", "势力", "Factions"},
            {"force_relations", "势力关系", "Faction relations"},
            {"power_visibility", "权力的日常可见性", "Power as people see it"},
            // daily_life sections
            {"household", "家庭结构", "Households"},
            {"neighbors", "街坊构成", "Neighbours"},
            {"trades", "营生", "Trades"},
            {"crafts", "手艺", "Crafts"},
            {"daily_route", "日常动线", "Daily rounds"},
            {"manners", "待人接物的规矩", "Manners"},
            // history_culture sections
            {"customs", "风俗习惯", "Customs"},
            {"festivals", "节庆", "Festivals"},
            {"food_and_talk", "口味与说话", "Food and speech"},
            {"economy", "经济", "Economy"},
            {"economy_daily", "营生与物价", "Prices and livelihood"},
            {"religions", "宗教", "Religion"},
            {"daily_slice", "日常切片", "A slice of ordinary life"},
            {"major_events", "重大事件", "Turning points"},
            // existence sections
            {"calendar", "历法", "Calendar"},
            {"lifespan", "寿命与衰老", "Lifespan and ageing"},
            {"death", "死亡", "Death"},
            {"disease_and_birth", "疾病与生育", "Illness and birth"},
            {"daily_supplies", "日常物资", "Daily provisions"},
            {"comfort", "日常的舒适", "Everyday comfort"},
            // information sections
            {"info_speed", "消息传得多快", "How fast news travels"},
            {"knowledge_medium", "靠什么传", "What carries it"},
            {"info_barriers", "谁的话可信", "Whose word counts"},
            {"rumor_and_truth", "谣言与真相", "Rumour and truth"},
            // free-text headings
            {"core_premise", "核心定调", "Core premise"},
            // dimension headings inside the free-text section keep their Chinese ordinal
            {"free.existence", "五、存在基础", "5. Material basis"},
            {"free.information", "六、信息传播", "6. Information"},
            // table columns
            {"col.name", "名称", "Name"},
            {"col.content", "内容", "Content"},
            {"col.reason", "缘由", "Why"},
            {"col.statement", "陈述", "Statement"},
            {"col.cost", "代价", "Cost"},
            {"col.boundary", "边界", "Limit"},
            {"col.enforcement", "执行", "Enforced by"},
            {"col.terrain", "地形", "Terrain"},
            {"col.feature", "特征", "Feature"},
            {"col.risk", "风险", "Risk"},
            {"col.control", "控制势力", "Held by"},
            {"col.population", "人口", "People"},
            {"col.status", "社会地位", "Standing"},
            {"col.type", "类型", "Type"},
            {"col.base", "权力根基", "Base of power"},
            {"col.goals", "目标", "Goals"},
            {"col.methods", "手段", "Means"},
            {"col.source", "来源", "From"},
            {"col.target", "目标", "To"},
            {"col.relation", "关系", "Relation"},
            {"col.tension", "张力点", "Friction"},
            {"col.who", "谁在做", "Who"},
            {"col.where", "在哪", "Where"},
            {"col.since", "什么时候", "Since when"},
            {"col.when", "时间", "When"},
            {"col.how", "怎么过", "How"},
            {"col.belief", "核心信条", "Core belief"},
            {"col.followers", "信徒范围", "Followers"},
            {"col.event", "事件", "Event"},
            {"col.era", "时代", "Era"},
            {"col.impact", "持久影响", "Lasting effect"},
    };

    /** Chinese bundle: the historical rendering, kept byte-identical for every zh world. */
    public static final WorldGenLabels CHINESE = new WorldGenLabels("zh-CN", "：", "；", 1);

    /** English bundle: same structure, English headings and columns. */
    public static final WorldGenLabels ENGLISH = new WorldGenLabels("en-US", ": ", "; ", 2);

    private final String language;

    /** Separator between a label and its value, matching the language's punctuation. */
    private final String separator;

    /** Separator between two label-value pairs on one line. */
    private final String pairSeparator;

    /** Column of this language inside a {@link #TABLE} row. */
    private final int column;

    /** Resolved labels, built once per bundle. */
    private final Map<String, String> labels;

    private WorldGenLabels(String language, String separator, String pairSeparator, int column) {
        this.language = language;
        this.separator = separator;
        this.pairSeparator = pairSeparator;
        this.column = column;
        Map<String, String> map = new LinkedHashMap<>();
        for (String[] row : TABLE) {
            map.put(row[0], row[column]);
        }
        this.labels = Map.copyOf(map);
    }

    /**
     * Pick the bundle for a content language.
     *
     * <p>Unknown or blank input resolves to Chinese, matching {@link ContentLanguage#DEFAULT}: a world
     * generated before the language input existed must keep rendering exactly as it did.</p>
     *
     * @param contentLanguage language code, English label or null
     *
     * @return bundle for that language (never null)
     */
    public static WorldGenLabels of(String contentLanguage) {
        return ContentLanguage.find(contentLanguage).orElse(ContentLanguage.DEFAULT) == ContentLanguage.EN_US
                ? ENGLISH
                : CHINESE;
    }

    /**
     * Label for a stable key.
     *
     * @param key dimension / section / column key
     *
     * @return localised label, or the key itself when the table has no such entry
     */
    public String label(String key) {
        return labels.getOrDefault(key, key);
    }

    /**
     * Separator to place between a label and its value.
     *
     * @return full-width colon for Chinese, colon plus space for English
     */
    public String separator() {
        return separator;
    }

    /**
     * Separator to place between two label-value pairs on one line.
     *
     * @return full-width semicolon for Chinese, semicolon plus space for English
     */
    public String pairSeparator() {
        return pairSeparator;
    }

    /**
     * Language code this bundle renders.
     *
     * @return {@code zh-CN} or {@code en-US}
     */
    public String language() {
        return language;
    }
}
