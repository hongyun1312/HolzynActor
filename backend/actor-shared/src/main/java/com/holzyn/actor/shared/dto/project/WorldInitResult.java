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

/**
 * 世界初始化结果（P46 的出参）。
 *
 * <p><b>谁提供</b>：{@code project} 插件（{@code WorldInitService.runInit}）。
 * <b>谁消费</b>：worldgen（完整项目流水线的收尾播报）。</p>
 *
 * <p><b>为什么是计数而不是明细</b>：流水线只把「地点 N / 建档 N / 普通 NPC N / 关系 N / 世界时间」
 * 拼成一行 SSE 日志；明细（每个地点、每张角色卡）在各自的查询接口里。把明细塞进来会让一个
 * 跨模块 DTO 变成「世界初始化报告」，而它唯一的使用者只读 6 个数字 + 1 段文本。</p>
 *
 * @param projectId 项目 ID
 *
 * @param locations 本次入库的地点条数
 *
 * @param cast 本次由 AI 生成的核心角色数（已有角色时 0）
 *
 * @param cards 本次建档的角色卡数
 *
 * @param npcs 本次生成的普通型 NPC 数
 *
 * @param relations 本次写入的关系数
 *
 * @param gameTimeText 初始化后的世界历时文本（可空）
 *
 * @param vectorized 本次完成向量化的知识文档数
 */
public record WorldInitResult(
        Long projectId,
        int locations,
        int cast,
        int cards,
        int npcs,
        int relations,
        String gameTimeText,
        int vectorized
) {
}
