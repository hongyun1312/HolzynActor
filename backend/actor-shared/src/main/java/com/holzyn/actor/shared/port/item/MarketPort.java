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

import com.holzyn.actor.shared.dto.item.MarketQuote;
import com.holzyn.actor.shared.dto.item.TradeRequest;
import com.holzyn.actor.shared.dto.item.TradeResult;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 市场契约（P38）。
 *
 * <p><b>为什么报价与成交都在这里</b>：两者读的是同一套账（{@code actor_market_ledger}
 * 的供需量 + 资金行），且「价格怎么算」是物品域的知识（{@link com.holzyn.actor.shared.util.MarketPricing}）。
 * 让 world 自己调公式、再让 market 自己算一遍，就是「同一价格两处算」的开始。</p>
 *
 * <p><b>为什么赊账结算是端口方法而不是 effect</b>：{@code market.settle} 是「把欠的钱还上」，
 * 它不产生新的物品流动，只改账。调用方（world 的效果结算）只需要「还掉了多少」这个整数。</p>
 *
 * <p><b>为什么 {@code currencyKey} 是端口方法</b>：货币键来自市场配置
 * （{@code holzyn.actor.market.currency-key}），world 不该为此再读一份配置——
 * 读两次就会出现「报价按金币、扣款按银币」。</p>
 */
@FrozenApi(since = "1.2.0", owner = "item", status = FrozenApi.Status.DRAFT,
        note = "第 141 次；world 侧 TRADE 裁决上下文与 market.* 结算的唯一入口")
public interface MarketPort {

    /**
     * 市场域是否启用。
     *
     * @return true=可报价/可成交
     */
    boolean enabled();

    /**
     * 本项目的货币物品键。
     *
     * @return 货币键（如 {@code currency:gold}）
     */
    String currencyKey();

    /**
     * 一次报价（不落库）。
     *
     * @param projectId 项目 ID
     *
     * @param sellerRef 卖方持有者 ref
     *
     * @param itemKey 物品键
     *
     * @param gameSecond 游戏秒
     *
     * @return 报价；无该物品/无法定价返回 {@code null}
     */
    MarketQuote quote(Long projectId, String sellerRef, String itemKey, long gameSecond);

    /**
     * 成交（转账 + 换货 + 记账，幂等由 {@code idempotencyKey} 保证）。
     *
     * @param request 成交请求
     *
     * @return 成交结果（重放时 {@code replay=true}）
     */
    TradeResult trade(TradeRequest request);

    /**
     * 还清该买方在本项目的欠账（按时间顺序逐笔）。
     *
     * @param projectId 项目 ID
     *
     * @param buyerRef 买方 ref
     *
     * @param gameSecond 游戏秒
     *
     * @return 实际还掉的笔数；钱不够时返回 0（不抛异常）
     */
    int settleDebts(Long projectId, String buyerRef, long gameSecond);
}
