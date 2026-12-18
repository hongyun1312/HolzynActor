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
 * 档案 ③ 维（生理基线）的投影（{@link com.holzyn.actor.shared.port.growth.PersonaPort#physioDimsOf}）。
 *
 * <p><b>为什么单独一个 DTO</b>：③ 维落在 {@code actor_state.physio_json}，消费方（生理需求换算）
 * 要把它变成系数。让消费方自己解析这段 JSON，等于把「档案 ③ 维的键名」变成跨模块 schema——
 * 而那次 v1→v2 键名迁移的教训是：结构知识必须只有一个所有者（growth）。</p>
 *
 * <p><b>为什么字段全是可空包装类型</b>：JSON 缺字段是正常状态（老档案/手写档案），
 * 用包装类型让「缺」与「0」可区分；消费侧的默认值由它自己按业务定。</p>
 *
 * @param chronotype 作息型（{@code early_bird} / {@code intermediate} / {@code night_owl}）
 *
 * @param sleepNeedHours 睡眠需求（游戏小时/日）
 *
 * @param mealCycleHours 饥饿周期（游戏小时/餐）
 *
 * @param mealsPerDay 每日餐数
 *
 * @param metabolism 代谢快慢（{@code slow} / {@code normal} / {@code fast}）
 *
 * @param painTolerance 耐痛 0–10
 *
 * @param coldTolerance 耐寒 0–10
 *
 * @param heatTolerance 耐热 0–10
 */
public record PhysioDimsView(
        String chronotype,
        Double sleepNeedHours,
        Double mealCycleHours,
        Integer mealsPerDay,
        String metabolism,
        Integer painTolerance,
        Integer coldTolerance,
        Integer heatTolerance) {

    /** 空投影（JSON 缺失/不可解析时：所有字段为 {@code null}，消费方按默认值处理）。 */
    public static PhysioDimsView empty() {
        return new PhysioDimsView(null, null, null, null, null, null, null, null);
    }
}
