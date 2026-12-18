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
 * 角色状态摘要（P02 的只读投影）。
 *
 * <p><b>为什么只有四个数</b>：世界侧读 {@code actor_npc_state} 的地方只有三类判断——
 * 还有没有体力做这件事（{@code energy}）、挨了一下之后还剩多少（{@code health}）、
 * 情绪偏了几度（{@code emotionPleasure} / {@code emotionIntensity}）。状态表有 40 多列，
 * 把整表搬过来意味着「世界侧以后想读哪列都行」，于是 npc 的状态口径会在 world 里长出第二份理解。
 * 这里只投影已被真实调用方读到的列，其余列要加就等真有第二个读者。</p>
 *
 * <p><b>为什么不叫 {@code NpcConditionView}</b>：调用方原文就是「取角色状态」（{@code stateFor}），
 * 换一个词只会让「状态查询」这件事在代码里有两个名字。</p>
 *
 * <p><b>为什么数值可空</b>：数据库列可空（历史行没有情绪值），且「没有值」与「等于 0」在业务上
 * 不同——{@code emotionPleasure=null} 表示这条状态还没评估过情绪，不是「情绪中性」。
 * 调用方按可空处理（缺失即跳过该通道），投影不做 0 兜底。</p>
 *
 * @param health 健康 0~100（可空）
 *
 * @param energy 精力 0~100（可空）
 *
 * @param emotionPleasure 情绪愉悦度（PAD 的 P，基线 0.10，可空）
 *
 * @param emotionIntensity 情绪强度 0~100（可空）
 */
public record NpcStateView(
        Integer health,
        Integer energy,
        Double emotionPleasure,
        Integer emotionIntensity
) {
}
