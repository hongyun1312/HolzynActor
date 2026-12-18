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

import com.holzyn.actor.domain.agent.runtime.AgentRuntime;
import com.holzyn.actor.domain.agent.runtime.AgentTrigger;
import com.holzyn.actor.domain.agent.runtime.DecisionContext;
import com.holzyn.actor.shared.dto.agent.EngineDecisionCommand;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * Unit tests for AgentDecisionPortAdapter (P151).
 *
 * Three things are covered: the field mapping from the command to DecisionContext, including the fixed trigger and
 * reason, exceptions passing through unchanged, and the delegation and clearing of the thread-local batch marker. The
 * batch marker must be cleared in a finally block, otherwise the marker of one case pollutes later cases on the same
 * thread.
 */
class AgentDecisionPortAdapterTest {

    @AfterEach
    void clearBatchFlag() {
        AgentRuntime.clearBatchDispatch();
    }

    @Test
    @DisplayName("命令六字段逐一映射到 DecisionContext，trigger/reason 固定为世界引擎口径")
    void mapsCommandToDecisionContext() {
        AgentRuntime runtime = mock(AgentRuntime.class);
        AgentDecisionPortAdapter adapter = new AgentDecisionPortAdapter(runtime);

        adapter.triggerEngineTick(new EngineDecisionCommand(
                7L, 42L, "npc:9", 3600L, "【当前所见】测试情境", true));

        ArgumentCaptor<DecisionContext> ctx = ArgumentCaptor.forClass(DecisionContext.class);
        verify(runtime).trigger(eq(AgentTrigger.ENGINE_TICK), eq("npc:9"), ctx.capture());
        DecisionContext context = ctx.getValue();
        assertEquals(7L, context.projectId());
        assertEquals(42L, context.userId());
        assertEquals(3600L, context.gameSecond());
        assertEquals("【当前所见】测试情境", context.situation());
        assertTrue(context.retry());
        assertEquals(AgentDecisionPortAdapter.ENGINE_TICK_REASON, context.reason());
    }

    @Test
    @DisplayName("null 命令直接忽略，不触发决策")
    void ignoresNullCommand() {
        AgentRuntime runtime = mock(AgentRuntime.class);
        AgentDecisionPortAdapter adapter = new AgentDecisionPortAdapter(runtime);

        adapter.triggerEngineTick(null);

        verifyNoInteractions(runtime);
    }

    @Test
    @DisplayName("决策链异常原样透传（世界引擎的入队重试依赖它）")
    void propagatesRuntimeException() {
        AgentRuntime runtime = mock(AgentRuntime.class);
        doThrow(new IllegalStateException("AI 不可用"))
                .when(runtime).trigger(any(), any(), any());
        AgentDecisionPortAdapter adapter = new AgentDecisionPortAdapter(runtime);

        IllegalStateException thrown = assertThrows(IllegalStateException.class, () ->
                adapter.triggerEngineTick(new EngineDecisionCommand(
                        1L, null, "npc:1", 0L, "s", false)));
        assertEquals("AI 不可用", thrown.getMessage());
    }

    @Test
    @DisplayName("批次标记委托到运行时 thread-local，clear 后恢复")
    void delegatesBatchMarkers() {
        AgentRuntime runtime = mock(AgentRuntime.class);
        AgentDecisionPortAdapter adapter = new AgentDecisionPortAdapter(runtime);

        assertFalse(AgentRuntime.inBatchDispatch());
        adapter.markBatchDispatch();
        assertTrue(AgentRuntime.inBatchDispatch());
        adapter.clearBatchDispatch();
        assertFalse(AgentRuntime.inBatchDispatch());
        verify(runtime, org.mockito.Mockito.never()).trigger(any(), any(), any());
    }
}
