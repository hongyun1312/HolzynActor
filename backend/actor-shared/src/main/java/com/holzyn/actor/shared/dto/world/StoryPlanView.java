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

import java.time.LocalDateTime;

/**
 * 故事规划视图（P45 的只读投影）。
 *
 * <p><b>谁提供</b>：{@code world} 插件（{@code actor_story_plan} 版本链）。
 * <b>谁消费</b>：worldgen（任务控制台的版本列表、渲染 Markdown、氛围片段）。</p>
 *
 * <p><b>为什么 JSON/Markdown 都是 {@code String}</b>：story-plan 与 style-profile 是<b>AI 产物原文</b>
 * （结构由提示词 schema 决定，不在 Java 侧建模），Markdown 是渲染结果。把 JSON 解析成树再进契约，
 * 等于让契约层承担「schema 长什么样」的责任——而它正是最容易变的部分。</p>
 *
 * <p><b>为什么 {@code createdAt} 用 {@code LocalDateTime}</b>：它要原样序列化进任务控制台的 JSON
 * （前端按本地时间格式化）。换 {@code String} 会改变 JSON 形状（少了时区/精度约定），
 * 这是「搬包不改行为」的红线。</p>
 *
 * @param id 版本行 ID
 *
 * @param projectId 项目 ID
 *
 * @param taskId 生成该版本的任务 ID
 *
 * @param version 版本号（升序=历史）
 *
 * @param storyPlanJson 故事引擎产物 JSON（原文）
 *
 * @param styleProfileJson 风格档案产物 JSON（原文）
 *
 * @param storyPlanMd 故事规划 Markdown（可空）
 *
 * @param styleProfileMd 风格档案 Markdown（可空）
 *
 * @param atmosphereSegment 世界氛围片段（可空；供世界记忆/对话注入）
 *
 * @param createdAt 落库时间
 */
public record StoryPlanView(
        Long id,
        Long projectId,
        Long taskId,
        Integer version,
        String storyPlanJson,
        String styleProfileJson,
        String storyPlanMd,
        String styleProfileMd,
        String atmosphereSegment,
        LocalDateTime createdAt
) {
}
