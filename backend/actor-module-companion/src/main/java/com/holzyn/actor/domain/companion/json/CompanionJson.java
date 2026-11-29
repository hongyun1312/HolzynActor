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

package com.holzyn.actor.domain.companion.json;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 陪伴域的 JSON 读写小工具（瞬态情绪、分段记录、心情快照）。
 *
 * <p><b>为什么集中一处</b>：这些列存的是"结构化但会演进"的内容（情绪维度会加、分段字段会变）。
 * 每处各写一遍 {@code readTree}，解析失败时的兜底就会各不相同——一处返回空表、一处抛异常，
 * 症状是"某天开始她的心情全是 0"，而库里明明有值。</p>
 *
 * <p><b>为什么解析失败一律返回空值而不是抛</b>：这些字段是展示与语气用的，读不出来最多是这一轮
 * 少一点细节；把"某列 JSON 写坏了"升级成"她不能说话了"，代价和收益不成比例。</p>
 */
public final class CompanionJson {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private CompanionJson() {
    }

    /**
     * 序列化为 JSON。
     *
     * @param value 任意可序列化对象
     *
     * @return JSON 文本；失败返回 null
     */
    public static String write(Object value) {
        if (value == null) {
            return null;
        }
        try {
            return MAPPER.writeValueAsString(value);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /**
     * 解析 JSON 文本。
     *
     * @param json 文本（可空）
     *
     * @return 根节点；空或非法时返回 null
     */
    public static JsonNode read(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return MAPPER.readTree(json);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /**
     * 读「键 → 数值」映射（瞬态情绪）。
     *
     * @param json JSON 文本（可空）
     *
     * @return 映射（非空；非法内容返回空表）
     */
    public static Map<String, Double> readDoubleMap(String json) {
        JsonNode root = read(json);
        Map<String, Double> out = new LinkedHashMap<>();
        if (root == null || !root.isObject()) {
            return out;
        }
        root.properties().forEach(entry -> {
            JsonNode value = entry.getValue();
            if (value != null && value.isNumber()) {
                out.put(entry.getKey(), value.doubleValue());
            }
        });
        return out;
    }

    /**
     * 写分段记录（每段的文本 + 发出时刻）。
     *
     * @param segments 分段（非空）
     *
     * @return JSON 文本
     */
    public static String writeSegments(List<Segment> segments) {
        if (segments == null || segments.isEmpty()) {
            return null;
        }
        List<Map<String, Object>> rows = new ArrayList<>(segments.size());
        for (Segment segment : segments) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("text", segment.text());
            row.put("at", segment.atEpochMilli());
            rows.add(row);
        }
        return write(rows);
    }

    /**
     * 读分段记录。
     *
     * @param json JSON 文本（可空）
     *
     * @return 分段列表（非法内容返回空表）
     */
    public static List<Segment> readSegments(String json) {
        JsonNode root = read(json);
        List<Segment> out = new ArrayList<>();
        if (root == null || !root.isArray()) {
            return out;
        }
        for (JsonNode item : root) {
            JsonNode text = item.get("text");
            JsonNode at = item.get("at");
            if (text != null && text.isString() && !text.asText().isBlank()) {
                out.add(new Segment(text.asText(), at == null || !at.isNumber() ? 0L : at.longValue()));
            }
        }
        return out;
    }

    /**
     * 一段发出去的话。
     *
     * @param text 文本
     *
     * @param atEpochMilli 发出时刻（Unix 毫秒）
     */
    public record Segment(String text, long atEpochMilli) {
    }
}
