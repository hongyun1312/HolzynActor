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

package com.holzyn.actor.shared.dto.item;

/**
 * 损耗域的战斗参数投影（{@link com.holzyn.actor.shared.port.item.ItemPolicyPort#wearPolicy}）。
 *
 * <p><b>为什么单独一个 record 而不是三个方法</b>：三个数永远一起被读（一次结算要同时用），
 * 分三次调用只会在配置热更新时读到「半新半旧」的一组值。</p>
 *
 * @param enabled 损耗域是否启用
 *
 * @param baseDamage 基础伤害
 *
 * @param armorReduction 护具减伤比例 0–1
 *
 * @param attackWear 每次攻击的磨损点数（至少 1）
 */
public record WearPolicyView(
        boolean enabled,
        int baseDamage,
        double armorReduction,
        int attackWear) {

    /** 损耗域关闭时的兜底（全部取零，调用方据 {@code enabled} 短路）。 */
    public static WearPolicyView disabled() {
        return new WearPolicyView(false, 0, 0.0, 1);
    }
}
