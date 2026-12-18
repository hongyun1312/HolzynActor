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
 * 故事规划写入命令（P45 的入参）。
 *
 * <p><b>谁组装</b>：worldgen（story-plan 工作流两个脚本节点的产物）。
 * <b>谁消费</b>：{@code world} 插件（按 {@code projectId + taskId} 覆盖写，版本号由提供方递增）。</p>
 *
 * <p><b>为什么 {@code taskId} 在命令里却不带 {@code version}</b>：同一任务重跑（retry/skip 后续跑）
 * 必须覆盖同一行而不是再加一版，所以「唯一键 = 项目 + 任务」由提供方保证；版本号是给「同一项目
 * 多次生成」的历史链用的，调用方不该自己算。</p>
 *
 * @param projectId 项目 ID
 *
 * @param taskId 生成任务 ID（唯一键的一部分）
 *
 * @param storyPlanJson 故事引擎产物 JSON（原文）
 *
 * @param styleProfileJson 风格档案产物 JSON（原文，可空）
 *
 * @param storyPlanMd 故事规划 Markdown（可空）
 *
 * @param styleProfileMd 风格档案 Markdown（可空）
 *
 * @param atmosphereSegment 世界氛围片段（可空）
 */
public record StoryPlanCommand(
        long projectId,
        long taskId,
        String storyPlanJson,
        String styleProfileJson,
        String storyPlanMd,
        String styleProfileMd,
        String atmosphereSegment
) {
}
