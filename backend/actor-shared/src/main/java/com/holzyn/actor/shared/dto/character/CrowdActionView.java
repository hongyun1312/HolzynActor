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

package com.holzyn.actor.shared.dto.character;


/**
 * 策略链给出的一个行动决策（{@link com.holzyn.actor.shared.port.agent.AgentBrainPort}）。
 *
 * <p><b>为什么与 npc 的 {@code CrowdDecisionParse.CrowdAction} 同形状</b>：后者是本域自己的
 * record（随 搬进构件），跨模块的那一步只允许出现契约类型。字段同形是有意为之——
 * 转换只发生在调用方一行里，不复制任何判断逻辑。</p>
 *
 * @param action 动作文本（自然语言短句）
 *
 * @param type 动作类型（{@code eat} / {@code rest} / {@code work} …）
 *
 * @param target 目标地点名（可空）
 *
 * @param reason 决策来源说明（写进行动日志，便于回放时定位）
 */
public record CrowdActionView(
        String action,
        String type,
        String target,
        String reason) {
}
