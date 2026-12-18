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
 * 角色运行态快照（{@code actor_state} 的活动三列； agent 入边批次）。
 *
 * <p><b>谁提供</b>：{@code npc} 插件（{@code NpcActivityStateService}）。
 * <b>谁消费</b>：{@code agent} 的情境装配（「在干什么 / 刚做了什么 / 今天的日程」）。</p>
 *
 * <p><b>为什么三列装一个 record</b>：它们在库里是同一行、在提示词里是同一段
 * （「当前活动」「最近行动」「日程」）。分开取三次会让同一行读三遍，且三次之间可能被
 * 别的线程改掉——「活动是走路、最近行动却是在睡觉」这种自相矛盾的段就会漏进提示词。</p>
 *
 * <p><b>为什么 {@code dailyPlanJson} 是原文</b>：日程是 AI 生成的 JSON，只有装配段的人
 * 知道要摘哪几个字段；契约只负责把原文搬过去，不理解结构（同 {@code personaJson} 的裁定）。</p>
 *
 * @param npcRef 角色引用（{@code npc:{id}}）
 *
 * @param state 活动状态（{@code idle}/{@code walk}/…）
 *
 * @param lastAction 最近一次行动文本（可空）
 *
 * @param dailyPlanJson 当日日程 JSON 原文（可空）
 */
public record ActivityUpdateView(
        String npcRef,
        String state,
        String lastAction,
        String dailyPlanJson
) {
}
