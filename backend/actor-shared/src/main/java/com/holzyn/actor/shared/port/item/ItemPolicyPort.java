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

package com.holzyn.actor.shared.port.item;

import com.holzyn.actor.shared.contract.FrozenApi;


/**
 * 物品域运行期开关（P39）。
 *
 * <p><b>为什么配置要以端口的形式出现</b>：{@code ItemProperties} 与 {@code WearProperties}
 * 是 {@code @ConfigurationProperties} + Spring Bean，{@code shared} 装不下
 * （契约层零框架依赖）。但 world 的裁决层确实要读三个数：物品域开没开、损耗域开没开、
 * 卷刃阈值多少。直接把配置类 import 进 world，等于把「Spring 配置落在哪个包」变成架构约束。</p>
 *
 * <p><b>为什么不做成通用的 {@code ConfigPort}</b>：一旦有了「随便读配置」的端口，
 * 各模块就会把对方的配置键当成公共 API，配置项改名会变成跨模块破坏性变更。
 * 这里只放<b>已被真实调用方读到</b>的三项，多一项都要有第二个读者。</p>
 */
@FrozenApi(since = "1.2.0", owner = "item", status = FrozenApi.Status.DRAFT,
        note = "第 141 次；替代 world 直接 import ItemProperties / WearProperties 的读面")
public interface ItemPolicyPort {

    /**
     * 物品域是否启用（{@code holzyn.actor.item.enabled}）。
     *
     * @return true=背包/库存可用
     */
    boolean itemEnabled();

    /**
     * 损耗域是否启用（{@code holzyn.actor.wear.enabled}）。
     *
     * @return true=装备/耐久判定可用
     */
    boolean wearEnabled();

    /**
     * 卷刃阈值（成色低于此值算「卷了刃」）。
     *
     * @return 阈值（默认 25）
     */
    int bluntThreshold();

    /**
     * 一次修复补回的耐久点数。
     *
     * @return 点数（默认 25）
     */
    int repairPoints();

    /**
     * 战斗结算要用的损耗域参数（一次取全）。
     *
     * <p><b>为什么单独一个方法</b>：基础伤害/护具减伤/攻击磨损永远一起被一次结算用到，
     * 分三次调用只会在配置热更新时读到「半新半旧」的一组值。</p>
     *
     * @return 损耗域参数（配置缺失时返回 {@link com.holzyn.actor.shared.dto.item.WearPolicyView#disabled()}）
     */
    com.holzyn.actor.shared.dto.item.WearPolicyView wearPolicy();
}
