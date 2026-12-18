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

package com.holzyn.actor.shared.dto.agent;

/**
 * 空间候选判定的一次请求（{@link com.holzyn.actor.shared.port.agent.SpaceDecisionPort}）。
 *
 * <p><b>为什么只剩四个字段</b>：空间判定要读的东西很多（当前行动、在场者、天气、时刻、
 * 生理低值候选），但它们<b>全部可由 {@code projectId + characterId + gameSecond} 推导</b>——
 * 把推导结果当参数传，等于让 npc 替 growth 决定「这次判定看什么」，判定规则一改就得两个模块
 * 同时改。这里只传「无法由提供方查到的上下文」：环境文本与（可选的）当前行动。</p>
 *
 * @param projectId 项目 ID
 *
 * @param characterId 角色主键
 *
 * @param gameSecond 决策时刻（游戏秒；{@code null}=按世界时钟当前值）
 *
 * @param environmentText 环境变化文本（可为空串）
 */
public record SpaceDecisionQuery(
        long projectId,
        long characterId,
        Long gameSecond,
        String environmentText) {
}
