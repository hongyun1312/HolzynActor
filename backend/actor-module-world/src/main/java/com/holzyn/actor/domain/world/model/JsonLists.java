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

package com.holzyn.actor.domain.world.model;

import tools.jackson.databind.ObjectMapper;

import java.util.List;

/**
 * 世界域 JSON 列表列的解析/序列化（{@code involved_entities} / {@code involved_characters} /
 * {@code event_ids} / {@code tags} 这几列存的是 JSON 文本）。
 *
 * <p><b>为什么单独一个类</b>：这三个方法原本是 {@code WorldMemoryService} 的 <b>static</b> 成员，
 * 于是 {@code vo.WorldChronicleVO} 只能全限定调用
 * {@code com.holzyn.actor.domain.world.service.WorldMemoryService.parseStringList(...)}——
 * 一条「为了两行 JSON 解析而依赖整个服务包」的边，正好把 {@code vo} 包卡在 legacy 里迁不出去。
 * 把它们搬进 {@code model}（纯数据、零依赖）后方向变成 {@code vo → model} 与
 * {@code service → model}，两个包都不再互相依赖。</p>
 *
 * <p><b>为什么不各写一份</b>：AGENTS §8.1.6「单一判定入口不得复制」。解析口径（非法/空 → 空列表）
 * 只在这里定义一次；{@code WorldMemoryService} 保留同名 static 方法，内部委托到本类，
 * 既有 2 处内部调用点与任何外部调用点行为零变化。</p>
 *
 * <p><b>为什么自带 {@code MAPPER} 而不是注入</b>：调用方一个是 VO 的静态工厂、另一个是服务的静态
 * 工具方法，都没有实例可注入。Jackson 3 的 {@code ObjectMapper} 无状态、线程安全，静态复用即可；
 * 与 {@code WorldMemoryService} 里原有的静态 MAPPER 完全同构。</p>
 */
public final class JsonLists {

    /** 共享解析器（无状态，线程安全）。 */
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private JsonLists() {
    }

    /**
     * 解析字符串列表（JSON 文本 → 列表）。
     *
     * @param json JSON 文本（可空）
     *
     * @return 字符串列表；{@code null}/空白/非法 JSON 一律返回空列表（永不 {@code null}）
     */
    public static List<String> parseStringList(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return MAPPER.readValue(json,
                    MAPPER.getTypeFactory().constructCollectionType(List.class, String.class));
        } catch (Exception e) {
            return List.of();
        }
    }

    /**
     * 解析 Long 列表（JSON 文本 → 列表）。
     *
     * @param json JSON 文本（可空）
     *
     * @return Long 列表；{@code null}/空白/非法 JSON 一律返回空列表（永不 {@code null}）
     */
    public static List<Long> parseLongList(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return MAPPER.readValue(json,
                    MAPPER.getTypeFactory().constructCollectionType(List.class, Long.class));
        } catch (Exception e) {
            return List.of();
        }
    }

    /**
     * 序列化列表为 JSON 文本（空列表 → {@code null}，保持「列里存 null 而不是 "[]"」的既有口径）。
     *
     * @param list 列表（可空）
     *
     * @return JSON 文本；空列表或序列化失败返回 {@code null}
     */
    public static String toJson(List<?> list) {
        if (list == null || list.isEmpty()) {
            return null;
        }
        try {
            return MAPPER.writeValueAsString(list);
        } catch (Exception e) {
            return null;
        }
    }
}
