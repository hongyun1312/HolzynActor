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

import com.holzyn.actor.domain.item.fact.ItemStockFacts;
import com.holzyn.actor.shared.port.item.ItemStockPort;
import org.springframework.beans.factory.ObjectProvider;

/**
 * {@link ItemStockPort} 的过渡实现。
 *
 * <p><b>这是纯转发</b>：{@code ItemStockFacts} 的实现一条不改，端口只负责把
 * 「world 直连 item 的事实同步类」换成「world 认契约、item 认实现」。
 * 三个方法都允许静默失败（实现内部吞异常并告警），这里不做二次包装。</p>
 */
public class ItemStockPortAdapter implements ItemStockPort {

    private final ObjectProvider<ItemStockFacts> stockFactsProvider;

    public ItemStockPortAdapter(ObjectProvider<ItemStockFacts> stockFactsProvider) {
        this.stockFactsProvider = stockFactsProvider;
    }

    @Override
    public void syncHolder(Long projectId, String holderRef, String itemKey, long gameSecond) {
        ItemStockFacts facts = stockFactsProvider.getIfAvailable();
        if (facts != null) {
            facts.syncHolder(projectId, holderRef, itemKey, gameSecond);
        }
    }

    @Override
    public void syncPair(Long projectId, String fromRef, String toRef, String itemKey, long gameSecond) {
        ItemStockFacts facts = stockFactsProvider.getIfAvailable();
        if (facts != null) {
            facts.syncPair(projectId, fromRef, toRef, itemKey, gameSecond);
        }
    }

    @Override
    public void syncAll(Long projectId, String holderRef, long gameSecond) {
        ItemStockFacts facts = stockFactsProvider.getIfAvailable();
        if (facts != null) {
            facts.syncAll(projectId, holderRef, gameSecond);
        }
    }
}
