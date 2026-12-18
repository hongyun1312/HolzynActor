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

package com.holzyn.actor.domain.worldgen.service;

import com.holzyn.actor.shared.dto.project.WorldIndexView;
import com.holzyn.actor.shared.dto.world.WorldLocationCommand;
import com.holzyn.actor.shared.dto.world.WorldLocationView;
import com.holzyn.actor.shared.dto.world.WorldSettingCommand;
import com.holzyn.actor.shared.dto.world.WorldSettingView;
import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.shared.port.project.ProjectPort;
import com.holzyn.actor.shared.port.TraceContextPort;
import com.holzyn.actor.shared.port.worldgen.WorldSeedPort;
import com.holzyn.actor.shared.view.WorldMode;
import com.holzyn.actor.shared.util.WorldProfile;
import com.holzyn.actor.domain.worldgen.entity.ActorWorldgenNodeAttempt;
import com.holzyn.actor.domain.worldgen.entity.ActorWorldgenTask;
import com.holzyn.actor.domain.worldgen.entity.ActorWorldgenWorkflow;
import com.holzyn.actor.domain.worldgen.model.WorkflowDefinition;
import com.holzyn.actor.domain.worldgen.model.WorkflowNode;
import com.holzyn.actor.domain.worldgen.model.WorldGenDimensions;
import com.holzyn.actor.domain.worldgen.model.WorldGenLabels;
import com.holzyn.actor.domain.worldgen.model.WorldGenStatus;
import com.holzyn.actor.domain.worldgen.model.WorldGenStepType;
import com.holzyn.actor.domain.worldgen.repository.ActorWorldgenNodeAttemptRepository;
import com.holzyn.actor.domain.worldgen.repository.ActorWorldgenTaskRepository;
import com.holzyn.actor.domain.worldgen.repository.ActorWorldgenWorkflowRepository;
import com.holzyn.actor.domain.worldgen.vo.WorldGenPreviewVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import com.holzyn.actor.domain.worldgen.service.WorldGenDefinitionParser;
import com.holzyn.actor.domain.worldgen.service.WorldGenRenderer;
import com.holzyn.actor.domain.worldgen.service.WorldGenSchemaValidator;

/**
 * Maps the six generated dimensions onto the stored world setting.
 *
 * <p>The build workflow produces six dimension payloads; this service turns them into
 * {@code actor_world_setting} sections (core_laws to magicSystem, space_time to geography plus the
 * location table, the third dimension to factions, history_culture to culture and history,
 * existence and information to freeText) and into {@code actor_world_location} rows (key_locations,
 * normalised). Three entry points:</p>
 *
 * <ul>
 * <li><b>preview</b> — parse and map the six payloads into {@link WorldGenPreviewVO} and write
 * nothing, so the task can stop at "review the result";</li>
 * <li><b>confirm</b> — persist the sections (versioned overwrite, unchanged semantics) and merge the
 * locations by name; only this path writes, so a stale preview can never silently replace a world;</li>
 * <li><b>script node output</b> — the persist_to_world_setting node serialises preview into its node
 * output; confirmation stays a user action.</li>
 * </ul>
 *
 * <p>The mapping forks on the workflow's dimension profile: the normal profile's third dimension is
 * power in society and lands in the faction section, while the daily profile's is people and trades
 * and lands in culture, leaving factions empty. The mode comes from the project index snapshot, never
 * from the task inputs — the caller cannot change what kind of world this is.</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WorldGenPersistService {

    /**
     * Dimension labels of a workflow (their order is the preview and assembly order).
     *
     * <p>The two profiles differ: the daily profile's third dimension is people and trades, so it has
     * no power in society and nothing to write into the faction section. These labels are Chinese on
     * purpose — they are used for the UI and for operator-facing error messages, while the text
     * assembled for the world goes through {@link WorldGenLabels}.</p>
     *
     * @param workflowCode workflow code
     *
     * @return dimension key to Chinese label, in stable order
     */
    static Map<String, String> dimensionLabelsOf(String workflowCode) {
        return WorldGenDimensions.labelsOf(WorldGenDimensions.profileOf(workflowCode));
    }

    /** freeText section cap, matching WorldSettingDTO's size limit; assembly truncates to it. */
    private static final int FREE_TEXT_MAX = 5000;

    /** Static parser (Jackson 3 / tools.jackson). */
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final ActorWorldgenTaskRepository taskRepository;
    private final ActorWorldgenWorkflowRepository workflowRepository;
    private final ActorWorldgenNodeAttemptRepository attemptRepository;
    private final WorldGenDefinitionParser definitionParser;
    private final WorldSeedPort worldSeedPort;
    private final ProjectPort projectPort;
    private final TraceContextPort traceContextPort;
    private final com.holzyn.actor.shared.port.project.WorldLifecyclePort worldLifecyclePort;

    // ==================== preview (writes nothing) ====================

    /**
     * Six dimension payloads to section and location preview; used by the UI and by the script node.
     *
     * @param taskId task id
     *
     * @return preview (dimensions, mapped sections, location candidates)
     */
    public WorldGenPreviewVO preview(Long taskId) {
        ActorWorldgenTask task = requireTask(taskId);
        WorkflowDefinition def = requireDefinition(task);
        Map<String, JsonNode> dims = collectDimensionOutputs(taskId, def);
        return buildPreview(task, def, dims);
    }

    // ==================== confirm (persists) ====================

    /**
     * Persist a confirmed preview: the world-setting sections (versioned overwrite, unchanged
     * semantics) and the renamed-merged location rows.
     *
     * @param taskId task id
     *
     * @return persisted sections plus the number of locations added and candidates seen
     */
    @Transactional
    public Map<String, Object> confirm(Long taskId) {
        ActorWorldgenTask task = requireTask(taskId);
        WorkflowDefinition def = requireDefinition(task);
        Map<String, JsonNode> dims = collectDimensionOutputs(taskId, def);
        WorldGenPreviewVO preview = buildPreview(task, def, dims);

        long start = System.currentTimeMillis();
        // The sections are versioned: a new version is written only when the content changed, so the
        // history survives. Genre is narrowed to the eight allowed labels by the world-side adapter
        // (the model may say anything; what reaches the table must be one of them), and the world
        // mode comes from the project index rather than the task inputs because it is a property of
        // the world fixed at creation time — saveSetting applies "existing value wins" on top.
        WorldIndexView index = projectPort.worldIndexOf(task.getProjectId());
        String worldMode = index == null || index.worldMode() == null || index.worldMode().isBlank()
                ? WorldMode.NORMAL.code()
                : WorldMode.ofCode(index.worldMode()).code();
        WorldSettingView saved = worldSeedPort.saveSetting(new WorldSettingCommand(
                task.getProjectId(),
                truncate(preview.getSections().get("name"), 100),
                preview.getSections().get("genre"),
                worldMode,
                contentLanguageOf(task),
                truncate(preview.getSections().get("era"), 50),
                preview.getSections().get("geography"),
                preview.getSections().get("factions"),
                preview.getSections().get("magicSystem"),
                preview.getSections().get("culture"),
                preview.getSections().get("history"),
                truncate(preview.getSections().get("freeText"), FREE_TEXT_MAX),
                taskId));

        // Locations are merged by normalised name, so re-confirming the same task adds nothing.
        int added = mergeLocations(task.getProjectId(), preview.getLocations());

        // Confirmation is not an AI step but still joins the task's trace, so the persist cost shows
        // up next to the node chain that produced it.
        long finalStart = start;
        traceContextPort.inTrace(String.valueOf(taskId), () ->
                traceContextPort.recordStep(task.getProjectId(), "worldgen", "persist",
                        "6 维映射落库：分节 " + preview.getSections().size() + " 字段，地点新增 " + added + " 个",
                        System.currentTimeMillis() - finalStart));

        // The saved setting carries the narrowed genre, but the world-side save cannot reach the
        // registry: without this the gallery card of a wizard-created world has no genre at all until
        // its first init run or a settings save. Last write of the method, so a failure above rolls
        // the setting back without leaving a genre that points at nothing.
        if (saved != null) {
            worldLifecyclePort.recordClassification(task.getProjectId(), saved.genre(), saved.worldMode());
        }

        log.info("[worldgen] 确认落库完成：task={}, project={}, 地点新增={}，耗时 {}ms",
                taskId, task.getProjectId(), added, System.currentTimeMillis() - start);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("taskId", taskId);
        out.put("projectId", task.getProjectId());
        out.put("sections", preview.getSections());
        out.put("locationAdded", added);
        out.put("locationCandidates", preview.getLocations().size());
        return out;
    }

    // ==================== internals ====================

    /**
     * Latest successful payload of each of the six dimension nodes; preview and confirm both need all
     * six, so a missing one is a 400 rather than a partial section set.
     *
     * @param taskId task id
     *
     * @param def workflow definition
     *
     * @return dimension key to payload
     */
    private Map<String, JsonNode> collectDimensionOutputs(Long taskId, WorkflowDefinition def) {
        Map<String, String> labels = dimensionLabelsOf(def.getCode());
        Map<String, JsonNode> dims = new LinkedHashMap<>();
        List<ActorWorldgenNodeAttempt> attempts = attemptRepository.findByTaskIdOrderByIdAsc(taskId);
        Map<String, ActorWorldgenNodeAttempt> latestByNode = new LinkedHashMap<>();
        for (ActorWorldgenNodeAttempt a : attempts) {
            latestByNode.put(a.getNodeId(), a);
        }
        for (String nodeId : def.getExecutionOrder()) {
            WorkflowNode node = def.node(nodeId);
            if (node == null || !WorldGenStepType.AGENT.equals(node.getNodeType())) {
                continue;
            }
            String dimKey = dimKeyOf(node);
            if (!labels.containsKey(dimKey)) {
                continue;
            }
            ActorWorldgenNodeAttempt latest = latestByNode.get(nodeId);
            if (latest == null || !WorldGenStatus.SUCCEEDED.equals(latest.getStatus())
                    || latest.getOutputJson() == null) {
                throw new BizException(400, "维度「" + labels.get(dimKey) + "」尚未成功生成，无法预览/落库");
            }
            try {
                dims.put(dimKey, MAPPER.readTree(latest.getOutputJson()));
            } catch (Exception e) {
                throw new BizException(400, "维度「" + labels.get(dimKey) + "」产物 JSON 解析失败：" + e.getMessage());
            }
        }
        if (dims.size() != labels.size()) {
            throw new BizException(400, "世界观生成尚未完成：已成功 " + dims.size() + "/" + labels.size() + " 个维度");
        }
        return dims;
    }

    /**
     * Assemble the preview: dimensions, mapped sections and location candidates.
     *
     * @param task generation task
     *
     * @param def workflow definition
     *
     * @param dims six dimension payloads
     *
     * @return preview VO
     */
    private WorldGenPreviewVO buildPreview(ActorWorldgenTask task, WorkflowDefinition def,
                                           Map<String, JsonNode> dims) {
        Map<String, String> labels = dimensionLabelsOf(def.getCode());
        WorldMode mode = WorldGenDimensions.profileOf(def.getCode());
        // Headings and columns follow the language the dimensions were generated in, not the UI locale:
        // the assembled text is world content and is read back by every later prompt.
        WorldGenLabels text = WorldGenLabels.of(contentLanguageOf(task));
        WorldGenPreviewVO vo = new WorldGenPreviewVO();
        vo.setTaskId(task.getId());
        vo.setProjectId(task.getProjectId());
        vo.setWorkflowCode(def.getCode());

        // Dimensions in label order, which is the order the preview tabs and the assembly use.
        for (Map.Entry<String, String> e : labels.entrySet()) {
            JsonNode data = dims.get(e.getKey());
            if (data == null) {
                continue;
            }
            WorldGenPreviewVO.PreviewDimension d = new WorldGenPreviewVO.PreviewDimension();
            d.setKey(e.getKey());
            d.setLabel(e.getValue());
            JsonNode inner = unwrap(data, e.getKey());
            d.setEssence(inner == null ? "" : inner.path("essence").asText(""));
            d.setData(data);
            vo.getDimensions().add(d);
        }

        // Section mapping. Every field is truncated to the same cap the write path enforces, because
        // the preview and confirm share this map: a user edit or an old client must never produce a
        // value that saveWorldSetting then rejects with a 400 (era, for one, is capped at 50 chars).
        Map<String, String> sections = new LinkedHashMap<>();
        String projectName = projectPort.nameOf(task.getProjectId());
        if (projectName == null || projectName.isBlank()) {
            projectName = "未命名项目";
        }
        WorldSettingView latest = worldSeedPort.latestSetting(task.getProjectId());
        String existingName = latest == null ? null : latest.name();
        sections.put("name", truncate(existingName != null && !existingName.isBlank() ? existingName : projectName, 100));
        sections.put("genre", inputOf(task, "genre"));
        sections.put("era", WorldGenSchemaValidator.truncateAtSentence(
                prose(dims, "space_time", "era"), WorldGenSchemaValidator.ERA_MAX_CHARS));
        sections.put("magicSystem", assembleMagicSystem(dims, mode, text));
        sections.put("geography", assembleGeography(dims, text));
        // A daily world has no faction section at all: leave it empty rather than writing "none".
        // An empty value means "does not exist" to both the detail page and the prompts, while a
        // written "none" reads as a setting the model then has to explain.
        sections.put("factions", mode == WorldMode.DAILY ? "" : assembleFactions(dims, text));
        sections.put("culture", assembleCulture(dims, mode, text));
        sections.put("history", assembleHistory(dims, text));
        sections.put("freeText", assembleFreeText(dims, labels, mode, text));
        vo.setSections(sections);

        // Location candidates in actor_world_location shape.
        vo.setLocations(extractLocations(dims, text));
        return vo;
    }

    // ==================== section assembly ====================

    /**
     * core_laws to magicSystem (the rules section).
     *
     * <p>The normal profile writes the power system and the axioms; a daily world has no power to
     * write, so the same section holds common sense, rules, taboos and the rhythm of a day. The
     * field is the same either way — only the headings inside it differ.</p>
     *
     * <p>The era and technology profile opens the section: what a world may contain is a rule of that
     * world, and this section is what every later stage (characters, story engine, map, dialogue) reads
     * as the rules, so the profile reaches all of them without a second channel.</p>
     *
     * @param dims six dimension outputs
     *
     * @param mode world mode
     *
     * @param text label bundle for the content language
     *
     * @return assembled section text
     */
    private String assembleMagicSystem(Map<String, JsonNode> dims, WorldMode mode, WorldGenLabels text) {
        StringBuilder sb = new StringBuilder();
        appendWorldProfile(sb, dims);
        if (mode == WorldMode.DAILY) {
            appendProse(sb, dims, "core_laws", "common_sense", text.label("common_sense"));
            appendTable(sb, dims, "core_laws", "rules", text.label("rules"),
                    columns(text, "col.name", "col.content", "col.reason"),
                    List.of("name", "statement", "reason"));
            appendList(sb, dims, "core_laws", "taboos", text.label("taboos"));
            appendProse(sb, dims, "core_laws", "rhythm", text.label("rhythm"));
            return sb.toString();
        }
        appendProse(sb, dims, "core_laws", "power_system", text.label("power_system"));
        appendTable(sb, dims, "core_laws", "axioms", text.label("axioms"),
                columns(text, "col.name", "col.statement", "col.cost", "col.boundary", "col.enforcement"),
                List.of("name", "statement", "cost", "boundary", "enforcement"));
        appendList(sb, dims, "core_laws", "taboos", text.label("taboos"));
        appendProse(sb, dims, "core_laws", "power_manifestation", text.label("power_manifestation"));
        return sb.toString();
    }

    /** space_time to geography plus era: layout, key places, ecology, how the place feels. */
    private String assembleGeography(Map<String, JsonNode> dims, WorldGenLabels text) {
        StringBuilder sb = new StringBuilder();
        appendProse(sb, dims, "space_time", "world_layout", text.label("world_layout"));
        appendTable(sb, dims, "space_time", "key_locations", text.label("key_locations"),
                columns(text, "col.name", "col.terrain", "col.feature", "col.risk", "col.control"),
                List.of("name", "terrain", "feature", "risk", "controlling_force"));
        appendProse(sb, dims, "space_time", "ecology", text.label("ecology"));
        appendProse(sb, dims, "space_time", "environment_texture", text.label("environment_texture"));
        return sb.toString();
    }

    /** society to factions: peoples, classes, government, factions, their relations, visible power. */
    private String assembleFactions(Map<String, JsonNode> dims, WorldGenLabels text) {
        StringBuilder sb = new StringBuilder();
        appendTable(sb, dims, "society", "races", text.label("races"),
                columns(text, "col.name", "col.feature", "col.population", "col.status"),
                List.of("name", "traits", "population", "social_status"));
        appendProse(sb, dims, "society", "class_structure", text.label("class_structure"));
        appendProse(sb, dims, "society", "political_system", text.label("political_system"));
        appendTable(sb, dims, "society", "forces", text.label("forces"),
                columns(text, "col.name", "col.type", "col.base", "col.goals", "col.methods"),
                List.of("name", "type", "base_of_power", "goals", "methods"));
        appendTable(sb, dims, "society", "force_relations", text.label("force_relations"),
                columns(text, "col.source", "col.target", "col.relation", "col.tension"),
                List.of("source", "target", "relation", "tension_point"));
        appendProse(sb, dims, "society", "power_visibility", text.label("power_visibility"));
        return sb.toString();
    }

    /**
     * Third dimension plus history_culture to culture.
     *
     * <p>A daily world has no faction section, so this one opens with "people and trades": family,
     * neighbours, trades, crafts, daily rounds, manners — exactly what a daily world needs at start.</p>
     *
     * @param dims six dimension outputs
     *
     * @param mode world mode
     *
     * @param text label bundle for the content language
     *
     * @return assembled section text
     */
    private String assembleCulture(Map<String, JsonNode> dims, WorldMode mode, WorldGenLabels text) {
        StringBuilder sb = new StringBuilder();
        if (mode == WorldMode.DAILY) {
            appendProse(sb, dims, "daily_life", "household", text.label("household"));
            appendProse(sb, dims, "daily_life", "neighbors", text.label("neighbors"));
            appendProse(sb, dims, "daily_life", "trades", text.label("trades"));
            appendTable(sb, dims, "daily_life", "crafts", text.label("crafts"),
                    columns(text, "col.name", "col.who", "col.where", "col.since"),
                    List.of("name", "who", "where", "when"));
            appendProse(sb, dims, "daily_life", "daily_route", text.label("daily_route"));
            appendProse(sb, dims, "daily_life", "manners", text.label("manners"));
            appendProse(sb, dims, "daily_life", "comfort", text.label("comfort"));
            appendProse(sb, dims, "history_culture", "customs", text.label("customs"));
            appendTable(sb, dims, "history_culture", "festivals", text.label("festivals"),
                    columns(text, "col.name", "col.when", "col.how"),
                    List.of("name", "when", "what"));
            appendProse(sb, dims, "history_culture", "food_and_talk", text.label("food_and_talk"));
            appendProse(sb, dims, "history_culture", "economy", text.label("economy_daily"));
            return sb.toString();
        }
        appendTable(sb, dims, "history_culture", "religions", text.label("religions"),
                columns(text, "col.name", "col.belief", "col.followers"),
                List.of("name", "core_belief", "follower_scope"));
        appendProse(sb, dims, "history_culture", "customs", text.label("customs"));
        appendProse(sb, dims, "history_culture", "economy", text.label("economy"));
        appendProse(sb, dims, "history_culture", "daily_slice", text.label("daily_slice"));
        return sb.toString();
    }

    /** history_culture to history: the turning points table. */
    private String assembleHistory(Map<String, JsonNode> dims, WorldGenLabels text) {
        StringBuilder sb = new StringBuilder();
        appendTable(sb, dims, "history_culture", "major_events", text.label("major_events"),
                columns(text, "col.event", "col.era", "col.impact"),
                List.of("event", "era", "lasting_impact"));
        return sb.toString();
    }

    /**
     * Essence summary plus existence and information to freeText.
     *
     * @param dims six dimension outputs
     *
     * @param labels dimension key to label (decides which premises are listed and in what order)
     *
     * @param mode world mode (the daily profile adds one more material-basis section)
     *
     * @param text label bundle for the content language
     *
     * @return assembled section text
     */
    private String assembleFreeText(Map<String, JsonNode> dims, Map<String, String> labels, WorldMode mode,
                                    WorldGenLabels text) {
        StringBuilder sb = new StringBuilder();
        sb.append("## ").append(text.label("core_premise")).append("\n\n");
        for (String dimKey : labels.keySet()) {
            JsonNode inner = unwrap(dims.get(dimKey), dimKey);
            String essence = inner == null ? "" : inner.path("essence").asText("").trim();
            if (!essence.isBlank()) {
                sb.append("- ").append(text.label(dimKey)).append(text.separator())
                        .append(essence).append("\n");
            }
        }
        sb.append("\n## ").append(text.label("free.existence")).append("\n\n");
        appendProse(sb, dims, "existence", "calendar", text.label("calendar"));
        appendProse(sb, dims, "existence", "lifespan", text.label("lifespan"));
        appendProse(sb, dims, "existence", "death", text.label("death"));
        appendProse(sb, dims, "existence", "disease_and_birth", text.label("disease_and_birth"));
        if (mode == WorldMode.DAILY) {
            appendProse(sb, dims, "existence", "daily_supplies", text.label("daily_supplies"));
        }
        sb.append("\n## ").append(text.label("free.information")).append("\n\n");
        appendProse(sb, dims, "information", "info_speed", text.label("info_speed"));
        appendProse(sb, dims, "information", "knowledge_medium", text.label("knowledge_medium"));
        appendProse(sb, dims, "information", "info_barriers", text.label("info_barriers"));
        appendProse(sb, dims, "information", "rumor_and_truth", text.label("rumor_and_truth"));
        return truncate(sb.toString(), FREE_TEXT_MAX);
    }

    /** Resolve column labels for one table, in header order. */
    private static List<String> columns(WorldGenLabels text, String... keys) {
        List<String> out = new ArrayList<>(keys.length);
        for (String key : keys) {
            out.add(text.label(key));
        }
        return out;
    }

    /** key_locations to location candidates (type is the normalised terrain word; intro is terrain + feature + risk + held by). */
    private List<WorldGenPreviewVO.PreviewLocation> extractLocations(Map<String, JsonNode> dims,
                                                                    WorldGenLabels text) {
        List<WorldGenPreviewVO.PreviewLocation> out = new ArrayList<>();
        JsonNode inner = unwrap(dims.get("space_time"), "space_time");
        if (inner == null) {
            return out;
        }
        JsonNode locations = inner.get("key_locations");
        if (locations != null && locations.isArray()) {
            Set<String> seen = new LinkedHashSet<>();
            for (JsonNode loc : locations) {
                String name = loc.path("name").asText("").trim();
                if (name.isBlank() || !seen.add(name)) {
                    continue;
                }
                WorldGenPreviewVO.PreviewLocation pl = new WorldGenPreviewVO.PreviewLocation();
                pl.setName(name);
                // terrain is a description sentence ("a deep bay off the south shore, hills behind"),
                // not a type word. Storing it in type breaks asset lookup and filtering by type, so
                // normalise it to a word and keep the sentence for the intro.
                pl.setType(com.holzyn.actor.shared.util.LocationTypes.normalize(
                        name, loc.path("terrain").asText("").trim()));
                StringBuilder intro = new StringBuilder();
                appendField(intro, loc.path("terrain"), text.label("col.terrain"), text);
                appendField(intro, loc.path("feature"), text.label("col.feature"), text);
                appendField(intro, loc.path("risk"), text.label("col.risk"), text);
                appendField(intro, loc.path("controlling_force"), text.label("col.control"), text);
                pl.setIntro(intro.toString());
                out.add(pl);
            }
        }
        return out;
    }

    // ==================== assembly helpers ====================

    /** prose field (skipped when blank) */
    private void appendProse(StringBuilder sb, Map<String, JsonNode> dims, String dimKey,
                             String field, String label) {
        JsonNode inner = unwrap(dims.get(dimKey), dimKey);
        String v = inner == null ? "" : inner.path(field).asText("").trim();
        if (v.isBlank()) {
            return;
        }
        sb.append("### ").append(label).append("\n\n").append(v).append("\n\n");
    }

    /** table field (skipped when empty) */
    private void appendTable(StringBuilder sb, Map<String, JsonNode> dims, String dimKey,
                             String field, String label, List<String> headers, List<String> cols) {
        JsonNode inner = unwrap(dims.get(dimKey), dimKey);
        JsonNode rows = inner == null ? null : inner.get(field);
        if (rows == null || !rows.isArray() || rows.isEmpty()) {
            return;
        }
        sb.append("### ").append(label).append("\n\n")
                .append(WorldGenRenderer.renderTable(rows, headers, cols)).append("\n\n");
    }

    /** list field (skipped when empty) */
    private void appendList(StringBuilder sb, Map<String, JsonNode> dims, String dimKey,
                            String field, String label) {
        JsonNode inner = unwrap(dims.get(dimKey), dimKey);
        JsonNode items = inner == null ? null : inner.get(field);
        if (items == null || !items.isArray() || items.isEmpty()) {
            return;
        }
        sb.append("### ").append(label).append("\n\n")
                .append(WorldGenRenderer.renderList(items)).append("\n\n");
    }

    /** Location intro field in "label: value" form (skipped when empty). */
    private void appendField(StringBuilder sb, JsonNode v, String label, WorldGenLabels text) {
        if (v == null || v.isNull() || (v.isTextual() && v.asText().isBlank())) {
            return;
        }
        if (sb.length() > 0) {
            sb.append(text.pairSeparator());
        }
        sb.append(label).append(text.separator()).append(v.isTextual() ? v.asText() : v.toString());
    }

    /** Dimension prose field (blank when absent). */
    private String prose(Map<String, JsonNode> dims, String dimKey, String field) {
        JsonNode inner = unwrap(dims.get(dimKey), dimKey);
        return inner == null ? "" : inner.path(field).asText("");
    }

    /**
     * Opens the rules section with the world's era, technology and mood profile.
     *
     * <p>What a world may contain is a rule of that world, and the rules section is what every later
     * stage reads (character sheets, the story engine, the map, dialogue), so the profile travels on
     * the existing channel instead of a second one. Nothing is written when the dimension declared
     * none: a world generated before the profile existed keeps its section byte for byte.</p>
     *
     * @param sb   target builder
     * @param dims six dimension outputs
     */
    private void appendWorldProfile(StringBuilder sb, Map<String, JsonNode> dims) {
        String block = WorldProfile.block(prose(dims, "space_time", "tech_level"),
                prose(dims, "space_time", "tone"), prose(dims, "space_time", "technology"));
        if (!block.isBlank()) {
            sb.append(block).append("\n\n");
        }
    }

    /** Unwrap a dimension payload ({"dim": {...}} to {...}; bare objects also accepted). */
    private JsonNode unwrap(JsonNode data, String dimKey) {
        if (data == null || !data.isObject()) {
            return null;
        }
        if (data.has(dimKey) && data.get(dimKey).isObject()) {
            return data.get(dimKey);
        }
        return data;
    }

    /** Task input field (blank when absent). */
    private String inputOf(ActorWorldgenTask task, String key) {
        if (task.getInputJson() == null || task.getInputJson().isBlank()) {
            return "";
        }
        try {
            return MAPPER.readTree(task.getInputJson()).path(key).asText("");
        } catch (Exception e) {
            return "";
        }
    }

    /** Merge locations by normalised name; every write is already in the table's reference form. */
    private int mergeLocations(Long projectId, List<WorldGenPreviewVO.PreviewLocation> candidates) {
        int added = 0;
        if (candidates == null || candidates.isEmpty()) {
            return 0;
        }
        List<WorldLocationView> existingLocations = worldSeedPort.locationsOf(projectId);
        Set<String> existing = new LinkedHashSet<>();
        existingLocations.forEach(l -> existing.add(norm(l.name())));
        int maxSort = existingLocations.stream()
                .mapToInt(l -> l.sortOrder() == null ? 0 : l.sortOrder()).max().orElse(0);
        int i = 0;
        for (WorldGenPreviewVO.PreviewLocation pl : candidates) {
            if (pl.getName() == null || pl.getName().isBlank() || !existing.add(norm(pl.getName()))) {
                continue;
            }
            // A freshly generated place name is stored verbatim, without the free-text location
            // normaliser. That one exists to rescue "the model wrote an action and called it a place"
            // and does containment and same-kind matching, which collapses distinct places into one
            // name (a granary lane, a market square and the dock steps all folding into the salt-shop
            // street, six places down to three, so every conversation happened in the same three
            // spots). Reuse of an existing name is already handled by the set above.
            worldSeedPort.appendLocation(new WorldLocationCommand(projectId,
                    truncate(pl.getName().trim(), 100),
                    truncate(pl.getType(), 50),
                    truncate(pl.getIntro(), 2000),
                    3,
                    maxSort + 1 + i++));
            added++;
        }
        if (added > 0) {
            log.info("[worldgen] 地点表合并新增 {} 个（候选 {} 个）", added, candidates.size());
        }
        return added;
    }

    /** Node to dimension key (explicit mapping; an agent type's last segment is not split-able). */
    private String dimKeyOf(WorkflowNode node) {
        String dimKey = WorldGenDimensions.dimKeyOf(node.getAgentType());
        return dimKey != null ? dimKey : node.getId();
    }

    /** Name normalisation for dedupe (trim + lower case). */
    private static String norm(String s) {
        return s == null ? "" : s.trim().toLowerCase();
    }

    /**
     * Output language carried by the generation task, normalised to a stable code.
     *
     * <p>The language is chosen when the task is created and frozen into its inputs, so the value
     * written with the world setting is the same value the generation prompts used — reading it
     * from the project index instead would let a later settings change retroactively relabel a
     * world whose content was generated in another language.</p>
     *
     * @param task generation task
     *
     * @return {@code zh-CN} / {@code en-US}, or null when the task predates the language input
     */
    private static String contentLanguageOf(ActorWorldgenTask task) {
        if (task == null || task.getInputJson() == null || task.getInputJson().isBlank()) {
            return null;
        }
        try {
            JsonNode language = MAPPER.readTree(task.getInputJson()).get("language");
            if (language == null || language.asText().isBlank()) {
                return null;
            }
            return com.holzyn.actor.shared.view.ContentLanguage.ofCode(language.asText()).code();
        } catch (Exception e) {
            return null;
        }
    }

    /** Truncate, null-safe. */
    private String truncate(String s, int max) {
        if (s == null) {
            return null;
        }
        String t = s.trim();
        return t.length() > max ? t.substring(0, max) : t;
    }

    /** Load a task, 404 when missing. */
    private ActorWorldgenTask requireTask(Long taskId) {
        return taskRepository.findById(taskId)
                .orElseThrow(() -> new BizException(404, "任务不存在：" + taskId));
    }

    /** Parse the workflow definition of a task, 404 when missing. */
    private WorkflowDefinition requireDefinition(ActorWorldgenTask task) {
        ActorWorldgenWorkflow workflow = workflowRepository.findById(task.getWorkflowId())
                .orElseThrow(() -> new BizException(404, "任务关联的工作流定义不存在：" + task.getWorkflowId()));
        return definitionParser.parse(workflow.getCode(), workflow.getName(), workflow.getVersion(),
                workflow.getNodesJson(), workflow.getEdgesJson(), workflow.getVariablesJson());
    }
}
