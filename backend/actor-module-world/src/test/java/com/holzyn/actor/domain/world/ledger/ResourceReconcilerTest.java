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
import com.holzyn.actor.shared.dto.agent.ActionPlanView;
import com.holzyn.actor.shared.port.agent.ActionPlanPort;
import com.holzyn.actor.shared.port.world.ResourceLedgerPort;
import com.holzyn.actor.shared.view.ItemFlowView;
import com.holzyn.actor.shared.view.ResourceBalance;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 粮食流水对账（P4）：三件事——数量守恒、归因完整、结论已落。
 *
 * <p>用例刻意从「账对得上」开始，逐个破坏一个条件：差额、空幂等键、孤儿计划、
 * 计划没结论。每破坏一条都必须 `balanced=false` 且问题清单里出现对应那句人话——
 * 对账工具最大的风险不是漏报，而是「什么都报平」。</p>
 */
class ResourceReconcilerTest {

    private static final long PROJECT_ID = 1L;

    private ResourceLedgerPort ledger;
    private ActionPlanPort plans;
    private ResourceReconciler reconciler;

    @BeforeEach
    void setUp() {
        ledger = mock(ResourceLedgerPort.class);
        plans = mock(ActionPlanPort.class);
        reconciler = new ResourceReconciler(provider(ledger), provider(plans));
    }

    @Test
    @DisplayName("账实相符 + 每笔可归因 + 计划有结论 → balanced=true，桶按原因分开")
    void balancedItemPasses() {
        // 世界口径：产出 10、消耗 2、转移 2（转移守恒，不计入净额）→ 栈 8 = 账本净额 8
        when(ledger.balanceOf(PROJECT_ID, "flour")).thenReturn(new ResourceBalance("flour", 8L, 8L, 3));
        when(ledger.journal(anyLong(), anyString(), any(), anyInt())).thenReturn(List.of(
                flow(1L, "flour", 10, null, "npc:10", "initial", null),
                flow(2L, "flour", -2, "npc:10", null, "consume", "plan:7:op:0"),
                flow(3L, "flour", 2, "loc:9", "npc:10", "trade", "plan:8:op:0")));
        when(plans.actionPlanOf(7L)).thenReturn(donePlan(7L, "success"));
        when(plans.actionPlanOf(8L)).thenReturn(donePlan(8L, "partial"));

        List<ResourceReconcileReport> reports = reconciler.reconcile(PROJECT_ID, "flour", 20, 200);

        assertEquals(1, reports.size());
        ResourceReconcileReport report = reports.get(0);
        assertTrue(report.balanced(), "问题：" + report.problems());
        assertEquals(0L, report.delta());
        assertEquals(2, report.planAttributed());
        assertEquals(0, report.unattributed());
        assertEquals(3, report.buckets().size());
        assertEquals(8L, report.journalSum(), "转移行不计入世界净额（10 产出 − 2 消耗）");
    }

    @Test
    @DisplayName("栈与账本对不上：balanced=false 且问题里写明差额")
    void stackLedgerMismatchIsReported() {
        when(ledger.balanceOf(PROJECT_ID, "flour")).thenReturn(new ResourceBalance("flour", 7L, 10L, 1));
        when(ledger.journal(anyLong(), anyString(), any(), anyInt())).thenReturn(List.of());

        ResourceReconcileReport report = reconciler.reconcile(PROJECT_ID, "flour", 20, 200).get(0);

        assertFalse(report.balanced());
        assertEquals(-3L, report.delta());
        assertTrue(report.problems().stream().anyMatch(p -> p.contains("账实不符")), report.problems().toString());
    }

    @Test
    @DisplayName("物资流水没有幂等键：归因不全，balanced=false（结果对但过程不可解释）")
    void unattributedMaterialFlowIsReported() {
        when(ledger.balanceOf(PROJECT_ID, "flour")).thenReturn(new ResourceBalance("flour", 8L, 8L, 2));
        when(ledger.journal(anyLong(), anyString(), any(), anyInt())).thenReturn(List.of(
                flow(1L, "flour", 10, null, "npc:10", "initial", null),
                flow(2L, "flour", -2, "npc:10", null, "consume", null)));

        ResourceReconcileReport report = reconciler.reconcile(PROJECT_ID, "flour", 20, 200).get(0);

        assertFalse(report.balanced());
        assertEquals(1, report.unattributed());
        assertTrue(report.problems().stream().anyMatch(p -> p.contains("没有幂等键")), report.problems().toString());
    }

    @Test
    @DisplayName("流水指向不存在的计划：孤儿归因")
    void orphanPlanIsReported() {
        when(ledger.balanceOf(PROJECT_ID, "flour")).thenReturn(new ResourceBalance("flour", 8L, 8L, 1));
        when(ledger.journal(anyLong(), anyString(), any(), anyInt())).thenReturn(List.of(
                flow(1L, "flour", -2, "npc:10", null, "consume", "plan:99:op:0")));
        when(plans.actionPlanOf(99L)).thenReturn(null);

        ResourceReconcileReport report = reconciler.reconcile(PROJECT_ID, "flour", 20, 200).get(0);

        assertFalse(report.balanced());
        assertEquals(1, report.orphanPlan());
        assertTrue(report.problems().stream().anyMatch(p -> p.contains("不存在的计划")), report.problems().toString());
    }

    @Test
    @DisplayName("计划存在但结论为空：P4 之前失败路径最常漏的一环")
    void planWithoutVerdictIsReported() {
        when(ledger.balanceOf(PROJECT_ID, "flour")).thenReturn(new ResourceBalance("flour", 8L, 8L, 1));
        when(ledger.journal(anyLong(), anyString(), any(), anyInt())).thenReturn(List.of(
                flow(1L, "flour", -2, "npc:10", null, "consume", "plan:7:op:0")));
        when(plans.actionPlanOf(7L)).thenReturn(donePlan(7L, null));

        ResourceReconcileReport report = reconciler.reconcile(PROJECT_ID, "flour", 20, 200).get(0);

        assertFalse(report.balanced());
        assertEquals(1, report.planWithoutVerdict());
        assertTrue(report.problems().stream().anyMatch(p -> p.contains("没有裁决结论")),
                report.problems().toString());
    }

    @Test
    @DisplayName("物品域未装配：报「无法对账」，绝不返回空列表冒充账平")
    void missingLedgerReportsUnavailable() {
        ResourceReconciler withoutLedger = new ResourceReconciler(provider(null), provider(plans));

        List<ResourceReconcileReport> reports = withoutLedger.reconcile(PROJECT_ID, "flour", 20, 200);

        assertEquals(1, reports.size());
        assertFalse(reports.get(0).balanced());
        assertTrue(reports.get(0).problems().get(0).contains("无法对账"));
    }

    @Test
    @DisplayName("不给物品键：按账本条数对前 N 种")
    void blankItemKeyWalksBalances() {
        when(ledger.balances(PROJECT_ID, 20)).thenReturn(List.of(
                new ResourceBalance("flour", 5L, 5L, 2),
                new ResourceBalance("bread", 3L, 3L, 1)));
        when(ledger.balanceOf(PROJECT_ID, "flour")).thenReturn(new ResourceBalance("flour", 5L, 5L, 2));
        when(ledger.balanceOf(PROJECT_ID, "bread")).thenReturn(new ResourceBalance("bread", 3L, 3L, 1));
        when(ledger.journal(anyLong(), anyString(), any(), anyInt())).thenReturn(List.of());

        List<ResourceReconcileReport> reports = reconciler.reconcile(PROJECT_ID, "", 20, 200);

        assertEquals(2, reports.size());
        assertEquals("flour", reports.get(0).itemKey());
    }

    // ==================== 夹具 ====================

    private static ItemFlowView flow(Long id, String itemKey, int qty, String from, String to,
                                     String reason, String key) {
        return new ItemFlowView(id, itemKey, qty, from, to, reason, key, 300L, 1000L);
    }

    private static ActionPlanView donePlan(Long planId, String verdict) {
        return new ActionPlanView(planId, 10L, "{\"action\":\"吃面包\"}", "manual", "done",
                null, 300L, null, null, null, null, verdict, verdict == null ? null : "OK");
    }

    @SuppressWarnings("unchecked")
    private static <T> ObjectProvider<T> provider(T value) {
        ObjectProvider<T> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(value);
        return provider;
    }
}
