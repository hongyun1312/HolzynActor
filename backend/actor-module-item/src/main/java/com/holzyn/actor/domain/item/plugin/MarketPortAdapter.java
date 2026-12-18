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

import com.holzyn.actor.domain.market.service.MarketService;
import com.holzyn.actor.shared.dto.item.MarketQuote;
import com.holzyn.actor.shared.dto.item.TradeRequest;
import com.holzyn.actor.shared.dto.item.TradeResult;
import com.holzyn.actor.shared.port.item.MarketPort;
import org.springframework.beans.factory.ObjectProvider;

/**
 * {@link MarketPort} 的过渡实现。
 *
 * <p><b>降级口径</b>：市场未装配时 {@code enabled()=false}、报价 {@code null}、结算 0 笔——
 * 调用方据此把 TRADE 判成「未知」并把 {@code market.*} 记成 SKIPPED_DISABLED，
 * 与关开关的行为一致。</p>
 */
public class MarketPortAdapter implements MarketPort {

    private final ObjectProvider<MarketService> marketServiceProvider;

    public MarketPortAdapter(ObjectProvider<MarketService> marketServiceProvider) {
        this.marketServiceProvider = marketServiceProvider;
    }

    private MarketService service() {
        return marketServiceProvider.getIfAvailable();
    }

    @Override
    public boolean enabled() {
        MarketService service = service();
        return service != null && service.enabled();
    }

    @Override
    public String currencyKey() {
        MarketService service = service();
        return service == null ? null : service.currencyKey();
    }

    @Override
    public MarketQuote quote(Long projectId, String sellerRef, String itemKey, long gameSecond) {
        MarketService service = service();
        return service == null ? null : service.quote(projectId, sellerRef, itemKey, gameSecond);
    }

    @Override
    public TradeResult trade(TradeRequest request) {
        MarketService service = service();
        if (service == null) {
            throw new IllegalStateException("市场未装配，market.trade 不能落地");
        }
        return service.trade(request);
    }

    @Override
    public int settleDebts(Long projectId, String buyerRef, long gameSecond) {
        MarketService service = service();
        return service == null ? 0 : service.settleDebts(projectId, buyerRef, gameSecond);
    }
}
