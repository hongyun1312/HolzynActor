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

package com.holzyn.actor.runtime.journal;

import com.holzyn.actor.shared.event.DomainEvent;
import com.holzyn.actor.shared.kernel.EventJournal;
import com.holzyn.actor.shared.kernel.JournalEntry;
import com.holzyn.actor.shared.port.project.WorldGatePort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.core.Ordered;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 域事件账本旁路（施工图 §6.3 的 {@code JournalSink}）。
 *
 * <p><b>四条必须钉住的语义</b>：</p>
 * <ol>
 *   <li><b>容器事件不落账</b>（D7）：启动期没有挂载世界，写进去的行回放时无法定位；</li>
 *   <li><b>世界未挂载不落账</b>（AC12 同口径）：否则会往目录库插一张只有世界库才有的表；</li>
 *   <li><b>关掉开关就真的什么都不做</b>：默认配置就是关着，不能每条事件都白算一遍再丢弃；</li>
 *   <li><b>写失败不抛给总线</b>：账本是观测事实，它坏了不该让世界推进失败。</li>
 * </ol>
 */
class JournalSinkAdapterTest {

    private static final long PROJECT_ID = 7L;

    private EventJournal journal;

    private JournalHealth health;

    @BeforeEach
    void setUp() {
        journal = mock(EventJournal.class);
        health = new JournalHealth();
    }

    /**
     * 构造被测旁路。
     *
     * @param mounted 世界闸门是否放行
     *
     * @param enabled 账本开关
     *
     * @return 旁路
     */
    private JournalSinkAdapter sink(boolean mounted, boolean enabled) {
        return new JournalSinkAdapter(journal, gate(mounted), health, enabled);
    }

    private JournalSinkAdapter sink(boolean mounted) {
        return sink(mounted, true);
    }

    /**
     * 世界闸门桩：放行时执行维护体。
     *
     * @param mounted 世界是否已挂载
     *
     * @return 端口桩
     */
    private static WorldGatePort gate(boolean mounted) {
        WorldGatePort port = mock(WorldGatePort.class);
        when(port.tryMaintenance(anyString(), any())).thenAnswer(invocation -> {
            if (!mounted) {
                return false;
            }
            ((Runnable) invocation.getArgument(1)).run();
            return true;
        });
        return port;
    }

    /** 一条普通域事件。 */
    private static DomainEvent event() {
        return new DomainEvent.ActivityChanged(PROJECT_ID, 3600L, "npc:12", "打水", "休息");
    }

    @Test
    @DisplayName("排序：账本是事实的第一读者，必须排在其他订阅方之前")
    void sinkOrderIsHighestPrecedence() {
        assertEquals(Ordered.HIGHEST_PRECEDENCE, sink(true).getOrder());
    }

    @Test
    @DisplayName("容器事件不落账（D7：启动期没有可写的世界库）")
    void containerEventsAreNotJournaled() {
        JournalSinkAdapter sink = sink(true);
        DomainEvent loaded = new DomainEvent.PluginLoaded("actor-module-world", "1.1.4");

        assertFalse(sink.supports(loaded));
        sink.onEvent(loaded);

        verify(journal, never()).append(any());
    }

    @Test
    @DisplayName("开关关闭：supports 直接 false，onEvent 也一次都不落账（默认配置就是关）")
    void disabledSinkDoesNothing() {
        JournalSinkAdapter sink = sink(true, false);

        assertFalse(sink.supports(event()));
        sink.onEvent(event());

        verify(journal, never()).append(any());
    }

    @Test
    @DisplayName("世界事件：折成 DOMAIN 行（去重键 D: 前缀、类型、秒级时刻、载荷为分量 JSON）")
    void worldEventBecomesDomainRow() {
        sink(true).onEvent(event());

        ArgumentCaptor<JournalEntry> captor = ArgumentCaptor.forClass(JournalEntry.class);
        verify(journal).append(captor.capture());
        JournalEntry entry = captor.getValue();
        assertEquals(EventJournal.SOURCE_DOMAIN, entry.source());
        assertEquals("ActivityChanged", entry.eventType());
        assertEquals(PROJECT_ID, entry.projectId());
        assertEquals(3600L, entry.gameSecond());
        assertNull(entry.aggregateRef(), "域事件没有通用聚合，留空而不是猜");
        assertTrue(entry.dedupeKey().startsWith("D:ActivityChanged:7:3600:-:"),
                "去重键格式见施工图 §6.1：" + entry.dedupeKey());
        assertEquals(16, entry.dedupeKey().substring(entry.dedupeKey().lastIndexOf(':') + 1).length(),
                "载荷哈希固定 16 个十六进制字符");
        assertTrue(entry.payloadJson().contains("\"characterRef\":\"npc:12\""),
                "载荷必须是可读的扁平 JSON：" + entry.payloadJson());
    }

    @Test
    @DisplayName("同一事件重放两次：去重键完全相同（幂等重发不会多一行）")
    void dedupeKeyIsDeterministic() {
        JournalSinkAdapter sink = sink(true);

        sink.onEvent(event());
        sink.onEvent(event());

        ArgumentCaptor<JournalEntry> captor = ArgumentCaptor.forClass(JournalEntry.class);
        verify(journal, times(2)).append(captor.capture());
        assertEquals(captor.getAllValues().get(0).dedupeKey(), captor.getAllValues().get(1).dedupeKey());
        assertEquals(captor.getAllValues().get(0).payloadJson(), captor.getAllValues().get(1).payloadJson());
    }

    @Test
    @DisplayName("AC12：世界未挂载时一行都不落（不往目录库写只有世界库才有的表）")
    void notMountedMeansNoJournalRow() {
        sink(false).onEvent(event());

        verify(journal, never()).append(any());
    }

    @Test
    @DisplayName("写入失败：异常不外泄，健康位转 DEGRADED（端点看得见）")
    void appendFailureDegradesButDoesNotThrow() {
        doThrow(new IllegalStateException("journal down")).when(journal).append(any());
        JournalSinkAdapter sink = sink(true);

        assertDoesNotThrow(() -> sink.onEvent(event()));

        assertTrue(health.degraded());
        assertEquals(JournalHealth.DEGRADED, health.status());
        assertEquals(1L, health.failures());
    }

    @Test
    @DisplayName("null 事件被忽略（supports 短路），不写库也不降级")
    void nullEventIsIgnored() {
        JournalSinkAdapter sink = sink(true);

        assertFalse(sink.supports(null));
        assertDoesNotThrow(() -> sink.onEvent(null));

        verify(journal, never()).append(any());
        assertFalse(health.degraded(), "空事件不是故障");
    }
}
