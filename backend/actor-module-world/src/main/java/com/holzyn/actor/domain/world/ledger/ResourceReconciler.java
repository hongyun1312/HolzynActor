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

package com.holzyn.actor.domain.world.ledger;

import com.holzyn.actor.domain.world.vo.ResourceReconcileReport;
import com.holzyn.actor.domain.world.vo.ResourceReconcileReport.ResourceBucket;
import com.holzyn.actor.shared.dto.agent.ActionPlanView;
import com.holzyn.actor.shared.port.agent.ActionPlanPort;
import com.holzyn.actor.shared.port.world.ResourceLedgerPort;
import com.holzyn.actor.shared.view.ItemFlowView;
import com.holzyn.actor.shared.view.ResourceBalance;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 资源账本对账（P4：`资源账本首条链` 的验收工具 + 只读端点后端）。
 *
 * <p><b>对的是什么</b>：</p>
 * <ol>
 *   <li><b>数量守恒</b>：{@code Σ item_stack.quantity == Σ item_ledger.qty_delta}。
 *       {@code InventoryService} 是唯一写入口，每次栈变化都写一行账、转移只记一行正数，
 *       所以这个等式必须恒成立；不等就是「有人绕过了账本」或「账按别的口径切了」。</li>
 *   <li><b>归因完整</b>：物资类流水（消耗/交易/制作/赠予/修理/拾取）必须带幂等键。
 *       效果链路写的是 {@code plan:{planId}:op:{i}}（{@code EffectApplierImpl.idempotency}），
 *       对话链路写的是 {@code dialog:{msgId}:op:{i}}。空键说明这笔物资变化不是从「一次行为」来的。</li>
 *   <li><b>结论落地</b>：计划归因的流水，其计划行必须存在且 {@code verdict} 非空——
 *       P4 之前「效果落了但计划还写着 planned」「失败了却没有结论」都出现过，这条是唯一能事后查出来的网。</li>
 * </ol>
 *
 * <p><b>为什么它住在 world 而不是 item</b>：数量守恒属于物品域，但「这笔消耗是哪条行动造成的、
 * 那条行动判成了没有」跨了裁决域与计划域。放在 world 才不需要让 item 反向依赖 npc 的计划表
 * （那是跨引擎边，`ModuleBoundaryTest` 会红）。读面仍全部经 {@code shared.port}。</p>
 *
 * <p><b>为什么只读、且不自动修</b>：能自动修的不变量不叫不变量。对账报告只回答「有没有问题、
 * 是哪一条」，修账必须由人看过报告后决定——自动补齐等于把「绕过写入口」永久掩埋。</p>
 */
@Slf4j
@Service
public class ResourceReconciler {

    /** 计划幂等键形状（{@code EffectApplierImpl#idempotency}）。 */
    private static final Pattern PLAN_KEY = Pattern.compile("^plan:(\\d+):op:(\\d+)$");

    /** 物资类原因：这些流水必须能追到一次行为（计划或对话）。 */
    private static final Set<String> MATERIAL_REASONS = Set.of(
            "consume", "trade", "craft", "gift", "repair", "loot");

    /** 全量对账时最多看多少种物品（端点参数可调低，不可调高）。 */
    private static final int MAX_ITEMS = 200;

    /** 单物品最多读多少条流水。 */
    private static final int MAX_FLOW = 500;

    private final ObjectProvider<ResourceLedgerPort> ledgerProvider;

    private final ObjectProvider<ActionPlanPort> actionPlanProvider;

    /**
     * 构造。
     *
     * @param ledgerProvider 资源账本只读端口（物品域未装配时缺席）
     *
     * @param actionPlanProvider 计划只读端口（计划域缺席时归因只报不可查，不拦对账）
     */
    public ResourceReconciler(ObjectProvider<ResourceLedgerPort> ledgerProvider,
                              ObjectProvider<ActionPlanPort> actionPlanProvider) {
        this.ledgerProvider = ledgerProvider;
        this.actionPlanProvider = actionPlanProvider;
    }

    /**
     * 对账入口：给了物品键就对一种，没给就按账本条数从多到少对前 {@code limit} 种。
     *
     * <p>物品域未装配时返回一个「无法对账」的报告（{@code balanced=false} + 问题说明）——
     * 把「查不到」当成「账平」是这类工具最容易犯的错。</p>
     *
     * @param projectId 项目 ID
     *
     * @param itemKey 物品键（可空=全量前 N 种）
     *
     * @param limit 全量时最多几种（{@code <=0} 按 20）
     *
     * @param flowLimit 每个物品最多读多少条流水（{@code <=0} 按 200）
     *
     * @return 报告列表（永不 {@code null}；空列表=该项目没有任何物品与账）
     */
    public List<ResourceReconcileReport> reconcile(long projectId, String itemKey, int limit, int flowLimit) {
        ResourceLedgerPort ledger = ledgerProvider.getIfAvailable();
        if (ledger == null) {
            return List.of(unavailable(itemKey == null ? "" : itemKey,
                    "物品域未装配（item.enabled=false 或插件缺席），无法对账"));
        }
        int flow = Math.max(1, Math.min(MAX_FLOW, flowLimit <= 0 ? 200 : flowLimit));
        if (itemKey != null && !itemKey.isBlank()) {
            return List.of(reconcileOne(ledger, projectId, itemKey, flow));
        }
        int max = Math.max(1, Math.min(MAX_ITEMS, limit <= 0 ? 20 : limit));
        List<ResourceBalance> balances = ledger.balances(projectId, max);
        List<ResourceReconcileReport> out = new ArrayList<>(balances == null ? 0 : balances.size());
        if (balances == null) {
            return out;
        }
        for (ResourceBalance balance : balances) {
            out.add(reconcileOne(ledger, projectId, balance.itemKey(), flow));
        }
        return out;
    }

    /**
     * 单物品对账。
     *
     * @param ledger 账本端口
     *
     * @param projectId 项目 ID
     *
     * @param itemKey 物品键
     *
     * @param flowLimit 流水条数上限
     *
     * @return 报告
     */
    private ResourceReconcileReport reconcileOne(ResourceLedgerPort ledger, long projectId,
                                                 String itemKey, int flowLimit) {
        ResourceBalance balance = ledger.balanceOf(projectId, itemKey);
        List<ItemFlowView> flows = ledger.journal(projectId, itemKey, null, flowLimit);
        if (flows == null) {
            flows = List.of();
        }
        List<String> problems = new ArrayList<>();
        if (!balance.balanced()) {
            problems.add("账实不符：栈 " + balance.stackTotal() + " ≠ 账本净额 " + balance.ledgerNet()
                    + "（差额 " + balance.delta() + "）");
        }
        long journalSum = 0L;
        int planAttributed = 0;
        int unattributed = 0;
        int orphan = 0;
        int withoutVerdict = 0;
        Map<String, long[]> bucketMap = new LinkedHashMap<>();
        ActionPlanPort plans = actionPlanProvider.getIfAvailable();
        for (ItemFlowView flow : flows) {
            // 世界层面净增减：产出 +、消耗 −、**转移 0**（守恒，方向由 from/to 表达）。
            // 与 ActorItemLedgerRepository#netOfItem 的 CASE 口径一致——历史库里给转移写过
            // +qty 的行也在读侧归零，否则「窗口净额」与「账本净额」会差出一个交易额（P6-A1）。
            int delta = worldDelta(flow);
            journalSum += delta;
            mergeBucket(bucketMap, flow.reason(), delta);
            String key = flow.idempotencyKey();
            if (key == null || key.isBlank()) {
                if (MATERIAL_REASONS.contains(normalizeReason(flow.reason()))) {
                    unattributed++;
                }
                continue;
            }
            Matcher matcher = PLAN_KEY.matcher(key);
            if (!matcher.matches()) {
                continue;
            }
            planAttributed++;
            if (plans == null) {
                continue;
            }
            Long planId = parseLong(matcher.group(1));
            ActionPlanView plan = planId == null ? null : plans.actionPlanOf(planId);
            if (plan == null) {
                orphan++;
                continue;
            }
            if (plan.verdict() == null || plan.verdict().isBlank()) {
                withoutVerdict++;
            }
        }
        int rows = balance.rows();
        if (rows > flows.size()) {
            problems.add("流水窗口不完整：账本 " + rows + " 条，本次只读 " + flows.size() + " 条（桶净额仅供参考）");
        }
        if (Math.abs(journalSum) != Math.abs(balance.ledgerNet())) {
            problems.add("窗口净额与账本净额不一致：窗口 " + journalSum + " ≠ 账本 " + balance.ledgerNet()
                    + "（窗口被截断时属正常）");
        }
        if (unattributed > 0) {
            problems.add("有 " + unattributed + " 条物资流水没有幂等键（无法追到一次行为）");
        }
        if (orphan > 0) {
            problems.add("有 " + orphan + " 条流水指向不存在的计划（计划表被清理或键写错）");
        }
        if (withoutVerdict > 0) {
            problems.add("有 " + withoutVerdict + " 条流水对应的计划没有裁决结论（verdict 为空）");
        }
        List<ResourceBucket> buckets = new ArrayList<>(bucketMap.size());
        bucketMap.forEach((reason, v) -> buckets.add(new ResourceBucket(reason, v[0], (int) v[1])));
        buckets.sort(Comparator.comparingLong(b -> -Math.abs(b.qtyDelta())));
        boolean balanced = balance.balanced() && unattributed == 0 && orphan == 0 && withoutVerdict == 0;
        return new ResourceReconcileReport(balance.itemKey(), balanced, balance.stackTotal(),
                balance.ledgerNet(), balance.delta(), rows, flows.size(), journalSum,
                planAttributed, unattributed, orphan, withoutVerdict, buckets, problems);
    }

    /** 「无法对账」报告（物品域缺席时唯一诚实的答案）。 */
    private static ResourceReconcileReport unavailable(String itemKey, String problem) {
        return new ResourceReconcileReport(itemKey, false, 0L, 0L, 0L, 0, 0, 0L, 0, 0, 0, 0,
                List.of(), List.of(problem));
    }

    private static void mergeBucket(Map<String, long[]> buckets, String reason, int qtyDelta) {
        String key = normalizeReason(reason);
        long[] cell = buckets.computeIfAbsent(key, k -> new long[]{0L, 0L});
        cell[0] += qtyDelta;
        cell[1] += 1;
    }

    /**
     * 一条流水在世界层面的净增减。
     *
     * <p>两侧都有持有者的行是「转移」：栈上一增一减，世界总量不变，净额必须是 0。
     * 早期实现把转移行写成 {@code +qty}（想用正数表达方向），导致账本净额把交易额也算成产出。</p>
     *
     * @param flow 流水
     * @return 世界层面净增减
     */
    private static int worldDelta(ItemFlowView flow) {
        if (flow == null) {
            return 0;
        }
        boolean transfer = flow.fromRef() != null && !flow.fromRef().isBlank()
                && flow.toRef() != null && !flow.toRef().isBlank();
        return transfer ? 0 : flow.qtyDelta();
    }

    private static String normalizeReason(String reason) {
        return reason == null || reason.isBlank() ? "other" : reason.trim().toLowerCase();
    }

    private static Long parseLong(String text) {
        try {
            return Long.parseLong(text);
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
