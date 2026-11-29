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

package com.holzyn.actor.app.plugin.memory;

import com.holzyn.actor.app.wiring.LegacyMemoryPortAdapter;
import com.holzyn.actor.domain.memory.service.AgentMemoryService;
import com.holzyn.actor.domain.memory.entity.ActorMemory;
import com.holzyn.actor.shared.dto.ConsolidateCommand;
import com.holzyn.actor.shared.dto.MemoryHit;
import com.holzyn.actor.shared.dto.MemoryQuery;
import com.holzyn.actor.shared.dto.MemoryWrite;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 遗留记忆桥接的单元测试（B2 的默认实现）。
 *
 * <p>这个适配器的全部价值是「<b>1:1 转接</b>」，所以测试也只断言这一条：
 * 契约的每个方法都必须落到遗留服务<b>对应的那个</b>方法上，参数不许变、不许吞、不许加工。
 * 一旦有人在这里"顺手优化"（加去重、改重要度、拼前缀），
 * 「切换实现前后行为一致」的验收就失去意义。</p>
 */
class LegacyMemoryPortAdapterTest {

    private AgentMemoryService agentMemoryService;
    private LegacyMemoryPortAdapter adapter;

    @BeforeEach
    void setUp() {
        agentMemoryService = mock(AgentMemoryService.class);
        adapter = new LegacyMemoryPortAdapter(agentMemoryService);
    }

    @Test
    void 有角色引用时落到recordObservation() {
        adapter.recordObservation(new MemoryWrite(100L, "npc:7", "在集市上被人推了一把", 3, "event"));

        verify(agentMemoryService).recordObservation(100L, "npc:7", "在集市上被人推了一把", 3);
        verify(agentMemoryService, never()).recordProjectMemory(any(), any(), any());
    }

    @Test
    void 无角色引用时落到recordProjectMemory() {
        adapter.recordObservation(new MemoryWrite(100L, null, "王城陷落了", 5, "event"));

        verify(agentMemoryService).recordProjectMemory(100L, "王城陷落了", 5);
        verify(agentMemoryService, never()).recordObservation(any(), any(), any(), any());
    }

    @Test
    void 空串角色引用同样视为项目级() {
        adapter.recordObservation(new MemoryWrite(100L, "   ", "王城陷落了", 5, null));

        verify(agentMemoryService).recordProjectMemory(100L, "王城陷落了", 5);
    }

    @Test
    void 检索把实体映射为契约DTO且保持提供方顺序() {
        ActorMemory first = memory(1L, "甲", 4, "episodic");
        ActorMemory second = memory(2L, "乙", 2, "semantic");
        when(agentMemoryService.retrieve(100L, "npc:7", "集市", 5)).thenReturn(List.of(first, second));

        List<MemoryHit> hits = adapter.retrieve(new MemoryQuery(100L, "npc:7", "集市", 5));

        assertEquals(2, hits.size());
        assertEquals(1L, hits.get(0).memoryId());
        assertEquals("甲", hits.get(0).content());
        assertEquals(4, hits.get(0).importance());
        assertEquals("episodic", hits.get(0).type());
        assertEquals(0d, hits.get(0).score(), "遗留实现的排序在 service 内部完成，端口层不伪造分数");
        assertEquals(2L, hits.get(1).memoryId());
    }

    @Test
    void 检索无命中返回空列表而不是null() {
        when(agentMemoryService.retrieve(100L, "npc:7", null, 5)).thenReturn(List.of());

        List<MemoryHit> hits = adapter.retrieve(new MemoryQuery(100L, "npc:7", null, 5));

        assertTrue(hits.isEmpty());
    }

    @Test
    void 巩固落到consolidateByConversation() {
        adapter.consolidate(new ConsolidateCommand(9L, 3L, true));

        verify(agentMemoryService).consolidateByConversation(9L, 3L, true);
    }

    @Test
    void 空入参不触发任何调用() {
        adapter.recordObservation(null);
        adapter.retrieve(null);
        adapter.consolidate(null);

        verify(agentMemoryService, never()).recordObservation(any(), any(), any(), any());
        verify(agentMemoryService, never()).recordProjectMemory(any(), any(), any());
        verify(agentMemoryService, never()).retrieve(any(), any(), any(), eq(0));
        verify(agentMemoryService, never()).consolidateByConversation(any(), any(), eq(false));
    }

    private static ActorMemory memory(long id, String content, int importance, String type) {
        ActorMemory memory = new ActorMemory();
        memory.setId(id);
        memory.setContent(content);
        memory.setImportance(importance);
        memory.setType(type);
        return memory;
    }
}
