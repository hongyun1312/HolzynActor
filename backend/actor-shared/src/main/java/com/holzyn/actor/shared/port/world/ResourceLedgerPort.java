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

package com.holzyn.actor.shared.port.world;

import com.holzyn.actor.shared.contract.FrozenApi;
import com.holzyn.actor.shared.port.item.InventoryPort;
import com.holzyn.actor.shared.view.ItemFlowView;
import com.holzyn.actor.shared.view.ResourceBalance;

import java.util.List;

/**
 * 资源账本只读契约（P166，P4「资源账本首条链 / 粮食流水对账」）。
 *
 * <p><b>谁提供</b>：{@code item} 插件（{@code eco.item_stack} + {@code eco.item_ledger}）。
 * <b>谁消费</b>：world 的 {@code ResourceReconciler}（对账 + 只读端点）。</p>
 *
 * <p><b>为什么只读</b>：写入口是 {@code InventoryService}（唯一写者，<code>item</code> 内部）。
 * 世界侧要做的是「验算这份账」，不是「改这份账」。给它任何写方法，都会出现第二个能
 * 直接加减库存的模块——那正是表所有权测试在守的东西。</p>
 *
 * <p><b>为什么不是 {@code InventoryPort} 的扩展</b>：{@code InventoryPort} 是<b>按持有者</b>看
 * 「他有什么」（决策/提示词/裁决要的），本契约是<b>按物品</b>看「这一种东西在全世界的进出」。
 * 两者一个回答角色处境、一个回答世界账目，混成一个端口会让「谁的背包」与「世界的账」
 * 在契约上不可区分，也会把对账这种低频全表扫描塞进每 tick 都要调用的热路径。</p>
 *
 * <p><b>降级口径</b>：物品域未装配时该端口不存在（{@code ItemProperties.enabled=true} 才装配
 * {@code InventoryPort}，本端口跟随同一开关）；调用方必须容忍缺席并如实报「无法对账」，
 * 不得把「查不到」当成「账平」。</p>
 */
@FrozenApi(since = "1.2.0", owner = "item", status = FrozenApi.Status.DRAFT,
        note = "P4：资源账本只读面（栈总量 vs 账本净额 + 流水）；写入口仍是 InventoryService")
public interface ResourceLedgerPort {

    /**
     * 全项目的物品净额（按账本条数倒序，取前 {@code limit} 种）。
     *
     * <p>对账页/冒烟要一次看「哪些物品的账实不符」，逐个物品问会把 N 次全表扫描搬进一次请求。</p>
     *
     * @param projectId 项目 ID
     *
     * @param limit 最多返回几种（{@code <=0} 按 1 处理；实现另有硬上限）
     *
     * @return 余额列表（永不 {@code null}）
     */
    List<ResourceBalance> balances(long projectId, int limit);

    /**
     * 单个物品的余额（项目内全部持有者求和）。
     *
     * @param projectId 项目 ID
     *
     * @param itemKey 物品键（调用方原样传入，实现按 {@code InventoryService} 的口径归一）
     *
     * @return 余额；该项目从无该物品的账时返回「全 0」（永不 {@code null}）
     */
    ResourceBalance balanceOf(long projectId, String itemKey);

    /**
     * 某个物品的流水（新→旧）。
     *
     * @param projectId 项目 ID
     *
     * @param itemKey 物品键
     *
     * @param fromGameSecond 起始游戏秒（含；{@code null}=不限）
     *
     * @param limit 最多返回条数（{@code <=0} 按 1 处理）
     *
     * @return 流水列表（永不 {@code null}）
     */
    List<ItemFlowView> journal(long projectId, String itemKey, Long fromGameSecond, int limit);
}
