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

package com.holzyn.actor.shared.dto.dialogue;

/**
 * 会话定位投影（P54 的只读投影）。
 *
 * <p><b>谁提供</b>：dialogue（{@code actor_dialogue}）。<b>谁消费</b>：world 的启动期定位回填
 * （把历史会话的 {@code location} 文本补成 {@code location_id}）。</p>
 *
 * <p><b>为什么只暴露「缺 location_id」的行</b>：回填只关心待补的行；把全表读出去等于让 world
 * 关心对话表的存量规模与分页。过滤条件（{@code location_id is null} 且有地点文本）属于
 * 表结构知识，留在提供方。</p>
 *
 * @param id 会话 ID
 *
 * @param projectId 项目 ID
 *
 * @param location 地点文本（历史数据）
 *
 * @param locationId 地点 ID（回填前为 {@code null}）
 */
public record DialogueConversationView(
        long id,
        long projectId,
        String location,
        Long locationId
) {
}
