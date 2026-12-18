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
 * 一次行动裁决的结论（P4，路线图 §6.1 的 {@code ActionResolved}）。
 *
 * <p><b>谁产出</b>：world 的裁决出口（{@code ActionResolutionService}）——它是「这条意图在世界里
 * 成没成」的唯一判定方。<b>谁消费</b>：agent 的结论回送适配器（记忆/学习侧），以及 ops 的只读诊断。</p>
 *
 * <p><b>为什么带 {@code intentKind}/{@code actionText}/{@code targetText}</b>：结论是给人与模型读的
 * 一句话（「他想去码头，路封了」），消费方需要知道「他原本想做什么」。这三项由世界侧的意图解读器
 * 一次解出（{@code ActionIntentReader}），不在消费方各自再解一遍 {@code action_json}——
 * 同一段 JSON 在两处解读，就会出现「决策说买粮、结论说去码头」这类对不上的事故。</p>
 *
 * <p><b>为什么 {@code verdict} 是字符串而不是枚举</b>：结论闭集（{@code success}/{@code partial}/
 * {@code fail}）属于世界裁决域，契约层再造一份枚举就是第二份真值；且 {@code actor_action_plan.verdict}
 * 这一列的历史口径就是小写字符串，落库与回送必须是同一个字面量。消费方按 {@link #succeeded()} /
 * {@link #failed()} 判断，不要自己比字符串拼写。</p>
 *
 * <p><b>为什么带 {@code appliedEffects}/{@code skippedEffects}</b>：{@code verdict} 回答「这件事成没成」，
 * 这两个计数回答「效果落了几条、跳了几条」。粮食流水对账（P4）靠它区分
 * 「说吃了饭但物品域没装（效果被跳过）」与「真的吃了（效果落地）」——这正是旧口径下
 * 计划写着 success、背包却一件不少的那个洞。</p>
 *
 * @param projectId 项目/世界 ID
 *
 * @param planId 行动计划 ID（{@code actor_action_plan} 主键）
 *
 * @param characterId 行动者角色 ID（可空：脏行）
 *
 * @param characterRef 行动者统一 ref（{@code npc:{id}} / {@code player:{id}}；可空）
 *
 * @param intentKind 意图闭集名（{@code TRADE}/{@code REST}/…；OTHER=未识别）
 *
 * @param actionText 行动文本（人话，已解包；可空）
 *
 * @param targetText 目标文本（可空）
 *
 * @param verdict 结论（{@code success}/{@code partial}/{@code fail}，小写）
 *
 * @param reasonCode 原因码（成功为 {@code OK}）
 *
 * @param observedText 旁人可观察到的结果文本（失败尤其需要）
 *
 * @param appliedEffects 已落地的效果条数
 *
 * @param skippedEffects 被跳过的效果条数（物品域/市场/制作未启用等）
 *
 * @param eventId 结论事件 ID（失败事件；成功时为行动事件；可空）
 *
 * @param gameSecond 结论落地的游戏秒
 *
 * @param adjudicatedBy 裁决者（{@code rule:R-…} / {@code ai} / {@code fallback}）
 */
public record ActionResolved(
        long projectId,
        Long planId,
        Long characterId,
        String characterRef,
        String intentKind,
        String actionText,
        String targetText,
        String verdict,
        String reasonCode,
        String observedText,
        int appliedEffects,
        int skippedEffects,
        Long eventId,
        long gameSecond,
        String adjudicatedBy
) {

    /**
     * 结论是否为「成功」。
     *
     * @return true={@code verdict=success}
     */
    public boolean succeeded() {
        return "success".equalsIgnoreCase(verdict);
    }

    /**
     * 结论是否为「失败」。
     *
     * @return true={@code verdict=fail}
     */
    public boolean failed() {
        return "fail".equalsIgnoreCase(verdict);
    }
}
