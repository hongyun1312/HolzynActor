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

package com.holzyn.actor.domain.item.plugin;

import com.holzyn.actor.domain.item.model.ItemCarryText;
import com.holzyn.actor.domain.item.provision.ProvisionKit;
import com.holzyn.actor.shared.dto.item.ItemView;
import com.holzyn.actor.shared.port.project.ProvisionQueryPort;

import java.util.List;

/**
 * 生活物资读面的过渡实现（随 item 构件收口）。
 *
 * <p><b>为什么适配器里没有 ObjectProvider</b>：两个被委托的类是纯静态工具（无状态、无外部
 * 协作者），恒可用。给它们套一层可选装配只会让「npc 能不能问背包」变成与配置有关的运行时问题。</p>
 */
public class ProvisionQueryPortAdapter implements ProvisionQueryPort {

    @Override
    public ItemView bestFoodOf(List<ItemView> items) {
        return ItemCarryText.bestFoodOf(items);
    }

    @Override
    public ItemView bestDrinkOf(List<ItemView> items) {
        return ItemCarryText.bestDrinkOf(items);
    }

    @Override
    public boolean isMarketLike(String locationName) {
        return ProvisionKit.isMarketLike(locationName);
    }

    @Override
    public ItemView wornOutOf(List<ItemView> items, int threshold) {
        return ItemCarryText.wornOutOf(items, threshold);
    }

    @Override
    public ItemView surplusOf(List<ItemView> items, String currencyKey, int minQty) {
        return ItemCarryText.surplusOf(items, currencyKey, minQty);
    }

    @Override
    public boolean isShopLike(String locationName) {
        return ProvisionKit.isShopLike(locationName);
    }

    @Override
    public boolean isSettlement(String locationName) {
        return ProvisionKit.isSettlement(locationName);
    }

    @Override
    public String renderCarried(List<ItemView> items, int maxItems) {
        return ItemCarryText.renderCarried(items, maxItems);
    }
}
