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

package com.holzyn.actor.support.persistence;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/**
 * 整数布尔 ↔ 数据库 boolean 的属性转换器（R5-A2）。
 *
 * <p><b>为什么需要它</b>：R5 把 20 张表的 31 个「用 {@code integer} 模拟布尔」的列改成了
 * 真正的 {@code boolean}（设计文档 §7.4、验收 L7-4）。但这些字段在 Java 侧被 200+ 处
 * 调用点当作 {@code 0/1} 使用，且部分 DTO 直接把它们序列化给前端（前端按 {@code 0/1} 判断）。
 * 一次性把 Java 字段改成 {@code Boolean} 会把「数据库类型规范」变成「HTTP 契约 + 前端行为变更」，
 * 与 R5「行为零变化」的批次判据冲突。</p>
 *
 * <p><b>做法</b>：数据库列保持 {@code boolean}，实体字段保持 {@code Integer}，中间加本转换器。
 * 于是：</p>
 * <ul>
 *   <li>写库：{@code 1 → true}、{@code 0 → false}、{@code null → null}；</li>
 *   <li>读库：{@code true → 1}、{@code false → 0}、{@code null → null}；</li>
 *   <li>服务层、DTO、前端看到的仍是 {@code 0/1}，行为零变化；</li>
 *   <li>L7-4 的判据（{@code information_schema.columns.data_type = 'BOOLEAN'}）成立。</li>
 * </ul>
 *
 * <p><b>边界</b>：本类只解决「DB 类型 vs Java 类型」的桥接，不改变语义。Java 字段统一改成
 * {@code Boolean}、去掉转换器，是 R6 的收尾项（届时同步改 DTO 与前端判断）。</p>
 *
 * <p>所属模块：actor-support（跨模块共享的持久化基础设施）</p>
 */
@Converter
public class BooleanIntConverter implements AttributeConverter<Integer, Boolean> {

    /**
     * 实体 → 数据库列。
     *
     * @param attribute Java 侧 0/1（可空）
     *
     * @return 布尔值；{@code null} 原样返回（保持"未设置"与"false"的区别）
     */
    @Override
    public Boolean convertToDatabaseColumn(Integer attribute) {
        if (attribute == null) {
            return null;
        }
        return attribute != 0;
    }

    /**
     * 数据库列 → 实体。
     *
     * @param dbData 数据库布尔值（可空）
     *
     * @return 1/0；{@code null} 原样返回
     */
    @Override
    public Integer convertToEntityAttribute(Boolean dbData) {
        if (dbData == null) {
            return null;
        }
        return dbData ? 1 : 0;
    }
}
