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

import com.holzyn.actor.domain.item.config.ItemProperties;
import com.holzyn.actor.domain.item.wear.WearProperties;
import com.holzyn.actor.shared.dto.item.WearPolicyView;
import com.holzyn.actor.shared.port.item.ItemPolicyPort;

/**
 * {@link ItemPolicyPort} 的过渡实现。
 *
 * <p><b>为什么这两个配置可以直接持有</b>：{@code ItemProperties} / {@code WearProperties}
 * 是纯 {@code @ConfigurationProperties}，没有任何服务依赖，构不成环。它们是<b>配置</b>，
 * 所以适配器只做键名映射，不加任何判定。</p>
 */
public class ItemPolicyPortAdapter implements ItemPolicyPort {

    private final ItemProperties itemProperties;

    private final WearProperties wearProperties;

    public ItemPolicyPortAdapter(ItemProperties itemProperties, WearProperties wearProperties) {
        this.itemProperties = itemProperties;
        this.wearProperties = wearProperties;
    }

    @Override
    public boolean itemEnabled() {
        return itemProperties != null && itemProperties.isEnabled();
    }

    @Override
    public boolean wearEnabled() {
        return wearProperties != null && wearProperties.isEnabled();
    }

    @Override
    public int bluntThreshold() {
        return wearProperties == null ? 25 : wearProperties.getBluntThreshold();
    }

    @Override
    public int repairPoints() {
        return wearProperties == null ? 25 : wearProperties.getRepairPoints();
    }

    @Override
    public WearPolicyView wearPolicy() {
        if (wearProperties == null) {
            return WearPolicyView.disabled();
        }
        // 攻击磨损至少 1：legacy 战斗结算是 max(1, getAttackWear())，口径收在这里，消费方不再各写一次
        return new WearPolicyView(wearProperties.isEnabled(), wearProperties.getBaseDamage(),
                wearProperties.getArmorReduction(), Math.max(1, wearProperties.getAttackWear()));
    }
}
