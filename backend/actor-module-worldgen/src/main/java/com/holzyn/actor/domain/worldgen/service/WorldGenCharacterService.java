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

import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.shared.dto.character.CharacterRefView;
import com.holzyn.actor.shared.dto.character.CharacterSeedCommand;
import com.holzyn.actor.shared.dto.world.WorldSettingView;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import com.holzyn.actor.shared.port.character.CharacterSeedPort;
import com.holzyn.actor.shared.port.worldgen.WorldSeedPort;
import com.holzyn.actor.shared.util.WorldSettingDigest;
import com.holzyn.actor.domain.worldgen.entity.ActorWorldgenNodeAttempt;
import com.holzyn.actor.domain.worldgen.entity.ActorWorldgenTask;
import com.holzyn.actor.domain.worldgen.entity.ActorWorldgenWorkflow;
import com.holzyn.actor.domain.worldgen.model.CharacterArchiveText;
import com.holzyn.actor.domain.worldgen.model.WorkflowDefinition;
import com.holzyn.actor.domain.worldgen.model.WorldGenStatus;
import com.holzyn.actor.domain.worldgen.repository.ActorWorldgenNodeAttemptRepository;
import com.holzyn.actor.domain.worldgen.repository.ActorWorldgenTaskRepository;
import com.holzyn.actor.domain.worldgen.repository.ActorWorldgenWorkflowRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import com.holzyn.actor.domain.worldgen.service.WorldGenDefinitionParser;
import com.holzyn.actor.domain.worldgen.service.WorldGenSchemaValidator;

/**
 * character 工作流专用服务。
 * <p>职责（对 workgen 子域内部分工，非对外门面）：</p>
 * <ul>
 * <li><b>世界设定注入</b>{@link #buildCharacterInputs}：character 工作流创建任务时若未提供
 * worldSetting，自动从项目最新 {@code actor_world_setting} 拼装（9 分节摘要），
 * 供阵容节点锚定「角色必须活在设定里」——完整模式（build confirm 后串接）与
 * 项目空间「补角色」按钮共用此入口；</li>
 * <li><b>阵容检查点</b>{@link #persistRoster}：脚本节点 persist_character_roster——
 * 从任务最新成功尝试重放阵容产物并再次校验（防残缺），写检查点；</li>
 * <li><b>角色落库</b>{@link #persistCharacters}：脚本节点 persist_character_profiles——
 * 把 depth 产物（每角色 4 维深度）合并 roster 结构信息 → 创建 {@code actor_profile}
 * 角色行（type=special，detail=深度文本作为两段式建档锚定）；<b>幂等</b>：同项目同名
 * 已存在角色跳过（重跑/续跑不重复建行）；建档本身由世界初始化第 2 步
 * {@code generateMissingCards} 幂等承接（两段式 bootstrap，锚定 detail）。</li>
 * </ul>
 * <p>事务说明：本服务方法均<b>不含 AI 调用</b>（纯读产物 + 建行），可带短事务；
 * 建档（AI）在初始化第 2 步执行，不在本服务内。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WorldGenCharacterService {

    /** character 工作流编码（与 worldgen_character_v1.json code 一致） */
    public static final String CODE_CHARACTER_V1 = "worldgen_character_v1";

    /** roster 节点输出变量（深度节点上游引用 + 落库结构信息来源） */
    static final String VAR_ROSTER_OUTPUT = "agent_roster_output";

    /** depth 节点输出变量（落库深度信息来源） */
    static final String VAR_DEPTH_OUTPUT = "agent_character_depth_output";

    /** 静态 JSON 解析器（Jackson 3 / tools.jackson） */
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final ActorWorldgenTaskRepository taskRepository;
    private final ActorWorldgenWorkflowRepository workflowRepository;
    private final ActorWorldgenNodeAttemptRepository attemptRepository;
    private final WorldGenDefinitionParser definitionParser;
    private final WorldGenSchemaValidator schemaValidator;
    private final WorldSeedPort worldSeedPort;
    private final CharacterQueryPort characterQueryPort;
    private final CharacterSeedPort characterSeedPort;

    // ==================== 世界设定注入 ====================

    /**
     * 组装 character 工作流任务输入（worldSetting + genre + language）。
     * <p>worldSetting = 项目最新世界设定的分节摘要文本（角色生成锚定「角色须活在设定里」）；
     * 项目无世界观设定时退化为空串（阵容节点将仅凭 genre 生成，属降级路径）。</p>
     *
     * @param projectId 项目 ID
     *
     * @return 任务输入 Map（worldSetting/genre/language）
     */
    public Map<String, String> buildCharacterInputs(Long projectId) {
        Map<String, String> inputs = new LinkedHashMap<>();
        WorldSettingView ws = worldSeedPort.latestSetting(projectId);
        if (ws != null) {
            inputs.put("worldSetting", worldSettingText(ws));
            if (ws.genre() != null && !ws.genre().isBlank()) {
                inputs.put("genre", com.holzyn.actor.shared.view.WorldCategory.labelOf(
                        ws.genre(), ws.language()));
            }
        }
        inputs.putIfAbsent("genre", "");
        // 语言由世界设定派生（同一权威）：设定还没落库时按默认语言，与存量世界行为一致
        inputs.putIfAbsent("language", ws == null
                ? com.holzyn.actor.shared.view.ContentLanguage.DEFAULT.promptLabel()
                : ws.language().promptLabel());
        return inputs;
    }

    /**
     * World setting text handed to the character and story-plan workflows.
     *
     * Delegates to the shared digest so the character anchor cannot say something the map and the
     * dialogue path do not: same order, same headers, and the declared era profile always present.
     * Returns an empty string when the project has no world setting, never null.
     */
    public static String worldSettingText(WorldSettingView ws) {
        String body = WorldSettingDigest.render(ws, WorldSettingDigest.Budget.NARRATIVE);
        return body.isEmpty() ? "" : "[World setting]\n" + body;
    }

    // ==================== 脚本节点：阵容检查点 ====================

    /**
     * 阵容检查点（脚本节点 persist_character_roster）：
     * 从任务最新成功尝试重放 roster 产物 → 再次校验 → 汇总。
     *
     * @param taskId 任务 ID
     *
     * @return 汇总（rosterChecked=角色数）
     */
    @Transactional(readOnly = true)
    public Map<String, Object> persistRoster(Long taskId) {
        ActorWorldgenTask task = requireTask(taskId);
        String rosterJson = latestSuccessOutputOf(task, VAR_ROSTER_OUTPUT);
        if (rosterJson == null || rosterJson.isBlank()) {
            throw new BizException(400, "角色阵容尚未成功生成（节点 agent_roster 无成功产物），无法检查点");
        }
        // 再次校验（防残缺产物进入后续深度生成）
        String validated = schemaValidator.validateRoster(rosterJson);
        int count = schemaValidator.readRoster(validated).size();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("rosterChecked", count);
        out.put("roster", MAPPER.readTree(validated));
        log.info("[worldgen-character] 阵容检查点通过：task={}, 角色 {} 位", taskId, count);
        return out;
    }

    // ==================== 脚本节点：角色落库（actor_profile） ====================

    /**
     * 角色落库（脚本节点 persist_character_profiles）：
     * depth 产物（每角色 4 维深度）合并 roster 结构信息 → 创建 actor_profile 角色行。
     * <p>幂等：同项目同名（deleted=0）已存在 → 跳过（续跑/重跑不重复建行）；
     * detail = 深度文本（两段式建档 {@code PersonaBootstrapService} 的锚定输入，
     * 建档由世界初始化第 2 步幂等承接）。</p>
     *
     * @param taskId 任务 ID
     *
     * @return 落库结果（created/skipped + 角色名列表）
     */
    @Transactional
    public Map<String, Object> persistCharacters(Long taskId) {
        ActorWorldgenTask task = requireTask(taskId);
        String rosterJson = latestSuccessOutputOf(task, VAR_ROSTER_OUTPUT);
        String depthJson = latestSuccessOutputOf(task, VAR_DEPTH_OUTPUT);
        if (depthJson == null || depthJson.isBlank()) {
            throw new BizException(400, "角色深度档案尚未成功生成（节点 agent_character_depth 无成功产物），无法落库");
        }
        JsonNode depthRoot = parseJson(depthJson, "角色深度产物");
        JsonNode depthArr = depthRoot.path("characters");
        if (!depthArr.isArray() || depthArr.isEmpty()) {
            throw new BizException(400, "角色深度产物 characters 数组为空，无法落库");
        }
        // roster 结构信息索引（name → 节点；缺失容忍）
        Map<String, JsonNode> rosterByName = new LinkedHashMap<>();
        if (rosterJson != null && !rosterJson.isBlank()) {
            JsonNode rosterRoot = parseJson(rosterJson, "角色阵容产物");
            for (JsonNode c : rosterRoot.path(WorldGenSchemaValidator.ROSTER_KEY)) {
                rosterByName.put(c.path("name").asText("").trim(), c);
            }
        }
        // 幂等索引：项目已有角色名集合（只读 id + name，不再为一次判重取整张档案）
        Map<String, CharacterRefView> existing = new LinkedHashMap<>();
        for (CharacterRefView c : characterQueryPort.refsOfProject(task.getProjectId())) {
            existing.put(normName(c.name()), c);
        }
        // Archive labels follow the language frozen into the task inputs, the same value the
        // generation prompts used.
        com.holzyn.actor.shared.view.ContentLanguage language = languageOf(task);

        int created = 0;
        int skipped = 0;
        List<Map<String, Object>> characters = new ArrayList<>();
        for (JsonNode item : depthArr) {
            String name = item.path("name").asText("").trim();
            JsonNode depth = item.path("depth");
            if (name.isBlank() || depth == null || !depth.isObject()) {
                log.warn("[worldgen-character] 深度产物缺少角色名/深度对象，跳过：task={}", taskId);
                continue;
            }
            if (existing.containsKey(normName(name))) {
                characters.add(Map.of("name", name, "created", false));
                skipped++;
                continue;
            }
            JsonNode rosterInfo = rosterByName.get(name);
            String importance = rosterText(rosterInfo, "importance");
            long characterId = characterSeedPort.create(new CharacterSeedCommand(
                    task.getProjectId(),
                    truncate(name, 50),
                    truncate(rosterText(rosterInfo, "role"), 50),
                    // The prompt asks for male/female; the column stores 男/女 because marriage,
                    // pregnancy and the family graph compare against those literals.
                    truncate(com.holzyn.actor.shared.util.GenderTexts.normalize(
                            rosterText(rosterInfo, "gender")), 20),
                    truncate(rosterText(rosterInfo, "race"), 50),
                    null,
                    truncate(rosterText(rosterInfo, "affiliation"), 100),
                    truncate(rosterText(rosterInfo, "occupation"), 50),
                    parseAge(rosterText(rosterInfo, "age")),
                    resolveImportance(importance),
                    "主角".equals(importance),
                    1,
                    renderDepthDetail(name, rosterInfo, depth, language)));
            characters.add(Map.of("name", name, "created", true, "characterId", characterId));
            created++;
            log.info("[worldgen-character] 角色落库：task={}, name={}, id={}", taskId, name, characterId);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("created", created);
        out.put("skipped", skipped);
        out.put("characters", characters);
        log.info("[worldgen-character] 角色落库完成：task={}, 创建 {} 个，跳过 {} 个", taskId, created, skipped);
        return out;
    }

    // ==================== 内部工具 ====================

    /**
     * Latest successful output of one node, addressed by its output variable.
     *
     * Shared with the relation web persist step: both read what an earlier node of the same task
     * produced, and a second lookup would be a second opinion about which attempt counts as "the"
     * output.
     */
    public String latestOutput(ActorWorldgenTask task, String outputVariable) {
        return latestSuccessOutputOf(task, outputVariable);
    }

    /**
     * Turns one character's four depth dimensions into the archive text stored as {@code detail}.
     *
     * <p>Labels follow the world's content language: the values are model output in that language, so
     * Chinese labels around English values would leave a half-translated archive in the profile page
     * and in every prompt that injects it.</p>
     *
     * @param name character name
     *
     * @param rosterInfo roster node of this character, may be null
     *
     * @param depth depth product, either the bare depth object or one wrapped in {@code character_depth}
     *
     * @param language world content language
     *
     * @return archive text, trimmed
     */
    static String renderDepthDetail(String name, JsonNode rosterInfo, JsonNode depth,
                                    com.holzyn.actor.shared.view.ContentLanguage language) {
        JsonNode d = depth.path(WorldGenSchemaValidator.DEPTH_KEY);
        if (!d.isObject()) {
            d = depth;
        }
        com.holzyn.actor.shared.view.ContentLanguage lang =
                com.holzyn.actor.shared.i18n.LocalizedText.resolve(language);
        StringBuilder sb = new StringBuilder();
        sb.append(CharacterArchiveText.heading(lang, name, rosterText(rosterInfo, "role")));
        sb.append("\n\n");
        JsonNode skeleton = d.path("skeleton");
        if (skeleton.isObject()) {
            appendField(sb, lang, "identity", skeleton.path("title"));
            appendField(sb, lang, "gender", skeleton.path("gender"));
            appendField(sb, lang, "race", skeleton.path("race"));
            appendField(sb, lang, "age", skeleton.path("age"));
            appendField(sb, lang, "origin", skeleton.path("origin"));
            appendField(sb, lang, "background", skeleton.path("background"));
            appendField(sb, lang, "appearance", skeleton.path("appearance"));
        }
        JsonNode beliefs = d.path("beliefs");
        if (beliefs.isObject()) {
            appendArrayField(sb, lang, "core_values", beliefs.path("core_values"));
            appendArrayField(sb, lang, "desires", beliefs.path("desires"));
            appendArrayField(sb, lang, "fears", beliefs.path("fears"));
            appendArrayField(sb, lang, "creed", beliefs.path("beliefs"));
        }
        JsonNode deep = d.path("deep");
        if (deep.isObject()) {
            appendField(sb, lang, "secret", deep.path("secret"));
            appendField(sb, lang, "trauma", deep.path("trauma"));
            appendField(sb, lang, "moral_boundary", deep.path("moral_boundary"));
            appendField(sb, lang, "growth_arc", deep.path("growth_arc"));
        }
        JsonNode voice = d.path("voice");
        if (voice.isObject()) {
            appendField(sb, lang, "speech_style", voice.path("speech_style"));
            appendArrayField(sb, lang, "catchphrases", voice.path("catchphrases"));
            appendField(sb, lang, "tone", voice.path("tone"));
            appendField(sb, lang, "language_habits", voice.path("language_habits"));
        }
        return sb.toString().trim();
    }

    /** Single value line, skipped when the value is missing or blank. */
    private static void appendField(StringBuilder sb, com.holzyn.actor.shared.view.ContentLanguage language,
                                    String key, JsonNode v) {
        if (v == null || v.isNull() || (v.isTextual() && v.asText().isBlank())) {
            return;
        }
        sb.append(CharacterArchiveText.field(language, key, v.isTextual() ? v.asText() : v.toString()));
    }

    /** List value line, skipped when no item carries text. */
    private static void appendArrayField(StringBuilder sb, com.holzyn.actor.shared.view.ContentLanguage language,
                                         String key, JsonNode v) {
        if (v == null || !v.isArray() || v.isEmpty()) {
            return;
        }
        List<String> items = new ArrayList<>();
        for (JsonNode it : v) {
            if (it.isTextual() && !it.asText().isBlank()) {
                items.add(it.asText().trim());
            }
        }
        if (items.isEmpty()) {
            return;
        }
        sb.append(CharacterArchiveText.listField(language, key, items));
    }

    /** 取 roster 节点文本字段（缺失/空 → 空串）。 */
    private static String rosterText(JsonNode rosterInfo, String key) {
        if (rosterInfo == null || !rosterInfo.isObject()) {
            return "";
        }
        return rosterInfo.path(key).asText("").trim();
    }

    /**
     * World content language frozen into the task inputs.
     *
     * <p>Read from the task rather than from the project on purpose: a later settings change must not
     * relabel an archive whose values were generated in the earlier language.</p>
     *
     * @param task generation task, may be null
     *
     * @return the language, or the default when the task predates the language input
     */
    private static com.holzyn.actor.shared.view.ContentLanguage languageOf(ActorWorldgenTask task) {
        if (task == null || task.getInputJson() == null || task.getInputJson().isBlank()) {
            return com.holzyn.actor.shared.view.ContentLanguage.DEFAULT;
        }
        try {
            JsonNode language = MAPPER.readTree(task.getInputJson()).get("language");
            return language == null || language.asText().isBlank()
                    ? com.holzyn.actor.shared.view.ContentLanguage.DEFAULT
                    : com.holzyn.actor.shared.view.ContentLanguage.ofCode(language.asText());
        } catch (RuntimeException e) {
            return com.holzyn.actor.shared.view.ContentLanguage.DEFAULT;
        }
    }

    /** 重要度映射：主角→4 / 重要→3 / 次要→2（对齐 actor_profile.importance 语义 1-5）。 */
    private static Integer resolveImportance(String importance) {
        if (importance == null) {
            return 3;
        }
        return switch (importance.trim()) {
            case "主角" -> 4;
            case "重要" -> 3;
            case "次要" -> 2;
            default -> 3;
        };
    }

    /** 年龄解析：数字/区间取起始数字；无法解析 → null（日级派生列）。 */
    private static Integer parseAge(String age) {
        if (age == null || age.isBlank()) {
            return null;
        }
        // 区间必须取第一个数字：「40~50」拼起来是 4050，按前三位取会落成 405 岁
        java.util.regex.Matcher matcher = java.util.regex.Pattern.compile("\\d+").matcher(age);
        if (!matcher.find()) {
            return null;
        }
        String digits = matcher.group();
        try {
            int v = Integer.parseInt(digits.substring(0, Math.min(3, digits.length())));
            return Math.max(0, Math.min(999, v));
        } catch (Exception e) {
            return null;
        }
    }

    /** 名称归一（幂等判重用：去空格 + 小写）。 */
    private static String normName(String s) {
        return s == null ? "" : s.trim().toLowerCase();
    }

    /** 字符串截断（null 安全）。 */
    private static String truncate(String s, int max) {
        if (s == null) {
            return null;
        }
        String t = s.trim();
        return t.length() > max ? t.substring(0, max) : t;
    }

    /**
     * 取任务某输出变量的最新成功产物（跨节点按输出变量匹配）。
     *
     * @param task 任务实体
     *
     * @param outputVariable 输出变量名
     *
     * @return 产物 JSON 文本（无成功产物返回 null）
     */
    private String latestSuccessOutputOf(ActorWorldgenTask task, String outputVariable) {
        WorkflowDefinition def = requireDefinition(task);
        // 输出变量 → 节点 ID（先找拥有者，再取最新成功尝试）
        String ownerNodeId = null;
        for (String nodeId : def.getExecutionOrder()) {
            var node = def.node(nodeId);
            if (node != null && outputVariable.equals(node.getOutputVariable())) {
                ownerNodeId = nodeId;
                break;
            }
        }
        if (ownerNodeId == null) {
            return null;
        }
        List<ActorWorldgenNodeAttempt> attempts = attemptRepository
                .findByTaskIdAndNodeIdOrderByIdAsc(task.getId(), ownerNodeId);
        for (int i = attempts.size() - 1; i >= 0; i--) {
            ActorWorldgenNodeAttempt a = attempts.get(i);
            if (WorldGenStatus.SUCCEEDED.equals(a.getStatus()) && a.getOutputJson() != null) {
                return a.getOutputJson();
            }
        }
        return null;
    }

    /** 解析任务对应工作流定义（缺失抛 404）。 */
    private WorkflowDefinition requireDefinition(ActorWorldgenTask task) {
        ActorWorldgenWorkflow workflow = workflowRepository.findById(task.getWorkflowId())
                .orElseThrow(() -> new BizException(404, "任务关联的工作流定义不存在：" + task.getWorkflowId()));
        return definitionParser.parse(workflow.getCode(), workflow.getName(), workflow.getVersion(),
                workflow.getNodesJson(), workflow.getEdgesJson(), workflow.getVariablesJson());
    }

    /** 加载任务（缺失抛 404）。 */
    private ActorWorldgenTask requireTask(Long taskId) {
        return taskRepository.findById(taskId)
                .orElseThrow(() -> new BizException(404, "任务不存在：" + taskId));
    }

    /** 解析 JSON（失败抛 400）。 */
    private JsonNode parseJson(String json, String what) {
        try {
            return MAPPER.readTree(json);
        } catch (Exception e) {
            throw new BizException(400, what + " JSON 解析失败：" + e.getMessage());
        }
    }
}
