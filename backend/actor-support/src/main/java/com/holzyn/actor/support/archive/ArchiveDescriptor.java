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

import java.util.List;
import java.util.Optional;

/**
 * {@code .holzyn} 归档包的容器清单（包根目录下的 {@code package.json}）。
 *
 * <p><b>与世界的 {@code manifest.json} 的分工</b>：{@code manifest.json} 是"世界目录"的自描述
 * （worldUid、dbFile、资源子目录），只在世界包里出现；{@code package.json} 是"归档包"的自描述，
 * 只回答一件事——这个包装了什么。两者刻意分离：容器要能装非世界的产物，而世界目录格式不该为了
 * 容纳别的模块被反复加字段。</p>
 *
 * <p><b>向后兼容</b>：本版本之前导出的 {@code .holzyn} 里没有 {@code package.json}，读取方按
 * "只含世界"处理（见 {@link ArchivePackage#readDescriptor(java.nio.file.Path)} 的空值语义）。</p>
 *
 * <p>所属构件：actor-support（技术支撑，无业务语义）</p>
 *
 * @param format          容器格式标识（{@link ArchivePackage#FORMAT}）
 * @param formatVersion   容器格式版本（{@link ArchivePackage#FORMAT_VERSION}）
 * @param createdAt       打包时间（ISO-8601 本地时间字符串，可空）
 * @param producer        产出方版本（应用版本号，仅诊断）
 * @param contents        包内容块列表（至少一块；顺序即写入顺序）
 */
public record ArchiveDescriptor(String format, String formatVersion, String createdAt,
                                String producer, List<ArchiveContent> contents) {

    /**
     * 空内容块列表安全化。
     *
     * @param contents 原始列表（可空）
     *
     * @return 不可变列表（非空）
     */
    public static List<ArchiveContent> safeContents(List<ArchiveContent> contents) {
        if (contents == null || contents.isEmpty()) {
            return List.of();
        }
        return contents.stream().filter(c -> c != null).toList();
    }

    /**
     * 是否包含给定类型的内容块。
     *
     * @param kind 内容类型
     *
     * @return true=包含
     */
    public boolean has(String kind) {
        return find(kind).isPresent();
    }

    /**
     * 取第一个给定类型的内容块。
     *
     * @param kind 内容类型
     *
     * @return 内容块；不存在时为空
     */
    public Optional<ArchiveContent> find(String kind) {
        for (ArchiveContent content : safeContents(contents)) {
            if (content.isKind(kind)) {
                return Optional.of(content);
            }
        }
        return Optional.empty();
    }

    /**
     * 规范化后的内容类型集合（小写、去重、保持声明顺序）。
     *
     * @return 类型列表（非空）
     */
    public List<String> kinds() {
        return safeContents(contents).stream().map(ArchiveContent::normalizedKind)
                .filter(kind -> !kind.isEmpty()).distinct().toList();
    }
}
