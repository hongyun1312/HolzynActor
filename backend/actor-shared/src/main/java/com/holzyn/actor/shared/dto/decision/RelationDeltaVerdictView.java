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
 * 关系增量判定结果（P116）。
 *
 * <p><b>为什么幅度与方向必须同一批</b>：「这件事让关系变化多少」与「变好还是变坏」是同一个判断的
 * 两个分量；分两次问，模型可能在第二次给出与第一次相反的语境理解（例如先判「变化很大」，
 * 再判「没有变化」），合成出的增量就会自相矛盾。</p>
 *
 * <p><b>{@code magnitude.level} 是量级档</b>（0–3），换算成具体好感点数由调用方按自己的刻度决定——
 * 关系数值的刻度属于关系域，不属于判定层。</p>
 *
 * @param enabled 该场景本次是否启用
 *
 * @param magnitude 变化量级
 *
 * @param direction 变化方向（{@code improve}/{@code worsen}/{@code none}）
 */
public record RelationDeltaVerdictView(boolean enabled, ScoreVerdictView magnitude,
                                       ChoiceVerdictView direction) {

    /**
     * 未启用。
     *
     * @return 未启用结果
     */
    public static RelationDeltaVerdictView disabled() {
        return new RelationDeltaVerdictView(false, ScoreVerdictView.disabled(), ChoiceVerdictView.disabled());
    }

    /**
     * 两题都采纳才算采纳。
     *
     * @return true=量级与方向都可采纳
     */
    public boolean adopted() {
        return enabled && magnitude != null && magnitude.adopted()
                && direction != null && direction.adopted();
    }
}
