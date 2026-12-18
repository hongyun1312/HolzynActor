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
 * 选择题判定的结果（P116）。
 *
 * <p><b>{@code weights} 是什么</b>：模型给出的候选分布（键=候选项键、值=概率），采样后
 * 得到一个 {@code chosen}。保留分布是为了让调用方能做「复核后重采样」——例如空间候选判定
 * 发现模型选中的那件事语义前置条件不成立时，要按原分布从**可接受集**里重抽，而不是退回均匀随机。
 * 只给 {@code chosen}，这一步就只能瞎猜。</p>
 *
 * <p><b>为什么用列表而不是 {@code Map}</b>：契约签名禁 {@code Map}，且 {@code Map} 的迭代序
 * 不是承诺——重采样依赖顺序稳定，列表才是可复现的。</p>
 *
 * @param enabled 该场景本次是否启用
 *
 * @param adopted 结论是否可采纳
 *
 * @param chosen 选中项键（{@code adopted=false} 时可空）
 *
 * @param weights 候选分布（可能为空=模型未给分布）
 */
public record ChoiceVerdictView(boolean enabled, boolean adopted, String chosen,
                                List<DecisionWeightView> weights) {

    /**
     * 规范构造：分布为空时归一成空列表（避免调用方到处判 {@code null}）。
     *
     * @param enabled 该场景本次是否启用
     *
     * @param adopted 结论是否可采纳
     *
     * @param chosen 选中项键
     *
     * @param weights 候选分布
     */
    public ChoiceVerdictView {
        weights = weights == null ? List.of() : List.copyOf(weights);
    }

    /**
     * 未启用。
     *
     * @return 未启用结果
     */
    public static ChoiceVerdictView disabled() {
        return new ChoiceVerdictView(false, false, null, List.of());
    }

    /**
     * 已启用但未采纳。
     *
     * @return 未采纳结果
     */
    public static ChoiceVerdictView rejected() {
        return new ChoiceVerdictView(true, false, null, List.of());
    }
}
