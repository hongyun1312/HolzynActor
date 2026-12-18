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
 * 候选行动（选择池里的一项）的跨模块投影。
 *
 * <p><b>它是什么</b>：决策前会把「此刻能做的事」列成候选池交给模型挑一个——
 * 空间文档里的 possible_actions、通用三项（继续/歇一歇/找人说说话）、以及各模块注入的额外候选
 * （生理需求就是其中一族）。本 record 是<b>注入侧与选择侧之间的唯一交接形状</b>。</p>
 *
 * <p><b>为什么需要它</b>：npc 的生理模块要往候选池里塞「去吃饭」这类候选，而候选池的实现
 * （{@code growth.space.SpaceDecisionCandidates}）属 growth。让 npc 直接 new 那个内部 record，
 * 等于把「候选池怎么实现」变成跨模块 API——这正是 {@code npc -> growth} 那条边的来源。
 * 注入方只描述「这件事叫什么、去哪、值多少倾向」，怎么装进池子是选择方的事。</p>
 *
 * @param key 候选键（池内唯一；注入侧自定前缀，如 {@code physio0}）
 *
 * @param action 行动原文（写进决策 actionDetail，也是对用户可见的那句话）
 *
 * @param questionText 交给模型的选择问句（含情境提示，如「（倾向 62%）」；可空=用行动原文）
 *
 * @param target 目标地点名（可空=不移动 / 就地完成）
 *
 * @param precondition 前置条件描述（可空=无）
 *
 * @param weight 倾向权重 0–1（注入侧按缺口比例算出；可空=不参与排序）
 *
 * @param generic true=通用项（继续/歇/聊），false=具体空间或需求候选
 */
public record SpaceCandidateView(
        String key,
        String action,
        String questionText,
        String target,
        String precondition,
        Double weight,
        boolean generic) {
}
