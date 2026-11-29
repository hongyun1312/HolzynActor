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

package com.holzyn.actor.support.archive;

import java.util.Map;

/**
 * 归档包内的一个内容块描述（{@code package.json} 里 {@code contents} 数组的一项）。
 *
 * <p><b>为什么包要自述内容</b>：{@code .holzyn} 是跨设备搬运的容器，同一个扩展名可能装着世界、
 * 陪伴角色档案，或将来别的模块的产物。读取方不该靠"猜文件是否存在"来判断包是什么——那会让
 * "包里没有我要的东西"与"包坏了"变成同一种失败。每块内容在这里登记类型、版本与相对路径，
 * 读取方按 {@link #kind()} 挑自己认识的那块，其余原样忽略。</p>
 *
 * <p><b>为什么 {@code path} 是相对路径</b>：与世界的 manifest 同一条铁律——包里不允许出现
 * 绝对路径，否则整个包就与某台机器绑定，"拷走即带走"立刻失效。</p>
 *
 * <p>所属构件：actor-support（技术支撑，无业务语义）</p>
 *
 * @param kind    内容类型（如 {@code world} / {@code companion}），大小写敏感、由提供方定义
 * @param version 该类型内容的格式版本（读取方据此拒绝比自己新的内容）
 * @param path    包内相对路径（目录或单文件；空表示包根）
 * @param label   展示名（世界名 / 角色名，仅用于导入预览与日志）
 * @param counts  行数/条目数快照（仅供预览展示与导入后核对，不参与兼容性判定）
 * @param sha256  该块主体的 sha256（可空；用于"导出的包有没有被改动过"的核对）
 */
public record ArchiveContent(String kind, String version, String path, String label,
                             Map<String, Long> counts, String sha256) {

    /**
     * 规范化的内容类型（小写去空白）。
     *
     * @return 可直接比较的类型名；空返回空串
     */
    public String normalizedKind() {
        return kind == null ? "" : kind.trim().toLowerCase(java.util.Locale.ROOT);
    }

    /**
     * 是否是给定类型。
     *
     * @param expected 期望类型（如 {@code companion}）
     *
     * @return true=匹配（大小写不敏感）
     */
    public boolean isKind(String expected) {
        return expected != null && normalizedKind().equals(expected.trim().toLowerCase(java.util.Locale.ROOT));
    }

    /**
     * 规范化后的相对路径（统一 {@code /}，去掉前导 {@code ./} 与分隔符）。
     *
     * @return 相对路径；空返回空串（表示包根）
     */
    public String normalizedPath() {
        if (path == null || path.isBlank()) {
            return "";
        }
        String p = path.trim().replace('\\', '/');
        while (p.startsWith("./")) {
            p = p.substring(2);
        }
        while (p.startsWith("/")) {
            p = p.substring(1);
        }
        while (p.endsWith("/")) {
            p = p.substring(0, p.length() - 1);
        }
        return p;
    }
}
