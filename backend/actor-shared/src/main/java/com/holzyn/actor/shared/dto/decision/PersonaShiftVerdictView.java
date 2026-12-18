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

/**
 * 人格偏移初判结果（P116）。
 *
 * <p><b>为什么是「强度 + 方向」两题捆一起</b>：偏移的幅度与方向在同一段证据里是一次判断
 * （「他这些天变得更外向还是更封闭、这个变化有多明显」）。拆成两次调用会让模型看到两个
 * 略有差异的情境副本，也把一次前向的成本乘二。</p>
 *
 * <p><b>{@code strength} 的 {@code level} 是档位不是分数</b>：0=无证据 / 1=弱 / 2=中 / 3=强；
 * 幅度换算（0.03 / 0.05）留在调用方——那是成长域的数值策略，不是判定层的。</p>
 *
 * @param enabled 该场景本次是否启用
 *
 * @param strength 证据强度（档位）
 *
 * @param direction 偏移方向（{@code positive}/{@code negative}/{@code unclear}）
 */
public record PersonaShiftVerdictView(boolean enabled, ScoreVerdictView strength,
                                     ChoiceVerdictView direction) {

    /**
     * 未启用。
     *
     * @return 未启用结果
     */
    public static PersonaShiftVerdictView disabled() {
        return new PersonaShiftVerdictView(false, ScoreVerdictView.disabled(), ChoiceVerdictView.disabled());
    }

    /**
     * 两题都采纳才算采纳。
     *
     * @return true=强度与方向都可采纳
     */
    public boolean adopted() {
        return enabled && strength != null && strength.adopted()
                && direction != null && direction.adopted();
    }
}
