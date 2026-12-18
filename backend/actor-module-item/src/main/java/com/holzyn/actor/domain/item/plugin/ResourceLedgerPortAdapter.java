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
import com.holzyn.actor.domain.item.service.InventoryService;
import com.holzyn.actor.shared.port.world.ResourceLedgerPort;
import com.holzyn.actor.shared.view.ItemFlowView;
import com.holzyn.actor.shared.view.ResourceBalance;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * {@link ResourceLedgerPort} 的物品域实现（P4：资源账本只读面）。
 *
 * <p><b>它回答的问题</b>：{@code eco.item_stack}（现在有多少）与 {@code eco.item_ledger}
 * （怎么变成这么多的）是否一致。两者由 {@code InventoryService} 同一个写入口维护
 * （每次栈变化都写一条账、转移只记一行正数），所以
 * {@code Σ stack.quantity == Σ ledger.qty_delta} 是一个逐物品可验算的不变量。</p>
 *
 * <p><b>为什么在这里汇总而不是让调用方拉全表</b>：一个跑久的世界，账本可能上万行。
 * 对账页要的是「哪些物品账实不符」，group by 在库里做一次比把行搬进内存再分组便宜两个数量级；
 * 而且「按物品键归一」的规则（{@link InventoryService#normalizeItemKey}）只该有一份实现。</p>
 *
 * <p><b>为什么是只读</b>：写入口永远是 {@code InventoryService}。对账只验算，不修账——
 * 能自动修的不变量不叫不变量，那叫「掩码」。</p>
 *
 * <p><b>异常语义</b>：查询失败（表缺失/事务冲突）由调用方（world 的对账服务）收敛为
 * 「无法对账」；本适配器不吞异常，也不开事务（T2）。</p>
 */
@Slf4j
public class ResourceLedgerPortAdapter implements ResourceLedgerPort {

    /** 单次最多返回多少种物品（防对账页把全库物品一次拉出来）。 */
    private static final int MAX_ITEMS = 200;

    /** 单次最多返回多少条流水。 */
    private static final int MAX_ROWS = 500;

    private final ActorItemLedgerRepository ledgerRepository;

    private final ActorItemStackRepository stackRepository;

    /**
     * 构造。
     *
     * @param ledgerRepository 账本仓储
     *
     * @param stackRepository 持有栈仓储
     */
    public ResourceLedgerPortAdapter(ActorItemLedgerRepository ledgerRepository,
                                     ActorItemStackRepository stackRepository) {
        this.ledgerRepository = ledgerRepository;
        this.stackRepository = stackRepository;
    }

    @Override
    public List<ResourceBalance> balances(long projectId, int limit) {
        Map<String, long[]> stacks = sums(stackRepository.sumGroupByItem(projectId));
        Map<String, long[]> ledger = sums(ledgerRepository.netGroupByItem(projectId));
        List<ResourceBalance> out = new ArrayList<>(Math.max(stacks.size(), ledger.size()));
        // 键并集：只在账本里出现的物品（已耗尽/已腐烂）也要报，否则「账上有、栈上零」查不出来
        LinkedHashMap<String, Boolean> keys = new LinkedHashMap<>();
        stacks.keySet().forEach(k -> keys.put(k, Boolean.TRUE));
        ledger.keySet().forEach(k -> keys.put(k, Boolean.TRUE));
        for (String key : keys.keySet()) {
            long[] stack = stacks.getOrDefault(key, new long[]{0L, 0L});
            long[] book = ledger.getOrDefault(key, new long[]{0L, 0L});
            out.add(new ResourceBalance(key, stack[0], book[0], (int) book[1]));
        }
        out.sort(Comparator.comparingInt(ResourceBalance::rows).reversed()
                .thenComparing(ResourceBalance::itemKey));
        int max = clamp(limit, 1, MAX_ITEMS);
        return out.size() <= max ? out : new ArrayList<>(out.subList(0, max));
    }

    @Override
    public ResourceBalance balanceOf(long projectId, String itemKey) {
        String key = normalize(itemKey);
        if (key == null) {
            return new ResourceBalance(itemKey, 0L, 0L, 0);
        }
        Long stack = stackRepository.sumByItemKey(projectId, key);
        Long net = ledgerRepository.netOfItem(projectId, key);
        long ledgerNet = net == null ? 0L : net;
        int rows = (int) ledgerRepository.countOfItem(projectId, key);
        return new ResourceBalance(key, stack == null ? 0L : stack, ledgerNet, rows);
    }

    @Override
    public List<ItemFlowView> journal(long projectId, String itemKey, Long fromGameSecond, int limit) {
        String key = normalize(itemKey);
        if (key == null) {
            return List.of();
        }
        int max = clamp(limit, 1, MAX_ROWS);
        List<ActorItemLedger> rows = ledgerRepository.journal(projectId, key, fromGameSecond,
                PageRequest.of(0, max));
        if (rows == null || rows.isEmpty()) {
            return List.of();
        }
        List<ItemFlowView> out = new ArrayList<>(rows.size());
        for (ActorItemLedger row : rows) {
            out.add(new ItemFlowView(row.getId(), row.getItemKey(),
                    row.getQtyDelta() == null ? 0 : row.getQtyDelta(),
                    row.getFromRef(), row.getToRef(), row.getReason(),
                    row.getIdempotencyKey(), row.getEventId(), row.getGameSecond()));
        }
        return out;
    }

    /**
     * 汇总行 → {@code itemKey → [总量, 条数]}（两个仓储的返回形状一致，共用一段解析）。
     */
    private static Map<String, long[]> sums(List<Object[]> rows) {
        Map<String, long[]> out = new LinkedHashMap<>();
        if (rows == null) {
            return out;
        }
        for (Object[] row : rows) {
            if (row == null || row.length < 3 || row[0] == null) {
                continue;
            }
            String key = String.valueOf(row[0]);
            long total = row[1] == null ? 0L : ((Number) row[1]).longValue();
            long count = row[2] == null ? 0L : ((Number) row[2]).longValue();
            out.put(key, new long[]{total, count});
        }
        return out;
    }

    /** 物品键归一（与 {@code InventoryService} 同一入口，避免「面包 / 面包 」算成两种物品）。 */
    private static String normalize(String itemKey) {
        if (itemKey == null || itemKey.isBlank()) {
            return null;
        }
        try {
            return InventoryService.normalizeItemKey(itemKey);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
