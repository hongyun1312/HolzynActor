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

package com.holzyn.actor.shared.dto.platform;

import java.util.ArrayList;
import java.util.List;

/**
 * 提示词模板变量集合（替代 {@code Map<String, Object>} 契约面）。
 *
 * <p><b>为什么是 List 不是 Map</b>：契约签名禁 Map（V1.2.0 §5.2）。既然只能有序序列，
 * 就把「顺序也是语义」这件事用起来：同一模板同一批变量在日志/快照里顺序稳定，便于比对。</p>
 *
 * <p><b>为什么值只有 String</b>：记忆侧 4 个服务的模板变量实测全部是文本（模糊度、层级名、
 * 正文、场景、紧迫度）。把类型放宽成 {@code Object} 就退回了「什么都能塞」——那正是这次要消掉的东西。
 * 真出现数值变量时，调用方在边界上格式化（{@code String.valueOf}），格式稳定且可断言。</p>
 *
 * @param items 有序键值对（非空，可为空列表）
 */
public record PromptVars(List<PromptVar> items) {

    /**
     * 规范构造：防御性拷贝 + 归一成不可变列表。
     *
     * @param items 有序键值对
     */
    public PromptVars {
        items = items == null ? List.of() : List.copyOf(items);
    }

    /**
     * 空变量集合。
     *
     * @return 不含任何变量的实例
     */
    public static PromptVars empty() {
        return new PromptVars(List.of());
    }

    /**
     * 从 {@code Map} 转换（只用于<b>实现内部</b>的边界适配）。
     *
     * <p>为什么这个工厂能收 {@code Map}：契约签名禁 Map，而这里是 dto 的静态转换方法，
     * 不构成契约面。它的存在只为一件事——让调用方继续用自己的 {@code Map.of(...)} 组装变量，
     * 在<b>调用契约的那一行</b>转一次，而不是把 200 处调用点全部改写。</p>
     *
     * <p>null 值原样保留（渲染层按空串处理），顺序取 Map 的迭代序（{@code LinkedHashMap} 调用方保序）。</p>
     *
     * @param map 变量映射（可空）
     *
     * @return 变量集合（{@code null} → {@link #empty()}）
     */
    public static PromptVars fromMap(java.util.Map<String, ?> map) {
        if (map == null || map.isEmpty()) {
            return empty();
        }
        List<PromptVar> items = new ArrayList<>(map.size());
        for (java.util.Map.Entry<String, ?> e : map.entrySet()) {
            Object value = e.getValue();
            items.add(new PromptVar(e.getKey(), value == null ? null : String.valueOf(value)));
        }
        return new PromptVars(items);
    }

    /**
     * 成对构造（{@code key1, value1, key2, value2, …}）。
     *
     * <p>为什么不用可变 builder：模板变量最多 5 个，成对传入一眼能看出「键值有没有错位」。
     * 参数个数为奇数时直接抛——静默取最后一个键会让模板渲染出空占位符，且不会有任何报错。</p>
     *
     * @param pairs 键值交替的变长参数
     *
     * @return 变量集合
     *
     * @throws IllegalArgumentException 参数个数为奇数
     */
    public static PromptVars of(String... pairs) {
        if (pairs == null || pairs.length == 0) {
            return empty();
        }
        if (pairs.length % 2 != 0) {
            throw new IllegalArgumentException("PromptVars.of 需要成对的 key/value，实际参数个数=" + pairs.length);
        }
        List<PromptVar> items = new ArrayList<>(pairs.length / 2);
        for (int i = 0; i < pairs.length; i += 2) {
            items.add(new PromptVar(pairs[i], pairs[i + 1]));
        }
        return new PromptVars(items);
    }
}
