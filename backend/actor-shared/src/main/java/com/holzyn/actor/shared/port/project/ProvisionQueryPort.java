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

package com.holzyn.actor.shared.port.project;

import com.holzyn.actor.shared.dto.item.ItemView;

import com.holzyn.actor.shared.port.item.InventoryPort;
import java.util.List;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 生活物资读面（P104）。
 *
 * <p><b>它是什么</b>：两件与「带着什么、去哪能买到」有关的判断——背包里最该吃/最该喝的那件，
 * 以及某个地点是否「像市场」（店铺或聚落核心）。规则原本写在 item 的两个纯静态工具里
 * （{@code ItemCarryText} / {@code ProvisionKit}）。</p>
 *
 * <p><b>为什么做端口而不是把静态工具搬进 shared</b>：{@code ProvisionKit} 是一张 350 行的
 * 品类表（铺货/聚落分级/店铺后缀），它服务 item 自己的铺货链路，会随物品域演进；搬进共享层
 * 等于把「什么算店铺」变成契约。端口只借出 npc 真正用到的三条判断，规则仍归 item 所有。</p>
 *
 * <p><b>为什么入参是 {@link ItemView} 列表</b>：背包快照本来就是共享视图（{@code InventoryPort}
 * 的返回类型），再包一层只会多一次拷贝。</p>
 */
@FrozenApi(since = "1.2.0", owner = "item", status = FrozenApi.Status.DRAFT,
        note = "P104；B7 替代 npc 直接调用 ItemCarryText / ProvisionKit")
public interface ProvisionQueryPort {

    /**
     * 背包里最该吃的那件（按恢复度与剩余量挑）。
     *
     * @param items 背包快照（可空）
     *
     * @return 食物；没有可吃的返回 {@code null}
     */
    ItemView bestFoodOf(List<ItemView> items);

    /**
     * 背包里最该喝的那件。
     *
     * @param items 背包快照（可空）
     *
     * @return 饮品；没有可喝的返回 {@code null}
     */
    ItemView bestDrinkOf(List<ItemView> items);

    /**
     * 这个地点名是否「像市场」（店铺前缀/后缀 或 聚落核心）。
     *
     * @param locationName 地点名（可空）
     *
     * @return true=可在此买/吃
     */
    boolean isMarketLike(String locationName);

    /**
     * 随身「快不能用了」的那件（成色低于阈值；优先武器/工具，其次其它）。
     *
 * <p><b> 加宽</b>：agent 的主动性扫描（「家伙快断了，想找人帮衬」）原本直接调
     * {@code ItemCarryText.wornOutOf}——那是一条 {@code agent -> item} 边。规则只有 item 域懂，
 * 所以按 的判据加宽本端口，而不是把静态工具搬进 shared。</p>
     *
     * @param items     物品视图（可空）
     *
     * @param threshold 成色阈值（低于它算「快不能用了」；&le;0 返回 {@code null}）
     *
     * @return 最该担心的一件；没有返回 {@code null}
     */
    ItemView wornOutOf(List<ItemView> items, int threshold);

    /**
     * 手里攒着、可以出手的那样货（数量够多、不是钱、不是口粮）。
     *
     * @param items       物品视图（可空）
     *
     * @param currencyKey 货币物品键（不作为货；可空）
     *
     * @param minQty      至少攒到多少件才算「一批货」（&lt;2 按 2）
     *
     * @return 数量最多的那样货；没有返回 {@code null}
     */
    ItemView surplusOf(List<ItemView> items, String currencyKey, int minQty);

    /**
     * 这个地点名是否「像店铺」（有店铺前缀/后缀）。
     *
 * <p><b> 加宽</b>：agent 的感知段（【此处的货】）要区分「真·店铺」与「聚落核心」——
     * 聚落本来就没有柜台，不该提示「柜台空空」。规则在 {@code ProvisionKit}，只借出判断。</p>
     *
     * @param locationName 地点名（可空）
     *
     * @return true=像店铺
     */
    boolean isShopLike(String locationName);

    /**
     * 这个地点名是否「聚落」（村/镇/城）。
     *
     * @param locationName 地点名（可空）
     *
     * @return true=聚落
     */
    boolean isSettlement(String locationName);

    /**
     * 随身物品的一句话描述（感知段「带着：」那一行）。
     *
     * <p>与 {@code ItemCarryText} 同一实现——排序（武器→食物→饮品→其余）与
     * 「成色满不写数字」的格式只有一处定义，否则感知段与裁决提示会各说一套。</p>
     *
     * @param items    物品视图（可空；一个状态层一条）
     *
     * @param maxItems 最多列几样（&le;0 用默认 8）
     *
     * @return 形如「面包×3、水×2」；没有物品返回空串
     */
    String renderCarried(List<ItemView> items, int maxItems);
}
