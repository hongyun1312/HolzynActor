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

package com.holzyn.actor.shared.util;

import com.holzyn.actor.shared.dto.item.CraftRecipeView;
import com.holzyn.actor.shared.dto.item.ItemView;
import com.holzyn.actor.shared.dto.item.MaterialGap;
import com.holzyn.actor.shared.dto.item.RecipeInput;

import java.util.ArrayList;
import java.util.List;

/**
 * 制作规则的纯函数部分（；原 {@code CraftService.gapsOf}）。
 *
 * <p><b>为什么搬出来</b>：材料缺口是「配方 + 背包 + 份数」三份数据的纯算术，
 * 但裁决层（world）要用它做 R-CRAFT-01 的判定。留在 {@code CraftService} 里意味着
 * world 为了一个静态方法去 import 物品域的服务类——那不是依赖服务，是依赖「物品域的包」。
 * 规则是共享的，服务不是。</p>
 *
 * <p>提供方仍保留 {@code CraftService.gapsOf(..)} 这个同名入口（内部委托到这里），
 * 物品域自己的调用点与用例不需要改。</p>
 */
public final class CraftRules {

    private CraftRules() {
    }

    /**
     * 按份数折算后的材料缺口（只返回真缺的项）。
     *
     * @param recipe 配方（{@code null} 视为无需材料）
     *
     * @param inventory 背包（{@code null} 视为空背包）
     *
     * @param batches 份数（{@code <=0} 视为 1）
     *
     * @return 缺口列表；空列表表示材料齐
     */
    public static List<MaterialGap> gapsOf(CraftRecipeView recipe, List<ItemView> inventory, int batches) {
        if (recipe == null || recipe.inputs() == null || recipe.inputs().isEmpty()) {
            return List.of();
        }
        int batch = Math.max(1, batches);
        List<MaterialGap> gaps = new ArrayList<>();
        for (RecipeInput input : recipe.inputs()) {
            if (input == null || input.itemKey() == null) {
                continue;
            }
            int need = input.totalFor(batch);
            int have = ItemView.totalOf(inventory, input.itemKey());
            if (have < need) {
                gaps.add(new MaterialGap(input.itemKey(), need, have));
            }
        }
        return gaps;
    }
}
