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

package com.holzyn.actor.shared.dto.growth;

import java.util.List;

/**
 * 人设卡投影（P54 的只读投影）。
 *
 * <p><b>谁提供</b>：growth（{@code persona_json} 的 11 维 v2 结构）。
 * <b>谁消费</b>：world（演化归档时给参与者拼「身份/阶层/性格/目标/说话风格」段）。</p>
 *
 * <p><b>为什么是一张卡而不是「按路径取值」的通用读方法</b>：world 需要的正是这五个短位元，
 * 且要一次读库拼成一段。若契约暴露 {@code personaText(dim, field)}，调用方会连开五次读、
 * 且把 v2 路径（{@code dims.identity.identity_title} 这类）冻进 world 侧——那是 growth 的
 * 档案结构知识，不该外泄。一张固定字段的卡让「档案结构变了吗」只影响提供方。</p>
 *
 * <p><b>为什么字段都带兜底而非可空</b>：这段文本直接进 Prompt，缺字段应显示「无头衔」而不是
 * 空白或 {@code null}；兜底文案属于展示口径，放在提供方才能保证所有消费方看到同一句话。</p>
 *
 * <p><b>为什么没有 {@code personaJson}</b>：原始档案是 growth 的编辑态数据（含版本、未发布维度），
 * 跨模块传 JSON 等于把档案结构钉进契约；需要整段叙述的消费方走
 * {@code PersonaPort.renderShardsForScene}。</p>
 *
 * @param identityTitle 身份/头衔（缺失为「无头衔」）
 *
 * @param socialClass 社会阶层（缺失为「未知」）
 *
 * @param traitsSummary 性格特质短词条（缺失为空列表）
 *
 * @param lifeGoals 人生目标短词条（缺失为空列表）
 *
 * @param register 说话风格（缺失为「自然」）
 */
public record PersonaBriefView(
        String identityTitle,
        String socialClass,
        List<String> traitsSummary,
        List<String> lifeGoals,
        String register
) {
}
