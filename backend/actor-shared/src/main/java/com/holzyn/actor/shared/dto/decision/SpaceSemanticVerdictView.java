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

package com.holzyn.actor.shared.dto.decision;

import java.util.List;

/**
 * 空间候选语义判定结果（P116）。
 *
 * <p><b>一次前向、两类题</b>：N 个语义前置条件（boolean）+ 1 个行动选择（choice）在同一个
 * state 上问，模型看到的是同一段情境，因此「这件事的前提成不成立」与「此刻做哪件事」不会
 * 互相矛盾。分开问会出现「前提全不成立，但仍选中了需要该前提的行动」这种组合。</p>
 *
 * <p><b>程序化前置条件不在这里</b>：能被规则判定的条件（时间/天气/在场者）由调用方先过滤掉，
 * 只有「判定不了、只能问模型」的条件才进本结果——端口不该替调用方决定哪些条件可以程序化。</p>
 *
 * @param enabled 该场景本次是否启用
 *
 * @param preconditions 每个语义前置条件的判定（{@code subject}=调用方给的条件键）
 *
 * @param action 行动选择结果
 */
public record SpaceSemanticVerdictView(boolean enabled, List<SubjectBooleanVerdictView> preconditions,
                                       ChoiceVerdictView action) {

    /**
     * 规范构造：前置条件列表为空时归一成空列表。
     *
     * @param enabled 该场景本次是否启用
     *
     * @param preconditions 前置条件判定
     *
     * @param action 行动选择
     */
    public SpaceSemanticVerdictView {
        preconditions = preconditions == null ? List.of() : List.copyOf(preconditions);
    }

    /**
     * 未启用。
     *
     * @return 未启用结果
     */
    public static SpaceSemanticVerdictView disabled() {
        return new SpaceSemanticVerdictView(false, List.of(), ChoiceVerdictView.disabled());
    }
}
