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

package com.holzyn.actor.shared.spi;


import java.util.List;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 插件描述符（R4a；{@link ActorModule} 的不可变快照，施工图 §5.5）。
 *
 * <p><b>为什么不直接传注解实例</b>：注解实例是 JDK 代理，既不能排序（没有 {@code equals} 之外的
 * 顺序语义）、也不能安全地跨线程缓存；而且它有 {@code Class} 引用——把「模块声明类」塞进描述符
 * 会让端点、日志、事件都间接持有类对象。描述符是纯数据，可以随便传。</p>
 *
 * <p><b>为什么 {@code requires} 是 {@code List<String>} 而不是 {@code Set}</b>：顺序即诊断信息。
 * 容器失败时说「world 需要 shared, map」比说「需要一个集合」有用；去重交给构造器做，
 * 保留首次出现的次序。</p>
 *
 * @param id 模块 ID（非空）
 * @param name 展示名（空则等于 {@code id}）
 * @param order 启动顺序提示（≥ 0，仅用于展示排序）
 * @param requires 依赖模块 ID（去重、保序、不可变）
 * @param basePackages 拥有的包前缀（去重、保序、不可变）
 * @param transitionPackages 认领的过渡包（去重、保序、不可变）
 * @param artifact Maven artifactId（空则回落 {@code actor-module-<id>}）
 * @param version 构件版本（未知时为 {@code dev}）
 */
@FrozenApi(since = "1.2.0", owner = "runtime", status = FrozenApi.Status.DRAFT,
        note = "R4a 新增：纯数据、无 Bean 引用；字段只增不改，新增字段必须有默认值")
public record PluginDescriptor(
        String id,
        String name,
        int order,
        List<String> requires,
        List<String> basePackages,
        List<String> transitionPackages,
        String artifact,
        String version) {

    /**
     * 归一化：去空白、去重保序、补齐默认值。
     *
     * <p>为什么在契约层做而不是在容器里做：15 个声明类由 15 个人分别写，漏写 {@code id}、
     * 大小写不一致、重复包名这些错误越早归一越好；构造器是唯一入口，容器拿到的永远是可用的描述符。</p>
     */
    public PluginDescriptor {
        id = normalizeId(id);
        name = (name == null || name.isBlank()) ? id : name.trim();
        order = Math.max(0, order);
        requires = distinct(requires);
        basePackages = distinct(basePackages);
        transitionPackages = distinct(transitionPackages);
        artifact = (artifact == null || artifact.isBlank()) ? "actor-module-" + id : artifact.trim();
        version = (version == null || version.isBlank()) ? "dev" : version.trim();
    }

    /**
     * 该描述符是否认领某个类所在包（最长前缀由容器在全部模块间比较，本方法只做单模块判定）。
     *
     * <p>包边界必须按 {@code .} 对齐：{@code com.a.map} 不能认领 {@code com.a.mapgen}——
     * 少了这个判断，map 模块会把 mapgen 的 Bean 全算成自己的（R3 的包名就是这种「同前缀不同模块」）。</p>
     *
     * @param packageName 类的包名（非空）
     * @return true 表示该包属于本模块
     */
    public boolean owns(String packageName) {
        if (packageName == null || packageName.isBlank()) {
            return false;
        }
        return matches(packageName, basePackages) || matches(packageName, transitionPackages);
    }

    private static boolean matches(String packageName, List<String> prefixes) {
        for (String prefix : prefixes) {
            if (packageName.equals(prefix) || packageName.startsWith(prefix + ".")) {
                return true;
            }
        }
        return false;
    }

    private static String normalizeId(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("ActorModule.id 不得为空（模块自述的唯一标识）");
        }
        return raw.trim();
    }

    private static List<String> distinct(List<String> values) {
        if (values == null || values.isEmpty()) {
            return List.of();
        }
        return values.stream()
                .filter(value -> value != null && !value.isBlank())
                .map(String::trim)
                .distinct()
                .toList();
    }
}
