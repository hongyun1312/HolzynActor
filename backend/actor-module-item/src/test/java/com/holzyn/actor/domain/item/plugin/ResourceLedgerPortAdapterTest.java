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

import com.holzyn.actor.domain.item.entity.ActorItemLedger;
import com.holzyn.actor.domain.item.repository.ActorItemLedgerRepository;
import com.holzyn.actor.domain.item.repository.ActorItemStackRepository;
import com.holzyn.actor.shared.view.ItemFlowView;
import com.holzyn.actor.shared.view.ResourceBalance;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Pageable;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 资源账本只读面（P4）：两个仓储的汇总行 → {@link ResourceBalance} 的映射口径。
 *
 * <p><b>为什么这层必须有自己的测试</b>：{@code balanceOf} 一度用「单行两列 {@code Object[]}」
 * 接 {@code netOfItem}，在 Hibernate 上退化成整个结果集的数组，真实冒烟直接
 * {@code ClassCastException}（P4 第一次冒烟 500）。单测打桩打的是<b>仓储签名</b>，
 * 所以这里的价值是钉住「适配器只做标量装配」——标量返回没有形状歧义。</p>
 */
class ResourceLedgerPortAdapterTest {

    private final ActorItemLedgerRepository ledgerRepository = mock(ActorItemLedgerRepository.class);

    private final ActorItemStackRepository stackRepository = mock(ActorItemStackRepository.class);

    private final ResourceLedgerPortAdapter adapter =
            new ResourceLedgerPortAdapter(ledgerRepository, stackRepository);

    @Test
    @DisplayName("balanceOf：栈总量 + 账本净额 + 账本条数三列齐")
    void balanceOfMergesStackAndLedger() {
        when(stackRepository.sumByItemKey(1L, "面包")).thenReturn(3L);
        when(ledgerRepository.netOfItem(1L, "面包")).thenReturn(2L);
        when(ledgerRepository.countOfItem(1L, "面包")).thenReturn(5L);

        ResourceBalance balance = adapter.balanceOf(1L, "面包");

        assertEquals("面包", balance.itemKey());
        assertEquals(3L, balance.stackTotal());
        assertEquals(2L, balance.ledgerNet());
        assertEquals(5, balance.rows());
        assertEquals(1L, balance.delta());
        assertFalse(balance.balanced());
    }

    @Test
    @DisplayName("balanceOf：仓储返回 null 净额/总量时按 0，不抛异常")
    void balanceOfToleratesNullScalars() {
        when(stackRepository.sumByItemKey(1L, "水")).thenReturn(null);
        when(ledgerRepository.netOfItem(1L, "水")).thenReturn(null);

        ResourceBalance balance = adapter.balanceOf(1L, "水");

        assertEquals(0L, balance.stackTotal());
        assertEquals(0L, balance.ledgerNet());
        assertEquals(0, balance.rows());
        assertTrue(balance.balanced());
    }

    @Test
    @DisplayName("balanceOf：空物品键直接给零余额（不查库）")
    void balanceOfBlankKeyIsZero() {
        ResourceBalance balance = adapter.balanceOf(1L, "  ");

        assertEquals(0L, balance.stackTotal());
        assertEquals(0L, balance.ledgerNet());
        assertEquals(0, balance.rows());
    }

    @Test
    @DisplayName("balances：只在账本里出现的键也要报（账上有、栈上零）")
    void balancesKeepsLedgerOnlyKeys() {
        when(stackRepository.sumGroupByItem(1L)).thenReturn(List.<Object[]>of(
                new Object[]{"面包", 1L, 3L}));
        when(ledgerRepository.netGroupByItem(1L)).thenReturn(List.<Object[]>of(
                new Object[]{"面包", 1L, 4L},
                new Object[]{"旧信", -1L, 2L}));

        List<ResourceBalance> balances = adapter.balances(1L, 20);

        assertEquals(2, balances.size());
        ResourceBalance bread = byKey(balances, "面包");
        assertEquals(1L, bread.stackTotal());
        assertEquals(1L, bread.ledgerNet());
        assertEquals(4, bread.rows());
        ResourceBalance letter = byKey(balances, "旧信");
        assertEquals(0L, letter.stackTotal());
        assertEquals(-1L, letter.ledgerNet());
        assertEquals(2, letter.rows());
    }

    @Test
    @DisplayName("balances：按账本条数降序（对账先看流水多的）")
    void balancesSortedByRowsDesc() {
        when(stackRepository.sumGroupByItem(1L)).thenReturn(List.of());
        when(ledgerRepository.netGroupByItem(1L)).thenReturn(List.<Object[]>of(
                new Object[]{"少", 1L, 1L},
                new Object[]{"多", 2L, 9L}));

        List<ResourceBalance> balances = adapter.balances(1L, 20);

        assertEquals("多", balances.get(0).itemKey());
        assertEquals("少", balances.get(1).itemKey());
    }

    @Test
    @DisplayName("balances：limit 生效，且非法值夹到 1（0/负数不会把整库拉出来）")
    void balancesRespectsLimit() {
        when(stackRepository.sumGroupByItem(1L)).thenReturn(List.of());
        when(ledgerRepository.netGroupByItem(1L)).thenReturn(List.<Object[]>of(
                new Object[]{"甲", 1L, 3L},
                new Object[]{"乙", 1L, 2L},
                new Object[]{"丙", 1L, 1L}));

        assertEquals(1, adapter.balances(1L, 1).size());
        assertEquals(1, adapter.balances(1L, 0).size());
        assertEquals(1, adapter.balances(1L, -5).size());
        assertEquals(3, adapter.balances(1L, 999).size());
    }

    @Test
    @DisplayName("journal：行 → 视图（含幂等键/事件/游戏秒）")
    void journalMapsRows() {
        ActorItemLedger row = new ActorItemLedger();
        row.setId(7L);
        row.setItemKey("面包");
        row.setQtyDelta(-1);
        row.setFromRef("npc:1");
        row.setToRef(null);
        row.setReason("consume");
        row.setIdempotencyKey("plan:9:op:0");
        row.setEventId(11L);
        row.setGameSecond(300L);
        when(ledgerRepository.journal(eq(1L), eq("面包"), eq(null), any(Pageable.class)))
                .thenReturn(List.of(row));

        List<ItemFlowView> flows = adapter.journal(1L, "面包", null, 50);

        assertEquals(1, flows.size());
        ItemFlowView flow = flows.get(0);
        assertEquals(7L, flow.id());
        assertEquals(-1, flow.qtyDelta());
        assertEquals("plan:9:op:0", flow.idempotencyKey());
        assertEquals(11L, flow.eventId());
        assertEquals(300L, flow.gameSecond());
    }

    @Test
    @DisplayName("journal：空物品键返回空列表（不查库）")
    void journalBlankKeyIsEmpty() {
        assertTrue(adapter.journal(1L, null, null, 50).isEmpty());
        assertTrue(adapter.journal(1L, " ", 10L, 50).isEmpty());
    }

    private static ResourceBalance byKey(List<ResourceBalance> balances, String key) {
        return balances.stream().filter(b -> key.equals(b.itemKey())).findFirst().orElseThrow();
    }
}
