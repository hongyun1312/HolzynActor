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

package com.holzyn.actor.shared.view;

/**
 * 单个物品的「栈总量 vs 账本净额」（P4 资源账本对账读模型）。
 *
 * <p><b>为什么需要这一对数字</b>：{@code eco.item_stack} 是「现在有多少」，
 * {@code eco.item_ledger} 是「怎么变成这么多的」。两者必须恒等——
 * 每一行栈变化都写一条账（{@code InventoryService} 是唯一写入口），
 * 一次转移只记一行正数（方向由 {@code fromRef/toRef} 表达），于是
 * {@code Σ stack.quantity == Σ ledger.qty_delta} 是一个可以逐物品验算的不变量。
 * 不等就说明出现了绕过账本的写入，或者账本被按项目/物品切错了口径。</p>
 *
 * <p><b>为什么 {@code delta()} 是方法而不是分量</b>：它是派生的，落进 JSON 会让「同一事实两个字段」
 * 有机会不一致。前端/对账页直接调 {@link #delta()} 即可。</p>
 *
 * <p><b>为什么带 {@code rows}</b>：只报净额无法区分「一分没动」与「进了十袋又出了十袋」。
 * 条数是审计的最小上下文。</p>
 *
 * @param itemKey 物品键（已归一）
 *
 * @param stackTotal 持有栈总量（跨持有者/品质/耐久求和）
 *
 * @param ledgerNet 账本净额（{@code Σ qty_delta}）
 *
 * @param rows 账本条数（该物品在该项目下）
 */
public record ResourceBalance(String itemKey, long stackTotal, long ledgerNet, int rows) {

    /**
     * 差额（栈总量 − 账本净额）。
     *
     * @return 0 表示账实相符
     */
    public long delta() {
        return stackTotal - ledgerNet;
    }

    /**
     * 是否账实相符。
     *
     * @return true={@link #delta()} 为 0
     */
    public boolean balanced() {
        return delta() == 0L;
    }
}
