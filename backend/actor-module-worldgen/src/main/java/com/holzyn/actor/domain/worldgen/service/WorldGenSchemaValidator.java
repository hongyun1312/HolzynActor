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
import com.holzyn.actor.shared.util.JsonUtil;
import com.holzyn.actor.shared.util.RelationCodes;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 世界观维度 Schema 校验器。
 * <p>职责：对 Agent 节点输出的维度 JSON 做<b>结构校验 + 轻量自动修复</b>：</p>
 * <ul>
 * <li>提取纯 JSON（剥离 Markdown 围栏/说明文字，复用 {@link JsonUtil}）；</li>
 * <li>解析失败 → 自动修复（清洗尾随逗号、弯引号→ASCII 直引号）后重试解析；</li>
 * <li>结构校验：接受 {@code {"&lt;dim&gt;": {...}}} 包裹形态（对齐 bishu-novel 输出惯例），
 * 裸维度对象自动补包裹；字段级校验——每个维度的必填字段按类型约束
 * （prose=字符串非空 / list=字符串数组 / table=对象数组且含必填子键）；</li>
 * <li>essence 定调句非空校验（≤80 字软约束，超出截断）；</li>
 * <li>通过后返回<b>规范化</b>的 JSON 文本（维度键包裹，去除尾随逗号/修复引号后的干净结构），
 * 供执行器写检查点与后续渲染/映射复用。</li>
 * </ul>
 */
@Slf4j
@Component
public class WorldGenSchemaValidator {

    /** 静态 JSON 解析器（Jackson 3 / tools.jackson） */
    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** 字段类型约束：prose=字符串 / list=字符串数组 / table=对象数组（子键见 fieldKeys） */
    private record FieldSpec(String key, String type, List<String> fieldKeys) {
    }

    /** 「时代背景」单行字段上限（与 {@code actor_world_setting.era varchar(50)} 同口径） */
    public static final int ERA_MAX_CHARS = 50;

    /**
     * Cuts a one-line field to a cap without breaking its closing phrase.
     *
     * <p>Chinese text breaks after a sentence mark, which keeps the phrase readable. Latin text has no
     * such marks, so the fallback hard cut landed mid-word and the era column read
     * {@code ...travel by foot and ba}. For text with no CJK characters the cut therefore backs off to
     * the last space; Chinese text keeps the historical behaviour byte for byte.</p>
     *
     * @param text source text
     *
     * @param max character cap
     *
     * @return the text, shortened when it exceeds the cap
     */
    public static String truncateAtSentence(String text, int max) {
        if (text == null || text.length() <= max) {
            return text;
        }
        String cut = text.substring(0, max);
        int best = Math.max(Math.max(cut.lastIndexOf('。'), cut.lastIndexOf('；')),
                Math.max(cut.lastIndexOf('，'), cut.lastIndexOf('、')));
        if (best >= max * 0.6) {
            return cut.substring(0, best);
        }
        if (!hasCjk(cut) && hasLatinLetter(cut)) {
            int space = lastSpaceWithin(cut, max);
            if (space > 0) {
                return trimTrailingPunctuation(cut.substring(0, space));
            }
        }
        return cut;
    }

    /** Last space at or before the cap, avoiding cuts in the first half of the text. */
    private static int lastSpaceWithin(String cut, int max) {
        int space = cut.lastIndexOf(' ');
        return space >= max * 0.6 ? space : -1;
    }

    /** Drops a dangling separator left by the word-boundary cut. */
    private static String trimTrailingPunctuation(String text) {
        int end = text.length();
        while (end > 0 && ",;:.、，；。 ".indexOf(text.charAt(end - 1)) >= 0) {
            end--;
        }
        return text.substring(0, end);
    }

    /** Whether the text contains any CJK character. */
    private static boolean hasCjk(String text) {
        for (int i = 0; i < text.length(); i++) {
            if (Character.UnicodeScript.of(text.charAt(i)) == Character.UnicodeScript.HAN) {
                return true;
            }
        }
        return false;
    }

    /** Whether the text contains a Latin letter. */
    private static boolean hasLatinLetter(String text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c >= 'A' && c <= 'Z' || c >= 'a' && c <= 'z') {
                return true;
            }
        }
        return false;
    }

    /** 各维度 Schema（自写，字段语义对齐方案 §2.4 与渲染 Schema） */
    private static final Map<String, List<FieldSpec>> DIMENSION_SCHEMA = buildSchema();

    /**
     * 日常版维度 Schema（覆盖同名的通用维度）。
     *
     * <p>日常世界没有力量体系、公理铁律与权力显化，第三维也不是社会权力而是人际与营生；
     * 用同一张表校验会让模型被迫编出「日常世界的力量体系」，那正是要避免的东西。</p>
     */
    private static final Map<String, List<FieldSpec>> DAILY_DIMENSION_SCHEMA = buildDailySchema();

    private static Map<String, List<FieldSpec>> buildSchema() {
        Map<String, List<FieldSpec>> map = new LinkedHashMap<>();
        map.put("core_laws", List.of(
                new FieldSpec("essence", "prose", null),
                new FieldSpec("power_system", "prose", null),
                new FieldSpec("axioms", "table", List.of("name", "statement", "cost", "boundary", "enforcement")),
                new FieldSpec("taboos", "list", null),
                new FieldSpec("power_manifestation", "prose", null)));
        map.put("space_time", List.of(
                new FieldSpec("essence", "prose", null),
                new FieldSpec("world_layout", "prose", null),
                new FieldSpec("key_locations", "table", List.of("name", "terrain", "feature", "risk", "controlling_force")),
                new FieldSpec("ecology", "prose", null),
                new FieldSpec("era", "prose", null),
                new FieldSpec("environment_texture", "prose", null)));
        map.put("society", List.of(
                new FieldSpec("essence", "prose", null),
                new FieldSpec("races", "table", List.of("name", "traits", "population", "social_status")),
                new FieldSpec("class_structure", "prose", null),
                new FieldSpec("political_system", "prose", null),
                new FieldSpec("forces", "table", List.of("name", "type", "base_of_power", "goals", "methods")),
                new FieldSpec("force_relations", "table", List.of("source", "target", "relation", "tension_point")),
                new FieldSpec("power_visibility", "prose", null)));
        map.put("history_culture", List.of(
                new FieldSpec("essence", "prose", null),
                new FieldSpec("major_events", "table", List.of("event", "era", "lasting_impact")),
                new FieldSpec("religions", "table", List.of("name", "core_belief", "follower_scope")),
                new FieldSpec("customs", "prose", null),
                new FieldSpec("economy", "prose", null),
                new FieldSpec("daily_slice", "prose", null)));
        map.put("existence", List.of(
                new FieldSpec("essence", "prose", null),
                new FieldSpec("calendar", "prose", null),
                new FieldSpec("lifespan", "prose", null),
                new FieldSpec("death", "prose", null),
                new FieldSpec("disease_and_birth", "prose", null)));
        map.put("information", List.of(
                new FieldSpec("essence", "prose", null),
                new FieldSpec("info_speed", "prose", null),
                new FieldSpec("knowledge_medium", "prose", null),
                new FieldSpec("info_barriers", "prose", null),
                new FieldSpec("rumor_and_truth", "prose", null)));
        return map;
    }

    /**
     * 日常版 Schema：只覆盖与正常版不同的四个维度（space_time / information 同形）。
     *
     * @return 维度键 → 字段规格
     */
    private static Map<String, List<FieldSpec>> buildDailySchema() {
        Map<String, List<FieldSpec>> map = new LinkedHashMap<>();
        map.put("core_laws", List.of(
                new FieldSpec("essence", "prose", null),
                new FieldSpec("common_sense", "prose", null),
                new FieldSpec("rules", "table", List.of("name", "statement", "reason")),
                new FieldSpec("taboos", "list", null),
                new FieldSpec("rhythm", "prose", null)));
        map.put("daily_life", List.of(
                new FieldSpec("essence", "prose", null),
                new FieldSpec("household", "prose", null),
                new FieldSpec("neighbors", "prose", null),
                new FieldSpec("trades", "prose", null),
                new FieldSpec("crafts", "table", List.of("name", "who", "where", "when")),
                new FieldSpec("daily_route", "prose", null),
                new FieldSpec("manners", "prose", null)));
        map.put("history_culture", List.of(
                new FieldSpec("essence", "prose", null),
                new FieldSpec("major_events", "table", List.of("event", "era", "lasting_impact")),
                new FieldSpec("customs", "prose", null),
                new FieldSpec("festivals", "table", List.of("name", "when", "what")),
                new FieldSpec("food_and_talk", "prose", null),
                new FieldSpec("economy", "prose", null)));
        map.put("existence", List.of(
                new FieldSpec("essence", "prose", null),
                new FieldSpec("calendar", "prose", null),
                new FieldSpec("lifespan", "prose", null),
                new FieldSpec("death", "prose", null),
                new FieldSpec("disease_and_birth", "prose", null),
                new FieldSpec("daily_supplies", "prose", null)));
        return map;
    }

    /**
     * 取某模式下的维度 Schema（先查该模式表，再回落通用表）。
     *
     * @param mode   世界模式（可空按正常）
     *
     * @param dimKey 维度键
     *
     * @return 字段规格；未登记返回 {@code null}
     */
    private static List<FieldSpec> schemaOf(com.holzyn.actor.shared.view.WorldMode mode, String dimKey) {
        if (mode == com.holzyn.actor.shared.view.WorldMode.DAILY) {
            List<FieldSpec> daily = DAILY_DIMENSION_SCHEMA.get(dimKey);
            if (daily != null) {
                return daily;
            }
        }
        return DIMENSION_SCHEMA.get(dimKey);
    }

    /**
     * 校验并规范化一个维度的输出。
     *
     * @param dimKey 维度键（core_laws/space_time/...；决定校验 Schema）
     *
     * @param rawContent 模型输出的原始文本
     *
     * @return 规范化后的 JSON 文本（{@code {"&lt;dim&gt;": {...}}} 包裹形态）
     *
     * @throws BizException 校验失败（字段缺失/类型错误/JSON 无法修复）
     */
    public String validateAndRepair(String dimKey, String rawContent) {
        return validateAndRepair(com.holzyn.actor.shared.view.WorldMode.NORMAL, dimKey, rawContent);
    }

    /**
     * 按世界模式校验并规范化一个维度的输出。
     *
     * @param mode       世界模式（决定用哪套 Schema）
     *
     * @param dimKey     维度键（core_laws/space_time/daily_life/…）
     *
     * @param rawContent 模型输出的原始文本
     *
     * @return 规范化后的 JSON 文本（{@code {"&lt;dim&gt;": {...}}} 包裹形态）
     *
     * @throws BizException 校验失败（字段缺失/类型错误/JSON 无法修复）
     */
    public String validateAndRepair(com.holzyn.actor.shared.view.WorldMode mode, String dimKey,
                                    String rawContent) {
        if (rawContent == null || rawContent.isBlank()) {
            throw new BizException("维度「" + dimKey + "」输出为空");
        }
        String json = JsonUtil.extractJson(rawContent);
        if (json == null) {
            throw new BizException("维度「" + dimKey + "」未返回有效 JSON");
        }
        JsonNode root = parseWithRepair(json, dimKey);
        List<FieldSpec> specs = schemaOf(mode, dimKey);

        // 结构归一：接受 {"dim": {...}} 包裹 或 裸维度对象，统一为包裹形态
        JsonNode dim;
        if (root.isObject() && root.has(dimKey) && root.get(dimKey).isObject()) {
            dim = root.get(dimKey);
        } else if (root.isObject() && looksLikeDimension(root, specs)) {
            // 裸维度对象：自动补包裹（保持下游渲染/映射形态一致）
            dim = root;
        } else {
            throw new BizException("维度「" + dimKey + "」输出结构非法：应为 {" + dimKey + ": {...}}");
        }

        // 字段级校验 + 类型修复
        ObjectNode dimNode = (ObjectNode) dim;
        if (specs == null) {
            throw new BizException("维度「" + dimKey + "」无校验 Schema");
        }
        for (FieldSpec spec : specs) {
            JsonNode v = dimNode.get(spec.key);
            if (v == null || v.isNull()) {
                throw new BizException("维度「" + dimKey + "」缺少必填字段：" + spec.key);
            }
            switch (spec.type) {
                case "prose" -> {
                    if (!v.isTextual() || v.asText().isBlank()) {
                        throw new BizException("维度「" + dimKey + "」字段 " + spec.key + " 应为非空字符串");
                    }
                }
                case "list" -> {
                    if (!v.isArray()) {
                        throw new BizException("维度「" + dimKey + "」字段 " + spec.key + " 应为数组");
                    }
                    for (JsonNode item : v) {
                        if (!item.isTextual()) {
                            throw new BizException("维度「" + dimKey + "」字段 " + spec.key + " 数组元素应为字符串");
                        }
                    }
                }
                case "table" -> {
                    if (!v.isArray()) {
                        throw new BizException("维度「" + dimKey + "」字段 " + spec.key + " 应为对象数组");
                    }
                    for (JsonNode item : v) {
                        if (!item.isObject()) {
                            throw new BizException("维度「" + dimKey + "」字段 " + spec.key + " 数组元素应为对象");
                        }
                        for (String sub : spec.fieldKeys) {
                            JsonNode sv = item.get(sub);
                            if (sv == null || sv.isNull() || (sv.isTextual() && sv.asText().isBlank())) {
                                throw new BizException("维度「" + dimKey + "」字段 " + spec.key + " 元素缺少子键：" + sub);
                            }
                        }
                    }
                }
                default -> {
                    // 未知类型不校验
                }
            }
        }

        // essence 定调句：非空已校验；超长（>80）截断防膨胀
        JsonNode essence = dimNode.get("essence");
        if (essence != null && essence.isTextual() && essence.asText().length() > 80) {
            dimNode.put("essence", essence.asText().substring(0, 80));
        }

        // space_time.era 是「时代背景」单行字段：世界库 actor_world_setting.era 是 varchar(50)，
        // 超长会让向导第 2 步保存直接 400「时代背景最长 50 字符」，用户就卡在「进不去第三步」。
        // 提示词里已写 ≤50 字（软约束），这里是不信任模型的硬闸：在 AI 产物入口就截断，
        // 保证检查点 / 预览 / 落库 / 前端回填全都拿不到超长的 era。
        if ("space_time".equals(dimKey)) {
            JsonNode era = dimNode.get("era");
            if (era != null && era.isTextual()) {
                String text = era.asText().trim();
                if (text.length() > ERA_MAX_CHARS) {
                    dimNode.put("era", truncateAtSentence(text, ERA_MAX_CHARS));
                } else if (!text.equals(era.asText())) {
                    dimNode.put("era", text);
                }
            }
        }

        ObjectNode wrapped = MAPPER.createObjectNode();
        wrapped.set(dimKey, dimNode);
        return writeJson(wrapped);
    }

    /**
     * 判断裸对象是否「长得像本维度」（含 essence 或任一 Schema 字段）——避免把无关对象误当维度。
     */
    private boolean looksLikeDimension(JsonNode obj, List<FieldSpec> specs) {
        if (specs == null) {
            return false;
        }
        for (FieldSpec spec : specs) {
            if (obj.has(spec.key)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 解析 JSON；失败时自动修复（清洗尾随逗号 + 弯引号→ASCII 直引号）后重试。
     */
    JsonNode parseWithRepair(String json, String dimKey) {
        try {
            return MAPPER.readTree(json);
        } catch (Exception first) {
            String repaired = json
                    .replaceAll(",\\s*\\]", "]")
                    .replaceAll(",\\s*\\}", "}")
                    .replace('\u201C', '"')
                    .replace('\u201D', '"')
                    .replace('\u2018', '\'')
                    .replace('\u2019', '\'');
            try {
                return MAPPER.readTree(repaired);
            } catch (Exception e) {
                throw new BizException("维度「" + dimKey + "」JSON 解析失败（修复后仍非法）：" + e.getMessage());
            }
        }
    }

    /**
     * JSON 序列化（失败抛异常——校验通过的节点不应序列化失败）。
     */
    private String writeJson(ObjectNode node) {
        try {
            return MAPPER.writeValueAsString(node);
        } catch (Exception e) {
            throw new BizException("维度 JSON 序列化失败：" + e.getMessage());
        }
    }

    // ==================== character 工作流校验 ====================

    /** character 阵容输出键（roster 输出包裹形态：{"characters": [...]}） */
    public static final String ROSTER_KEY = "characters";

    /** character 深度输出键（depth 输出包裹形态：{"character_depth": {...}}） */
    public static final String DEPTH_KEY = "character_depth";

    /**
     * 校验并规范化角色阵容输出（agent_roster 节点）。
     * affiliation?, occupation?, tagline?}]}}——name/role 必填非空，其余字段可选
     * （宽松校验：阵容是「导演视角」的定位清单，细节留给逐角色深度生成）。
     * 输出统一为包裹形态（防裸数组）。</p>
     *
     * @param rawContent 模型输出的原始文本
     *
     * @return 规范化后的 JSON 文本（{"characters": [...]}）
     *
     * @throws BizException 校验失败
     */
    public String validateRoster(String rawContent) {
        if (rawContent == null || rawContent.isBlank()) {
            throw new BizException("角色阵容输出为空");
        }
        String json = JsonUtil.extractJson(rawContent);
        if (json == null) {
            throw new BizException("角色阵容未返回有效 JSON");
        }
        JsonNode root = parseWithRepair(json, "roster");
        JsonNode arr;
        if (root.isObject() && root.has(ROSTER_KEY) && root.get(ROSTER_KEY).isArray()) {
            arr = root.get(ROSTER_KEY);
        } else if (root.isArray()) {
            // 裸数组自动补包裹
            arr = root;
        } else {
            throw new BizException("角色阵容输出结构非法：应为 {\"characters\": [...]}");
        }
        if (arr.isEmpty()) {
            throw new BizException("角色阵容为空（characters 数组无元素）");
        }
        ObjectNode out = MAPPER.createObjectNode();
        var list = out.putArray(ROSTER_KEY);
        for (JsonNode item : arr) {
            if (!item.isObject()) {
                throw new BizException("角色阵容元素应为对象");
            }
            String name = item.path("name").asText("").trim();
            String role = item.path("role").asText("").trim();
            if (name.isBlank()) {
                throw new BizException("角色阵容元素缺少必填字段：name");
            }
            if (role.isBlank()) {
                throw new BizException("角色阵容元素缺少必填字段：role（角色定位）");
            }
            list.add(item);
        }
        return writeJson(out);
    }

    /**
     * 校验并规范化单个角色的深度档案输出（agent_character_depth batch 每角色）。
     * <p>结构（4 维度，映射 persona 11 维 v2 的 ①⑤⑦⑨⑪）：</p>
     * <pre>
     * skeleton.name 必填；beliefs 数组为字符串数组；deep/voice 为 prose。
     * 输出统一为包裹形态（防裸对象）。</p>
     *
     * @param rawContent 模型输出的原始文本
     *
     * @return 规范化后的 JSON 文本（{"character_depth": {...}}）
     *
     * @throws BizException 校验失败
     */
    public String validateCharacterDepth(String rawContent) {
        if (rawContent == null || rawContent.isBlank()) {
            throw new BizException("角色深度输出为空");
        }
        String json = JsonUtil.extractJson(rawContent);
        if (json == null) {
            throw new BizException("角色深度未返回有效 JSON");
        }
        JsonNode root = parseWithRepair(json, "character_depth");
        JsonNode depth;
        if (root.isObject() && root.has(DEPTH_KEY) && root.get(DEPTH_KEY).isObject()) {
            depth = root.get(DEPTH_KEY);
        } else if (root.isObject() && root.has("skeleton")) {
            depth = root;
        } else {
            throw new BizException("角色深度输出结构非法：应为 {\"character_depth\": {skeleton, beliefs, deep, voice}}");
        }
        ObjectNode depthNode = (ObjectNode) depth;
        // skeleton.name 必填
        JsonNode skeleton = depthNode.get("skeleton");
        if (skeleton == null || !skeleton.isObject()) {
            throw new BizException("角色深度缺少 skeleton（骨架）段");
        }
        String name = skeleton.path("name").asText("").trim();
        if (name.isBlank()) {
            throw new BizException("角色深度 skeleton.name 缺失（须与阵容角色名一致）");
        }
        // beliefs 数组字段校验（core_values/desires/fears/beliefs 为字符串数组，宽松：缺失可空）
        JsonNode beliefs = depthNode.get("beliefs");
        if (beliefs != null && beliefs.isObject()) {
            for (String key : new String[]{"core_values", "desires", "fears", "beliefs"}) {
                JsonNode v = beliefs.get(key);
                if (v != null && !v.isArray()) {
                    throw new BizException("角色深度 beliefs." + key + " 应为字符串数组");
                }
            }
        } else if (beliefs != null && !beliefs.isNull()) {
            throw new BizException("角色深度 beliefs 段应为对象");
        }
        // deep/voice 段存在性（宽松：缺失可空——模型偶尔会漏段，校验器不强求全量）
        for (String seg : new String[]{"deep", "voice"}) {
            JsonNode v = depthNode.get(seg);
            if (v != null && !v.isNull() && !v.isObject()) {
                throw new BizException("角色深度 " + seg + " 段应为对象");
            }
        }
        ObjectNode wrapped = MAPPER.createObjectNode();
        wrapped.set(DEPTH_KEY, depthNode);
        return writeJson(wrapped);
    }

    /**
     * 从校验通过的阵容 JSON 中读取角色数组（供 batch 执行器遍历；容错返回空列表）。
     *
     * @param rosterJson 校验后的阵容 JSON（{"characters": [...]}）
     *
     * @return 角色节点列表
     */
    public List<JsonNode> readRoster(String rosterJson) {
        List<JsonNode> out = new ArrayList<>();
        if (rosterJson == null || rosterJson.isBlank()) {
            return out;
        }
        try {
            JsonNode root = MAPPER.readTree(rosterJson);
            JsonNode arr = root.get(ROSTER_KEY);
            if (arr != null && arr.isArray()) {
                arr.forEach(out::add);
            }
        } catch (Exception ignored) {
            // 容错：解析失败按空列表
        }
        return out;
    }

    // ==================== character 工作流：关系网校验 ====================

    /** 关系网边数组键（{"relations":[...],"attached":[...]}） */
    public static final String RELATION_WEB_EDGES_KEY = "relations";

    /** 关系网待补槽位数组键 */
    public static final String RELATION_WEB_SLOTS_KEY = "attached";

    /** 空关系网（末次尝试放行时使用：世界继续，只是没有关系网） */
    public static final String EMPTY_RELATION_WEB = "{\"relations\":[],\"attached\":[]}";

    /**
     * Validates and normalizes the relation web output of the agent node.
     *
     * Tolerant in the same way as the roster: extract the JSON, repair it, then clean it element by
     * element. A malformed element (missing from/to/type, an unknown code, a non object) costs that
     * element and is counted, because one bad object in a long reply must not discard the whole web.
     * Only a payload nothing can be recovered from raises: an empty reply, a non object root, or an
     * object that carries neither array.
     *
     * Caps, anchor membership and age derivation are not enforced here. They need the cast, and they
     * live in the parser so one rule has one home.
     *
     * Returns normalized JSON with both arrays present, and raises when the reply is unusable.
     */
    public String validateRelationWeb(String rawContent) {
        if (rawContent == null || rawContent.isBlank()) {
            throw new BizException("关系网输出为空");
        }
        String json = JsonUtil.extractJson(rawContent);
        if (json == null) {
            throw new BizException("关系网未返回有效 JSON");
        }
        JsonNode root = parseWithRepair(json, "relation_web");
        if (!root.isObject()) {
            throw new BizException("关系网输出结构非法：应为 {\"relations\": [...], \"attached\": [...]}");
        }
        JsonNode relations = root.path(RELATION_WEB_EDGES_KEY);
        JsonNode attached = root.path(RELATION_WEB_SLOTS_KEY);
        if (!relations.isArray() && !attached.isArray()) {
            throw new BizException("关系网输出缺少 relations / attached 数组");
        }
        ObjectNode out = MAPPER.createObjectNode();
        var edgeArray = out.putArray(RELATION_WEB_EDGES_KEY);
        var slotArray = out.putArray(RELATION_WEB_SLOTS_KEY);
        int droppedEdges = 0;
        int droppedSlots = 0;
        if (relations.isArray()) {
            for (JsonNode item : relations) {
                if (!item.isObject()) {
                    droppedEdges++;
                    continue;
                }
                String from = item.path("from").asText("").trim();
                String to = item.path("to").asText("").trim();
                String code = RelationCodes.normalize(item.path("type").asText(""));
                if (from.isEmpty() || to.isEmpty() || code == null) {
                    droppedEdges++;
                    continue;
                }
                ObjectNode edge = edgeArray.addObject();
                edge.put("from", from);
                edge.put("to", to);
                edge.put("type", code);
                putText(edge, "label", item.path("label").asText(""));
                putText(edge, "note", item.path("note").asText(""));
                edge.put("cohabit", item.path("cohabit").asBoolean(false));
            }
        }
        if (attached.isArray()) {
            for (JsonNode item : attached) {
                if (!item.isObject()) {
                    droppedSlots++;
                    continue;
                }
                String anchor = item.path("anchor").asText("").trim();
                String code = RelationCodes.normalize(item.path("type").asText(""));
                if (anchor.isEmpty() || code == null) {
                    droppedSlots++;
                    continue;
                }
                ObjectNode slot = slotArray.addObject();
                slot.put("anchor", anchor);
                slot.put("type", code);
                putText(slot, "role", item.path("role").asText(""));
                putText(slot, "gender", item.path("gender").asText(""));
                putText(slot, "occupation", item.path("occupation").asText(""));
                putText(slot, "affiliation", item.path("affiliation").asText(""));
                putText(slot, "location", item.path("location").asText(""));
                slot.put("required", item.path("required").asBoolean(false));
                putText(slot, "note", item.path("note").asText(""));
                slot.put("cohabit", item.path("cohabit").asBoolean(false));
            }
        }
        if (droppedEdges > 0 || droppedSlots > 0) {
            log.warn("[worldgen] 关系网输出清洗：丢弃不可用元素 {} 条边、{} 个槽位", droppedEdges, droppedSlots);
        }
        return writeJson(out);
    }

    /** 写入非空文本字段（空串不落键，省下游判空）。 */
    private static void putText(ObjectNode node, String key, String value) {
        if (value != null && !value.isBlank()) {
            node.put(key, value.trim());
        }
    }

    // ==================== story-plan 工作流校验 ====================

    /** story-plan 故事引擎输出键（包裹形态：{"story_plan": {...}}） */
    public static final String STORY_PLAN_KEY = "story_plan";

    /** story-plan 风格档案输出键（包裹形态：{"style_profile": {...}}） */
    public static final String STYLE_PROFILE_KEY = "style_profile";

    /**
     * 校验并规范化故事引擎输出（agent_story_engine 节点）。
     * <p>结构（三层故事力学引擎·世界版，映射 bishu-novel novel-story-planner）：</p>
     * <pre>
     * 三段对象 + 各段 essence 必填非空（定向重试驱动修正）；其余字段类型校验宽松
     * （缺失可空——模型偶发漏段不强求全量，防过度重试）。输出统一为包裹形态。</p>
     *
     * @param rawContent 模型输出的原始文本
     *
     * @return 规范化后的 JSON 文本（{"story_plan": {...}}）
     *
     * @throws BizException 校验失败
     */
    public String validateStoryPlan(String rawContent) {
        if (rawContent == null || rawContent.isBlank()) {
            throw new BizException("故事引擎输出为空");
        }
        String json = JsonUtil.extractJson(rawContent);
        if (json == null) {
            throw new BizException("故事引擎未返回有效 JSON");
        }
        JsonNode root = parseWithRepair(json, "story_plan");
        JsonNode plan;
        if (root.isObject() && root.has(STORY_PLAN_KEY) && root.get(STORY_PLAN_KEY).isObject()) {
            plan = root.get(STORY_PLAN_KEY);
        } else if (root.isObject() && root.has("surface") && root.has("engine") && root.has("payoff")) {
            // 裸三层对象自动补包裹
            plan = root;
        } else {
            throw new BizException("故事引擎输出结构非法：应为 {\"story_plan\": {surface, engine, payoff}}");
        }
        ObjectNode planNode = (ObjectNode) plan;
        // 三段存在性 + 各段 essence 必填非空
        requireSegment(planNode, "surface", "显性层");
        requireSegment(planNode, "engine", "引擎层");
        requireSegment(planNode, "payoff", "兑现层");
        for (String seg : new String[]{"surface", "engine", "payoff"}) {
            JsonNode s = planNode.get(seg);
            String essence = s.path("essence").asText("").trim();
            if (essence.isBlank()) {
                throw new BizException("故事引擎 " + seg + " 段缺少 essence 定调句");
            }
        }
        // 类型校验（宽松：缺失可空，类型错误抛错驱动重试）
        checkStringArray(planNode.path("surface"), "world_tags");
        checkStringArray(planNode.path("payoff"), "tension_archetypes");
        checkObjectSegment(planNode.path("engine"), "conflict_layers");
        checkObjectSegment(planNode.path("engine"), "dual_story");
        JsonNode issues = planNode.get("issues");
        if (issues != null && !issues.isNull()) {
            if (!issues.isArray()) {
                throw new BizException("故事引擎 issues 应为数组");
            }
            for (JsonNode it : issues) {
                if (it.isObject()) {
                    String type = it.path("type").asText("");
                    if (!type.isBlank() && !"conflict".equals(type) && !"missing_info".equals(type)) {
                        throw new BizException("故事引擎 issues.type 非法：" + type);
                    }
                }
            }
        }
        ObjectNode wrapped = MAPPER.createObjectNode();
        wrapped.set(STORY_PLAN_KEY, planNode);
        return writeJson(wrapped);
    }

    /**
     * 校验并规范化风格档案输出（agent_style_profile 节点）。
     * <p>结构（世界风格宪法，映射 bishu-novel novel-style-profiler）：</p>
     * <pre>
     * "narrative_persona": "…", "commandments": ["…"], "genre_notes": "…"
     * tone/narrative_persona 必填非空；references/commandments 数组类型校验（缺失可空）。</p>
     *
     * @param rawContent 模型输出的原始文本
     *
     * @return 规范化后的 JSON 文本（{"style_profile": {...}}）
     *
     * @throws BizException 校验失败
     */
    public String validateStyleProfile(String rawContent) {
        if (rawContent == null || rawContent.isBlank()) {
            throw new BizException("风格档案输出为空");
        }
        String json = JsonUtil.extractJson(rawContent);
        if (json == null) {
            throw new BizException("风格档案未返回有效 JSON");
        }
        JsonNode root = parseWithRepair(json, "style_profile");
        JsonNode profile;
        if (root.isObject() && root.has(STYLE_PROFILE_KEY) && root.get(STYLE_PROFILE_KEY).isObject()) {
            profile = root.get(STYLE_PROFILE_KEY);
        } else if (root.isObject() && root.has("tone")) {
            // 裸风格对象自动补包裹
            profile = root;
        } else {
            throw new BizException("风格档案输出结构非法：应为 {\"style_profile\": {tone, ...}}");
        }
        ObjectNode profileNode = (ObjectNode) profile;
        String tone = profileNode.path("tone").asText("").trim();
        if (tone.isBlank()) {
            throw new BizException("风格档案缺少 tone（一句话基调定位）");
        }
        String persona = profileNode.path("narrative_persona").asText("").trim();
        if (persona.isBlank()) {
            throw new BizException("风格档案缺少 narrative_persona（叙事人格）");
        }
        JsonNode refs = profileNode.get("references");
        if (refs != null && !refs.isNull()) {
            if (!refs.isArray()) {
                throw new BizException("风格档案 references 应为数组");
            }
            for (JsonNode it : refs) {
                if (!it.isObject()) {
                    throw new BizException("风格档案 references 元素应为对象");
                }
            }
        }
        checkStringArray(profileNode, "commandments");
        JsonNode genreNotes = profileNode.get("genre_notes");
        if (genreNotes != null && !genreNotes.isNull() && !genreNotes.isTextual()) {
            throw new BizException("风格档案 genre_notes 应为字符串");
        }
        ObjectNode wrapped = MAPPER.createObjectNode();
        wrapped.set(STYLE_PROFILE_KEY, profileNode);
        return writeJson(wrapped);
    }

    /** 校验对象段存在且为对象（缺失可空——宽松；类型错误抛错）。 */
    private void requireSegment(ObjectNode planNode, String key, String label) {
        JsonNode seg = planNode.get(key);
        if (seg == null || seg.isNull() || !seg.isObject()) {
            throw new BizException("故事引擎缺少" + label + "段：" + key);
        }
    }

    /** 校验对象字段（缺失可空；非对象抛错）。 */
    private void checkObjectSegment(JsonNode parent, String key) {
        JsonNode v = parent == null ? null : parent.get(key);
        if (v == null || v.isNull()) {
            return;
        }
        if (!v.isObject()) {
            throw new BizException("故事引擎 " + key + " 应为对象");
        }
    }

    /** 校验字符串数组字段（缺失可空；非数组或含非字符串抛错）。 */
    private void checkStringArray(JsonNode parent, String key) {
        JsonNode v = parent == null ? null : parent.get(key);
        if (v == null || v.isNull()) {
            return;
        }
        if (!v.isArray()) {
            throw new BizException("字段 " + key + " 应为字符串数组");
        }
        for (JsonNode item : v) {
            if (!item.isTextual()) {
                throw new BizException("字段 " + key + " 数组元素应为字符串");
            }
        }
    }

    /**
     * 从校验通过的故事引擎 JSON 读取 story_plan 对象（供落库/渲染服务；容错返回 null）。
     *
     * @param storyPlanJson 校验后的故事引擎 JSON（{"story_plan": {...}}）
     *
     * @return story_plan 对象节点（解析失败返回 null）
     */
    public JsonNode readStoryPlan(String storyPlanJson) {
        if (storyPlanJson == null || storyPlanJson.isBlank()) {
            return null;
        }
        try {
            JsonNode root = MAPPER.readTree(storyPlanJson);
            return root.get(STORY_PLAN_KEY);
        } catch (Exception ignored) {
            return null;
        }
    }

    /**
     * 从校验通过的风格档案 JSON 读取 style_profile 对象（供落库/渲染服务；容错返回 null）。
     *
     * @param styleJson 校验后的风格档案 JSON（{"style_profile": {...}}）
     *
     * @return style_profile 对象节点（解析失败返回 null）
     */
    public JsonNode readStyleProfile(String styleJson) {
        if (styleJson == null || styleJson.isBlank()) {
            return null;
        }
        try {
            JsonNode root = MAPPER.readTree(styleJson);
            return root.get(STYLE_PROFILE_KEY);
        } catch (Exception ignored) {
            return null;
        }
    }
}
