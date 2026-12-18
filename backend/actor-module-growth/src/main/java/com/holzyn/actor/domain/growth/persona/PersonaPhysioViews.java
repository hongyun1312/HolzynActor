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

package com.holzyn.actor.domain.growth.persona;

import com.holzyn.actor.shared.dto.character.PhysioDimsView;

/**
 * 档案 ③ 维（生理基线）→ 契约投影 {@link PhysioDimsView} 的唯一转换器。
 *
 * <p><b>为什么需要它</b>：③ 维的<b>结构知识</b>（JSON 键名 snake_case、字段类型、缺省语义）
 * 只能有 growth 一个所有者；状态模块要把它换成衰减系数，但不能自己解析这段 JSON
 * （否则键名迁移会变成跨模块破坏性变更，v1→v2 已踩过）。因此：</p>
 * <ul>
 *   <li>消费方（npc 状态模块）走 {@code PersonaPort.physioDimsOf(json)} 拿投影；</li>
 *   <li>growth 自己的调用点（阶段机重算年龄修正、新生儿继承作息型）经过本类；</li>
 *   <li>过渡期适配器 {@code transition.growth.PersonaPortAdapter} 也委托本类——
 *       <b>一份实现，三个入口</b>，不会出现两套键名映射。</li>
 * </ul>
 *
 * <p><b>零阻断</b>：JSON 为空/非法/字段缺失一律返回 {@link PhysioDimsView#empty()}，
 * 由消费方按业务给默认值（脏档案绝不让世界节律停摆）。</p>
 */
public final class PersonaPhysioViews {

    /** 工具类禁止实例化。 */
    private PersonaPhysioViews() {
    }

    /**
     * 由 {@code actor_state.physio_json} 文本解析投影。
     *
     * @param physioJson ③ 维 JSON（可空）
     *
     * @return 投影（不可解析时为 {@link PhysioDimsView#empty()}，非 {@code null}）
     */
    public static PhysioDimsView ofJson(String physioJson) {
        if (physioJson == null || physioJson.isBlank()) {
            return PhysioDimsView.empty();
        }
        PersonaDims.Physio p;
        try {
            p = PersonaJson.mapper().readValue(physioJson, PersonaDims.Physio.class);
        } catch (Exception e) {
            // 宽 catch 是有意的：Jackson 版本差异会抛不同异常族，脏档案一律降级为"无 ③ 维"
            return PhysioDimsView.empty();
        }
        return of(p);
    }

    /**
     * 由 ③ 维对象（已解析）取投影。
     *
     * @param p ③ 维对象（可空）
     *
     * @return 投影（{@code null} 入参时为 {@link PhysioDimsView#empty()}）
     */
    public static PhysioDimsView of(PersonaDims.Physio p) {
        if (p == null) {
            return PhysioDimsView.empty();
        }
        return new PhysioDimsView(p.getChronotype(), p.getSleepNeedHours(), p.getMealCycleHours(),
                p.getMealsPerDay(), p.getMetabolism(), p.getPainTolerance(), p.getColdTolerance(),
                p.getHeatTolerance());
    }
}
