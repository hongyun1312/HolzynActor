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

package com.holzyn.actor.shared.dto.project;

import java.time.LocalDateTime;

/**
 * 项目详情投影（P17 的只读投影）。
 *
 * <p><b>谁提供</b>：project（{@code actor_project} 一行）。<b>谁消费</b>：ops 的调试总览/引擎快照
 * （项目卡片与标题）与全局搜索（按 name/summary/code 命中后回填结果条目）。</p>
 *
 * <p><b>为什么不是 {@link ProjectView} 加字段</b>：那个是「世界时钟起算点 + AI 归属」用的最小面
 * （4 列），加宽它会让 world 也拿到 summary/code 这些它不该解释的列；调试/搜索要的是「项目卡片」，
 * 是一个独立的读模型，单独一纸投影比在一张宽表上叠加消费方语义清楚。</p>
 *
 * <p><b>为什么 {@code status} 是 {@code Integer}</b>：历史行允许为空（早期迁移数据），
 * 调试页对空值显示「未知」，把它抹成 0 会把「没有状态」伪装成「正常」。</p>
 *
 * @param id 项目 ID
 *
 * @param userId 归属用户 ID（可空：历史行/系统项目）
 *
 * @param name 项目名（可空）
 *
 * @param code 项目代号（可空）
 *
 * @param status 状态枚举值（可空）
 *
 * @param summary 简介（可空）
 *
 * @param createdAt 创建时间（可空）
 *
 * @param updatedAt 更新时间（可空）
 */
public record ProjectDetailView(
        long id,
        Long userId,
        String name,
        String code,
        Integer status,
        String summary,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
}
