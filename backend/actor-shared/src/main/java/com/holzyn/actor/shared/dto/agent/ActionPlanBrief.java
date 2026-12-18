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
 * 一次「手动触发行动」的结果（P72 的只读投影）。
 *
 * <p><b>谁提供</b>：{@code agent} 插件（{@code AgentRuntime.triggerAction}）。
 * <b>谁消费</b>：map 的沙盘干预（调试/演示面板点「让他去做点什么」）。</p>
 *
 * <p><b>为什么只有四个字段</b>：干预接口的返回体就这四项（计划 ID / 角色 / 状态 / 触发类型），
 * 其余字段（情境、计划内容、执行结果）在计划表与事件流里，调用方不需要也不该看到——
 * 看到就会开始解析计划 JSON，等于把 agent 的计划格式变成公共 API。</p>
 *
 * @param planId 行动计划 ID
 *
 * @param characterId 角色 ID
 *
 * @param status 计划状态（{@code planned}/{@code done}…）
 *
 * @param triggerType 触发类型（{@code manual}/{@code auto}…）
 */
public record ActionPlanBrief(
        Long planId,
        Long characterId,
        String status,
        String triggerType
) {
}
