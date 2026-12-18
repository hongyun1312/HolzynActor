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

package com.holzyn.actor.domain.agent.plugin;

import com.holzyn.actor.domain.agent.runtime.BudgetGuard;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Unit tests for the budget window methods of AgentRuntimePortAdapter (P99), from P2a-2.
 *
 * Only the five window methods added by P2a-2 and the delegation and degradation semantics of the existing
 * tryConsumeAiBudget are covered: when the budget guard is present every call forwards to BudgetGuard, and when it is
 * missing the historical behaviour is kept, meaning opening or closing a window is a no-op, the used amount is 0 and a
 * deduction returns false, so the state advancement of npc does not fail to start because of a trimmed wiring.
 */
class AgentRuntimePortAdapterTest {

    @Test
    @DisplayName("预算闸存在：开/关窗口、已用计数、扣减全部委托到同一个 BudgetGuard")
    void delegatesBudgetWindowToGuard() {
        BudgetGuard guard = new BudgetGuard();
        AgentRuntimePortAdapter adapter = adapterWith(guard);

        adapter.beginAiBudgetWindow(2L, 7);
        assertEquals(7, guard.remaining(2L), "开窗预算应落在真实 guard 上");
        assertTrue(adapter.tryConsumeAiBudget(2L));
        assertEquals(1, adapter.usedAiBudget(2L));
        adapter.endAiBudgetWindow(2L);
        assertEquals(-1, guard.budgetTotal(2L), "关窗后窗口应消失（无泄漏）");
        assertFalse(adapter.tryConsumeAiBudget(2L), "窗口关闭后扣减失败");
    }

    @Test
    @DisplayName("批次窗口：开/关委托，引用计数归零才真正关闭")
    void delegatesBatchWindowToGuard() {
        BudgetGuard guard = new BudgetGuard();
        AgentRuntimePortAdapter adapter = adapterWith(guard);

        adapter.beginAiBatchWindow(3L, 4);
        assertTrue(guard.hasBatchWindow(3L));
        adapter.endAiBatchWindow(3L);
        assertFalse(guard.hasBatchWindow(3L), "批次窗口应关闭");
    }

    @Test
    @DisplayName("批次扣减（P5）：从批次命名空间扣，不碰 tick 窗口")
    void consumesBatchBudgetFromBatchNamespace() {
        BudgetGuard guard = new BudgetGuard();
        AgentRuntimePortAdapter adapter = adapterWith(guard);

        adapter.beginAiBudgetWindow(4L, 9);
        adapter.beginAiBatchWindow(4L, 1);
        assertTrue(adapter.tryConsumeAiBatchBudget(4L), "批次额度应可扣");
        assertFalse(adapter.tryConsumeAiBatchBudget(4L), "批次额度用尽后不再扣");
        assertEquals(9, guard.remaining(4L), "tick 窗口的额度不得被批次扣减动过");
        adapter.endAiBatchWindow(4L);
        adapter.endAiBudgetWindow(4L);
    }

    @Test
    @DisplayName("批次扣减：批次窗口未开时 false（不会悄悄改扣 tick 窗口）")
    void batchConsumeFailsWithoutBatchWindow() {
        BudgetGuard guard = new BudgetGuard();
        AgentRuntimePortAdapter adapter = adapterWith(guard);
        adapter.beginAiBudgetWindow(5L, 3);

        assertFalse(adapter.tryConsumeAiBatchBudget(5L));
        assertEquals(3, guard.remaining(5L), "未开批次窗口时不得动 tick 额度");
        adapter.endAiBudgetWindow(5L);
    }

    @Test
    @DisplayName("预算闸缺失：窗口 no-op、已用 0、扣减 false（裁剪装配降级语义）")
    void degradesWhenGuardMissing() {
        AgentRuntimePortAdapter adapter = adapterWith(null);

        adapter.beginAiBudgetWindow(1L, 5);
        adapter.endAiBudgetWindow(1L);
        adapter.beginAiBatchWindow(1L, 5);
        adapter.endAiBatchWindow(1L);
        assertEquals(0, adapter.usedAiBudget(1L));
        assertFalse(adapter.tryConsumeAiBudget(1L));
        assertFalse(adapter.tryConsumeAiBatchBudget(1L), "预算闸缺失时批次扣减也返回 false");
    }

    /** Builds an adapter carrying only the budget guard; the other collaborators do not matter to this test, so a null provider is enough. */
    private static AgentRuntimePortAdapter adapterWith(BudgetGuard guard) {
        return new AgentRuntimePortAdapter(
                provider(null), provider(null), provider(null), provider(null), provider(guard), provider(null));
    }

    /** An ObjectProvider returning a fixed value; in production Spring supplies it. */
    private static <T> ObjectProvider<T> provider(T value) {
        @SuppressWarnings("unchecked")
        ObjectProvider<T> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(value);
        return provider;
    }
}
