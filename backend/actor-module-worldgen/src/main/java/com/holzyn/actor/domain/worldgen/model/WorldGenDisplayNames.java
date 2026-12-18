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
 * English display names of the built-in workflows and their nodes.
 *
 * <p>The definitions live in {@code worldgen/*.json} and in the workflow table, and both carry a
 * single Chinese name. An English interface used to show the workflow as
 * {@code 世界观生成（6 维 · 前3并行后3链式）} and every node as {@code 维度一：核心法则}, because those
 * strings arrive from the backend and the browser cannot translate them.</p>
 *
 * <p>The table sits here rather than in the definitions because the workflow table has no per-language
 * column, and a migration for four names would be a schema change for display text. Keys are stable
 * identifiers (workflow code, node id); anything missing falls back to the Chinese name already in
 * the database, so a newly added node still renders.</p>
 *
 * <p>Module: worldgen</p>
 */
public final class WorldGenDisplayNames {

    /** Workflow code to English name. */
    private static final Map<String, String> WORKFLOW_NAMES = Map.of(
            "worldgen_build_v1", "World building (six dimensions, three parallel then three chained)",
            "worldgen_build_daily_v1", "World building (daily life)",
            "worldgen_character_v1", "Cast and depth archives",
            "worldgen_story_plan_v1", "Story plan");

    /** Node id to English label, shared by every workflow because node ids are unique per definition. */
    private static final Map<String, String> NODE_LABELS = buildNodeLabels();

    private WorldGenDisplayNames() {
    }

    private static Map<String, String> buildNodeLabels() {
        Map<String, String> m = new LinkedHashMap<>();
        // World building (six dimensions)
        m.put("agent_corelaws", "Dimension 1: core laws");
        m.put("agent_spacetime", "Dimension 2: land and time");
        m.put("agent_society", "Dimension 3: power in society");
        m.put("agent_historyculture", "Dimension 4: history and custom");
        m.put("agent_existence", "Dimension 5: material basis");
        m.put("agent_information", "Dimension 6: information");
        m.put("script_checkpoint", "Checkpoint");
        m.put("script_render", "Render the world document");
        m.put("script_persist", "Map sections into the world setting");
        // Daily world variant
        m.put("agent_corepremise", "Dimension 1: core premise");
        m.put("agent_dailylife", "Dimension 2: people and trades");
        m.put("agent_space", "Dimension 3: land and time");
        m.put("agent_history", "Dimension 4: history and custom");
        m.put("script_persist_daily", "Map sections into the world setting");
        // Character workflow
        m.put("agent_roster", "Design the cast");
        m.put("agent_character_depth", "Depth archive per character");
        m.put("script_roster_checkpoint", "Cast checkpoint");
        m.put("script_persist_profiles", "Store the characters");
        // Story plan workflow
        m.put("agent_story_plan", "Plan the story");
        m.put("script_story_plan_persist", "Store the story plan");
        return Map.copyOf(m);
    }

    /**
     * Workflow name in the given language.
     *
     * @param language language to render in, null treated as Chinese
     *
     * @param code workflow code
     *
     * @param chineseName name stored with the definition
     *
     * @return the English name when it is known and English is asked for, otherwise the stored name
     */
    public static String workflowName(ContentLanguage language, String code, String chineseName) {
        if (language != ContentLanguage.EN_US) {
            return chineseName;
        }
        String english = code == null ? null : WORKFLOW_NAMES.get(code);
        return english == null ? chineseName : english;
    }

    /**
     * Node label in the given language.
     *
     * @param language language to render in, null treated as Chinese
     *
     * @param nodeId node identifier
     *
     * @param chineseLabel label stored with the definition
     *
     * @return the English label when it is known and English is asked for, otherwise the stored label
     */
    public static String nodeLabel(ContentLanguage language, String nodeId, String chineseLabel) {
        if (language != ContentLanguage.EN_US) {
            return chineseLabel;
        }
        String english = nodeId == null ? null : NODE_LABELS.get(nodeId);
        return english == null ? chineseLabel : english;
    }
}
