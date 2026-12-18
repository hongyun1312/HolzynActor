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

package com.holzyn.actor.shared.port.agent;

import com.holzyn.actor.shared.dto.agent.ActionPlanBrief;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 手动触发行动契约（P72）。
 *
 * <p><b>谁提供</b>：{@code agent} 插件（{@code AgentRuntime.triggerAction}）。<b>谁消费</b>：map 的沙盘干预
 * （调试/演示面板的「让他去做点什么」）。</p>
 *
 * <p><b>为什么只有三个入参</b>：{@code triggerAction} 有七个参数，其中四个（会话 ID / 计划时刻 /
 * 情境 / 触发类型）在干预链路里恒为 {@code null}/{@code "manual"}。把七个参数原样搬进契约，
 * 等于让每个新调用方都要回答「我该传什么情境」——那是 agent 的编排细节，不是干预方的知识。
 * 窄到「谁、以什么理由」，其余由适配器固定。</p>
 *
 * <p><b>为什么返回 {@link ActionPlanBrief} 而不是计划实体</b>：计划实体带 JSON 列与状态机，
 * 干预方只回显四个字段。返回实体等于把计划格式变成公共 API（的 P56 同一条裁定）。</p>
 */
@FrozenApi(since = "1.2.0", owner = "agent", status = FrozenApi.Status.DRAFT,
        note = "R3-B6；沙盘干预的「手动触发一轮思考+行动」入口")
public interface AgentActionTriggerPort {

    /**
     * 手动触发一个角色的一轮思考 + 行动。
     *
     * @param characterId 角色 ID
     *
     * @param userId 归属用户 ID
     *
     * @param reason 触发原因（回显用，可空）
     *
     * @return 计划摘要（{@code planId} 可空=未生成计划）
     */
    ActionPlanBrief triggerAction(long characterId, long userId, String reason);
}
