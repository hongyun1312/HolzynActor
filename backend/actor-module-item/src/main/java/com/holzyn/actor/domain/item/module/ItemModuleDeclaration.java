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

package com.holzyn.actor.domain.item.module;

import org.springframework.stereotype.Component;
import com.holzyn.actor.shared.spi.ActorModule;

/**
 * 物品模块声明（R4a；15 个 {@code @ActorModule} 之一）。
 *
 * <p><b>职责</b>：物品、制作（{@code craft}）、装备（{@code equip}）、交易（{@code market}）、
 * 供给与库存策略。它拥有物品域的多张表，且「谁改了库存」必须只有一个写入口——
 * 这是 定的纪律，A1 不做任何改动。</p>
 *
 * <p><b>为什么它有 7 个过渡适配器</b>：{@code transition.item} 下的 Craft/Equipment/Market/
 * ItemPolicy/ItemStock/ProvisionQuery/ItemQuery 都是「物品域对外说话的嘴」。它们不能搬进构件
 * （会重建刚清掉的入边），所以只能在过渡包里存在，直到 R7 统一归位。</p>
 */
@Component
@ActorModule(
        id = "item",
        name = "物品与交易",
        order = 110,
        basePackages = {
                "com.holzyn.actor.domain.item",
                "com.holzyn.actor.domain.craft",
                "com.holzyn.actor.domain.equip",
                "com.holzyn.actor.domain.market"
        })
public class ItemModuleDeclaration {
}
