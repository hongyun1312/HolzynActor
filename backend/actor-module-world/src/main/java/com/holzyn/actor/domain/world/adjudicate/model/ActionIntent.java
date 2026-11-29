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

package com.holzyn.actor.domain.world.adjudicate.model;

import tools.jackson.databind.JsonNode;

/**
 * 一条计划「打算做什么」的世界侧解读结果（P4 的 {@code ActionIntent}）。
 *
 * <p><b>为什么它是读模型而不是第二张行动表</b>：意图的<b>提交方</b>是角色引擎，
 * 提交形态就是 {@code actor_action_plan.action_json}（路线图 §7 O5：复用计划表，不建第二套行动账本）。
 * 世界侧要做的是把这段自由 JSON <b>解读一次</b>：意图闭集、动作类型、人话动作、目标、紧急度。
 * 解读结果与原始 {@code decision} 一起传给裁决器——裁决器需要 {@code params}（交易货物/件数、
 * 制作配方、穿戴槽位），但那属于「参数」，不属于「意图」，所以不在这里再拆一层结构。</p>
 *
 * <p><b>为什么 {@code decision} 原样带着</b>：P1-4 的实测结论是「{@code action} 字段偶尔是套了一层的
 * JSON 字面量」，解包只能解一层。若这里把参数也解析成字段，下游三个上下文（交易/制作/损耗）
 * 就得各自再取一次原始树——那等于同一条 JSON 解析两遍，且两遍对「缺字段」的容错口径还会漂移。
 * 原始树留在意图里，是让它成为「这一次解读的唯一底稿」。</p>
 *
 * <p><b>为什么 {@code urgency} 在这里就夹到 1–5</b>：它是决策的紧急度（1–5），缺省回退角色重要度。
 * 夹取是<b>解读口径</b>（同一份 JSON 在任何调用方都应得到同一个紧急度），放进裁决上下文才夹
 * 会让「事件 payload 里写的紧急度」与「规则看到的紧急度」有两个值。</p>
 *
 * @param intent 意图闭集（{@code OTHER}=未识别，规则走 fail-open）
 *
 * @param actionType 动作类型（{@code move_to}/{@code speak_to}/{@code wait}/{@code continue}/
 *        {@code start_action}；旧形态计划为空串）
 *
 * @param actionText 人话动作（已解包；可空）
 *
 * @param targetText 目标文本（决策没写时退回 {@code params.move.to}；已 trim，可空串）
 *
 * @param urgency 紧急度（1–5）
 *
 * @param decision 原始决策树（只读底稿；调用方不得修改）
 */
public record ActionIntent(
        IntentKind intent,
        String actionType,
        String actionText,
        String targetText,
        int urgency,
        JsonNode decision
) {

    public ActionIntent {
        intent = intent == null ? IntentKind.OTHER : intent;
        actionType = actionType == null ? "" : actionType.trim();
        actionText = actionText == null ? "" : actionText;
        targetText = targetText == null ? "" : targetText;
        urgency = Math.max(1, Math.min(5, urgency));
    }

    /**
     * 意图闭集名（落库/事件 payload 用；永不 {@code null}）。
     *
     * @return 枚举名，如 {@code TRADE}
     */
    public String intentName() {
        return intent.name();
    }

    /**
     * 是否有可读的动作文本（空文本的计划在角色侧会被取消，世界侧据它决定失败文案）。
     *
     * @return true=动作文本非空白
     */
    public boolean hasActionText() {
        return !actionText.isBlank();
    }
}
