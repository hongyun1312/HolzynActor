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

package com.holzyn.actor.domain.world.support;

/**
 * JSON 字段取值工具（Jackson 版，留在 legacy）。
 * <p> 拆分说明：原 {@code common.JsonUtil} 同时承担「纯文本裁剪」与「Jackson 取值」两件事，
 * 前者已下沉为 {@link com.holzyn.actor.shared.util.JsonUtil}（零第三方依赖，插件可直接用），
 * 后者需要 Jackson 运行期依赖，留在 legacy；需要它的调用点（世界演化归档回填）显式引用本类。</p>
 */
public final class JsonField {

    /** 工具类禁止实例化 */
    private JsonField() {
    }

    /**
     * 从 JSON 文本中提取指定顶层字段的字符串值。
     * <p>用于在无需完整反序列化时快速取单个字段（解析失败返回 null，不抛异常）。</p>
     *
     * @param json 合法 JSON 对象文本
     *
     * @param field 顶层字段名
     *
     * @return 字段字符串值（字段缺失/非文本/解析失败返回 null）
     */
    public static String extractField(String json, String field) {
        if (json == null || field == null) {
            return null;
        }
        try {
            tools.jackson.databind.JsonNode node = new tools.jackson.databind.ObjectMapper().readTree(json);
            tools.jackson.databind.JsonNode v = node.get(field);
            return v == null || v.isNull() ? null : v.asText();
        } catch (Exception e) {
            return null;
        }
    }
}
