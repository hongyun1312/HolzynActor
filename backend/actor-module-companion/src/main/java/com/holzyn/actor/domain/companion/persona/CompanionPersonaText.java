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

package com.holzyn.actor.domain.companion.persona;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

import java.util.ArrayList;
import java.util.List;

/**
 * 人设档案（JSON）与提示词正文之间的唯一转换点：分维渲染、底线抽取、模板合并。
 *
 * <p><b>为什么按维渲染而不是把 JSON 塞进提示词</b>：模型看得懂 JSON，但会把花括号与字段名
 * 当成"某份数据"而对它保持距离；同一份内容写成一行行"身份：…／性格：…"，它才会当成"我是谁"来演。
 * 渲染只取档案里有的文本，不做任何补全——档案里没有的就是没有，不替用户编。</p>
 *
 * <p><b>为什么维键与世界侧角色卡同名</b>：陪伴角色与世界角色共用一套档案词汇（身份、性格、说话方式…），
 * 同一份人设换到世界里当 NPC 时不用翻译。陪伴特有而世界侧没有的只有两维：{@code relationship}
 * （她与对方的关系）与 {@code boundaries}（她不做的事）——后者不进"你是谁"，单独进设定卡的底线段。</p>
 *
 * <p><b>为什么解析失败不报错</b>：人设是用户手写的 JSON，写坏了很常见（多一个逗号、少一个引号）。
 * 那时对话仍然要能进行，退回模板自述段落即可——把"人设格式错"升级成"她不能说话了"，
 * 用户会以为整个功能坏了。</p>
 */
public final class CompanionPersonaText {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** 底线维的键（单独抽取，不参与"你是谁"的正文）。 */
    private static final String KEY_BOUNDARIES = "boundaries";

    /**
     * 人设维度：档案键、显示标题、兼容的旧键。
     *
     * <p>顺序即提示词里的渲染顺序：先"她是谁"，再"她怎么说话"，最后才是"补充"。
     * 早期档案只写了 {@code speech_style} 等旧键，别名让老档案照常渲染，不必迁移数据。</p>
     */
    private record Dim(String key, String title, List<String> aliases) {
    }

    /** 全部维度（渲染顺序固定，改顺序等于改提示词）。 */
    private static final List<Dim> DIMS = List.of(
            new Dim("identity", "身份", List.of()),
            new Dim("appearance", "外形", List.of()),
            new Dim("personality", "性格", List.of()),
            new Dim("values", "在意的事", List.of()),
            new Dim("voice", "说话方式", List.of("speech_style")),
            new Dim("habits", "日常", List.of()),
            new Dim("quirks", "小习惯", List.of()),
            new Dim("ability", "会的", List.of()),
            new Dim("experience", "来历", List.of("background")),
            new Dim("interests", "喜欢", List.of()),
            new Dim("dislikes", "不喜欢", List.of()),
            new Dim("relationship", "和对方的关系", List.of()),
            new Dim("notes", "补充", List.of()));

    private CompanionPersonaText() {
    }

    /**
     * 渲染"她是谁"的正文（分维一行一条）。
     *
     * @param json 人设档案 JSON（可空/可非法）
     *
     * @param fallback 解析不出任何维度时使用的兜底正文（非空）
     *
     * @return 分维正文；一维都取不到时返回 {@code fallback}
     */
    public static String render(String json, String fallback) {
        JsonNode root = parse(json);
        if (root == null) {
            return fallback;
        }
        List<String> lines = new ArrayList<>();
        for (Dim dim : DIMS) {
            String value = valueOf(root, dim);
            if (value != null) {
                lines.add("- " + dim.title() + "：" + value);
            }
        }
        return lines.isEmpty() ? fallback : String.join("\n", lines);
    }

    /**
     * 取"她不做的事"（逐条，进设定卡底线段）。
     *
     * @param json 人设档案 JSON（可空/可非法）
     *
     * @return 底线条目（不可变；没有则为空列表）
     */
    public static List<String> boundaries(String json) {
        JsonNode root = parse(json);
        if (root == null) {
            return List.of();
        }
        return List.copyOf(items(root.get(KEY_BOUNDARIES)));
    }

    /**
     * 把用户填的几维合并到模板档案上（用于新建角色）。
     *
     * <p><b>为什么是合并而不是替换</b>：新建时用户往往只写一句"她是谁"。若整份替换，模板里的性格、
     * 说话方式、日常会一起消失，她就只剩一句自我介绍——这正是"预设内容太少"的实际来源。
     * 合并只覆盖用户真正填了的维，空值与空串一律跳过（跳过而不是清空，避免一个没填的输入框抹掉模板）。</p>
     *
     * @param baseJson 模板档案 JSON（非空）
     *
     * @param overrideJson 用户填写的档案 JSON（可空/可非法）
     *
     * @return 合并后的档案 JSON（非空）
     */
    public static String merge(String baseJson, String overrideJson) {
        JsonNode override = parse(overrideJson);
        if (override == null) {
            return baseJson;
        }
        JsonNode base = parse(baseJson);
        if (base == null) {
            return overrideJson;
        }
        ObjectNode merged = (ObjectNode) base.deepCopy();
        for (String key : override.propertyNames()) {
            JsonNode value = override.get(key);
            if (value == null || isBlank(value)) {
                continue;
            }
            merged.set(key, value.deepCopy());
        }
        try {
            return MAPPER.writeValueAsString(merged);
        } catch (RuntimeException e) {
            return baseJson;
        }
    }

    /** 解析成对象节点；空/非法/非对象一律返回 {@code null}。 */
    private static JsonNode parse(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            JsonNode root = MAPPER.readTree(json);
            return root != null && root.isObject() ? root : null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** 取一维的文本：先找正式键，再找兼容旧键；数组按"、"连接。 */
    private static String valueOf(JsonNode root, Dim dim) {
        String value = textOf(root.get(dim.key()));
        if (value != null) {
            return value;
        }
        for (String alias : dim.aliases()) {
            String legacy = textOf(root.get(alias));
            if (legacy != null) {
                return legacy;
            }
        }
        return null;
    }

    /** 节点 → 一行文本（字符串原样、数组用"、"连接、其余忽略）。 */
    private static String textOf(JsonNode node) {
        if (node == null) {
            return null;
        }
        if (node.isString()) {
            String value = node.asString();
            return value == null || value.isBlank() ? null : value.trim();
        }
        if (node.isArray()) {
            List<String> parts = items(node);
            return parts.isEmpty() ? null : String.join("、", parts);
        }
        return null;
    }

    /** 节点 → 条目列表（数组逐项、字符串按换行切、其余忽略）。 */
    private static List<String> items(JsonNode node) {
        List<String> parts = new ArrayList<>();
        if (node == null) {
            return parts;
        }
        if (node.isArray()) {
            for (JsonNode item : node) {
                if (item.isString()) {
                    addItem(parts, item.asString());
                }
            }
            return parts;
        }
        if (node.isString()) {
            for (String line : node.asString().split("\n")) {
                addItem(parts, line);
            }
        }
        return parts;
    }

    private static void addItem(List<String> parts, String value) {
        if (value != null && !value.isBlank()) {
            parts.add(value.trim());
        }
    }

    /** 该维是否等于空（空串、纯空白、空数组都算空）。 */
    private static boolean isBlank(JsonNode node) {
        if (node == null || node.isNull()) {
            return true;
        }
        if (node.isString()) {
            String value = node.asString();
            return value == null || value.isBlank();
        }
        if (node.isArray()) {
            return node.isEmpty();
        }
        return false;
    }
}
