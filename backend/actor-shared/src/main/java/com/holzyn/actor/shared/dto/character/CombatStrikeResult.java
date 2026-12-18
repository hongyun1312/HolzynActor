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
 * 一次攻击的结算结果（P07 的只读投影）。
 *
 * <p><b>为什么是五个字段而不是整个 {@code CombatResult}</b>：{@code CombatResult} 有 15 个分量
 * （攻击者/目标/武器名/血量前后/护甲/自动拔出…），其中大半是<b>战斗域自己的叙事</b>
 * （事件文本、UI 提示用）。世界侧的效果结算只做两件事：写一条「打成了/没打成」的日志、
 * 记武器耐久。把 15 个分量搬进契约，等于把战斗域的叙事结构冻结成跨模块 API。</p>
 *
 * <p><b>为什么 {@code reason} 非空表示这一击没打出去</b>：与源结构同口径——目标不在、
 * 空手、家伙断了都不是异常，而是世界的真实结果（裁决层会把它写成可见的 FAIL 文本）。
 * 让这里抛异常会把「打不到」升级成「世界崩了」。</p>
 *
 * @param damage 造成的伤害（0=没打成/空手）
 *
 * @param reason 没打出去的原因码（{@code null}=打成了）
 *
 * @param weaponItemKey 实际用的武器键（{@code null}=空手）
 *
 * @param durabilityBefore 武器原耐久（{@code -1}=没有武器）
 *
 * @param durabilityAfter 武器现耐久
 */
public record CombatStrikeResult(
        int damage,
        String reason,
        String weaponItemKey,
        int durabilityBefore,
        int durabilityAfter
) {
}
