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

package com.holzyn.actor.shared.dto.world;

/**
 * 世界观设定写入命令（P44 的入参）。
 *
 * <p><b>谁组装</b>：worldgen（6 维产物 → 分节映射）。<b>谁消费</b>：{@code world} 插件
 * （版本化覆盖写 + 常识向量化的提交后动作）。</p>
 *
 * <p><b>为什么带 {@code worldgenTaskId}</b>：设定行的 {@code worldgen_task_id} 是「这一版是哪次
 * 生成写的」的可追溯列，落库时由调用方给出；缺省 {@code null} 表示人工编辑保存。把它留在命令里，
 * 是为了让「谁写的这一版」在数据里可查，而不是靠日志猜。</p>
 *
 * <p><b>为什么没有 {@code projectId} 之外的主键</b>：设定表的主键由提供方生成（版本化覆盖语义：
 * 内容有变化才新增版本）。调用方不该决定版本号——并发两次保存会撞号。</p>
 *
 * @param projectId 项目 ID
 *
 * @param name 世界名（必填，≤100 字）
 *
 * @param genre 题材（固定八类之一，可空）
 *
 * @param worldMode 世界模式编码（daily/normal，可空；世界侧按“已有值优先”解析，创建后不可改）
 *
 * @param contentLanguage 世界输出语言编码（zh-CN/en-US，可空=沿用上一版；非法值由写接口拦成 400）
 *
 * @param era 时代背景（可空，≤50 字）
 *
 * @param geography 地理设定（可空）
 *
 * @param factions 势力阵营（可空）
 *
 * @param magicSystem 规则体系（可空）
 *
 * @param culture 文化风俗（可空）
 *
 * @param history 历史背景（可空）
 *
 * @param freeText 自由文本（可空，≤5000 字）
 *
 * @param worldgenTaskId 来源生成任务 ID（人工保存为 {@code null}）
 */
public record WorldSettingCommand(
        long projectId,
        String name,
        String genre,
        String worldMode,
        String contentLanguage,
        String era,
        String geography,
        String factions,
        String magicSystem,
        String culture,
        String history,
        String freeText,
        Long worldgenTaskId
) {
}
