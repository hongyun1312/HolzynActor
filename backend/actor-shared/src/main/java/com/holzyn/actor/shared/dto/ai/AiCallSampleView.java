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

package com.holzyn.actor.shared.dto.ai;

/**
 * 一条「真实运行过的 AI 调用」的取样视图（P131 {@code AiCallObservationPort#recentCalls} 的返回元素）。
 *
 * <p><b>为什么需要它</b>：判定层的 A/B 评估要拿<b>真实发生过</b>的情境当题面
 * （{@code npc_emotion_eval} / {@code action} / {@code dialog} 等场景的 user_prompt），
 * 而不是自己编情境。这些行落在 {@code actor_ai_call_log}（ops 的表），取样口径
 * （成功、非空、取最新 N 条）也只有 ops 的仓储能表达。</p>
 *
 * <p><b>为什么是这五列</b>：题面需要 {@code userPrompt}（情境）、{@code response}（动作摘要，
 * 用来动态生成候选集）、{@code characterId}（角色归属）、{@code scene}（原场景标签）与
 * {@code traceId}（回溯源链路）。其余列（token/耗时/详情 JSON）与题面无关，采样时不该被搬过来。</p>
 *
 * @param characterId 角色 ID（可空＝项目级调用）
 *
 * @param scene 原调用场景
 *
 * @param traceId 决策链 trace_id（可空）
 *
 * @param userPrompt 决策输入原文（题面；实现已保证非空）
 *
 * @param response 模型输出原文（候选集来源；实现已保证非空）
 */
public record AiCallSampleView(Long characterId, String scene, String traceId,
                               String userPrompt, String response) {
}
