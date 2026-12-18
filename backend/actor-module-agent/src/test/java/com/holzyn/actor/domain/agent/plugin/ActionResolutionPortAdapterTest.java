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

import com.holzyn.actor.shared.dto.agent.ActionResolved;
import com.holzyn.actor.shared.dto.memory.MemoryWrite;
import com.holzyn.actor.shared.port.memory.MemoryPort;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 结论回送（P4）：只有「没成」才写记忆，且写成一句人话。
 *
 * <p>判据的边界值很重要：每个低重要度放行都会产出 {@code partial}，如果它也写记忆，
 * 一天能灌满一个角色的经历层；而 {@code fail} 与「partial 但一条效果都没落」是真正
 * 「什么也没发生」的两类，这两类今天一条记忆都没有。</p>
 */
class ActionResolutionPortAdapterTest {

    private final MemoryPort memory = mock(MemoryPort.class);

    @Test
    @DisplayName("FAIL：写一条 observation（重要度 3、来源 adjudication），正文带「想做…」")
    void failureIsRemembered() {
        new ActionResolutionPortAdapter(provider(memory)).onActionResolved(resolved("fail", "ROUTE_BLOCKED", 0));

        ArgumentCaptor<MemoryWrite> captor = ArgumentCaptor.forClass(MemoryWrite.class);
        verify(memory).recordObservation(captor.capture());
        MemoryWrite write = captor.getValue();
        assertEquals(1L, write.projectId());
        assertEquals("npc:10", write.characterRef());
        assertEquals(3, write.importance());
        assertEquals("adjudication", write.source());
        assertTrue(write.content().contains("去米行买两袋面粉"));
        assertTrue(write.content().contains("路被封住了"));
    }

    @Test
    @DisplayName("SUCCESS：不写（成功路径由行动本体沉淀，重复写只会挤占检索预算）")
    void successIsNotRemembered() {
        new ActionResolutionPortAdapter(provider(memory)).onActionResolved(resolved("success", "OK", 1));
        verify(memory, never()).recordObservation(any());
    }

    @Test
    @DisplayName("PARTIAL 且有效果落地：不写")
    void partialWithEffectsIsNotRemembered() {
        new ActionResolutionPortAdapter(provider(memory)).onActionResolved(resolved("partial", "EFFECTS_PARTIAL", 1));
        verify(memory, never()).recordObservation(any());
    }

    @Test
    @DisplayName("PARTIAL 且一条效果都没落：写（等于什么都没发生）")
    void partialWithoutEffectsIsRemembered() {
        new ActionResolutionPortAdapter(provider(memory)).onActionResolved(resolved("partial", "EFFECTS_SKIPPED", 0));
        verify(memory).recordObservation(any());
    }

    @Test
    @DisplayName("记忆端口缺席：静默跳过，不抛异常（世界侧已吞异常，这里也不能炸）")
    void missingMemoryIsSafe() {
        ActionResolutionPortAdapter adapter = new ActionResolutionPortAdapter(provider(null));
        adapter.onActionResolved(resolved("fail", "ROUTE_BLOCKED", 0));
        adapter.onActionResolved(null);
    }

    @Test
    @DisplayName("正文拼接：有动作 + 有结果 / 只有动作 / 只有结果 / 都没有")
    void contentShape() {
        assertEquals("想做「吃饭」：馒头没了", ActionResolutionPortAdapter.contentOf(
                new ActionResolved(1L, 7L, 10L, "npc:10", "REST", "吃饭", "", "fail", "NO_FOOD",
                        "馒头没了", 0, 0, null, 0L, "rule")));
        assertEquals("想做「吃饭」，没能做成", ActionResolutionPortAdapter.contentOf(
                new ActionResolved(1L, 7L, 10L, "npc:10", "REST", "吃饭", "", "fail", "X", "", 0, 0, null, 0L, "rule")));
        assertEquals("馒头没了", ActionResolutionPortAdapter.contentOf(
                new ActionResolved(1L, 7L, 10L, "npc:10", "REST", "", "", "fail", "X", "馒头没了", 0, 0, null, 0L, "rule")));
        assertEquals("", ActionResolutionPortAdapter.contentOf(
                new ActionResolved(1L, 7L, 10L, "npc:10", "OTHER", "", "", "fail", "X", "", 0, 0, null, 0L, "rule")));
    }

    @Test
    @DisplayName("值得记住的判据：fail 恒真；success 恒假；partial 看有没有效果落地")
    void worthRememberingRule() {
        assertTrue(ActionResolutionPortAdapter.worthRemembering(resolved("fail", "X", 0)));
        assertFalse(ActionResolutionPortAdapter.worthRemembering(resolved("success", "OK", 0)));
        assertFalse(ActionResolutionPortAdapter.worthRemembering(resolved("partial", "EFFECTS_PARTIAL", 2)));
        assertTrue(ActionResolutionPortAdapter.worthRemembering(resolved("partial", "EFFECTS_SKIPPED", 0)));
    }

    // ==================== 夹具 ====================

    private static ActionResolved resolved(String verdict, String reasonCode, int appliedEffects) {
        return new ActionResolved(1L, 7L, 10L, "npc:10", "TRADE", "去米行买两袋面粉", "码头",
                verdict, reasonCode, "路被封住了", appliedEffects, 0, 300L, 1000L, "rule:R-TRAVEL-01");
    }

    @SuppressWarnings("unchecked")
    private static <T> ObjectProvider<T> provider(T value) {
        ObjectProvider<T> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(value);
        return provider;
    }
}
