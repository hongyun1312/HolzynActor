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

import com.holzyn.actor.runtime.bus.EventCounters;
import com.holzyn.actor.runtime.bus.InProcessEventBus;
import com.holzyn.actor.shared.event.DomainEvent;
import com.holzyn.actor.shared.kernel.DomainEventListener;
import com.holzyn.actor.shared.kernel.EventJournal;
import com.holzyn.actor.shared.kernel.JournalEntry;
import com.holzyn.actor.shared.port.project.WorldGatePort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;

import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * A4 的合流验收：三个真实发布点的事件，经总线 + 账本旁路后「各落一行 {@code source=DOMAIN}」。
 *
 * <p><b>为什么这条用例放在 runtime 而不是各发布方</b>：发布方（npc / memory / agent）只负责
 * 「发一个事件」，它们看不到账本；「发出去的东西会不会变成一行」是总线 + 旁路的责任。
 * 两个半边各自有单测，中间那条缝合线只有在这里能一次走通——包括「一行对应一个事件」这条
 * 最容易被重复投递/重复记账破坏的性质。</p>
 */
class DomainEventJournalEndToEndTest {

    private static final long PROJECT_ID = 7L;

    private EventJournal journal;

    private InProcessEventBus bus;

    private EventCounters counters;

    @BeforeEach
    void setUp() {
        journal = mock(EventJournal.class);
        WorldGatePort gate = mock(WorldGatePort.class);
        // 世界已挂载：维护体立刻执行（真实实现里这是在 session 上跑的那一段）
        when(gate.tryMaintenance(anyString(), any(Runnable.class))).thenAnswer(inv -> {
            inv.getArgument(1, Runnable.class).run();
            return true;
        });
        JournalSinkAdapter sink = new JournalSinkAdapter(journal, gate, new JournalHealth(), true);
        counters = new EventCounters();
        ObjectProvider<DomainEventListener> provider = mock(ObjectProvider.class);
        // 每次问都返回新流：总线每次发布都会 orderedStream().toList()，复用一个流会二次消费
        when(provider.orderedStream()).thenAnswer(inv -> Stream.of(sink));
        bus = new InProcessEventBus(provider, counters);
    }

    @Test
    @DisplayName("三个事件各落一行 DOMAIN：类型/来源/去重键一一对应，顺序与发布顺序一致")
    void threePublishersEachLandOneDomainRow() {
        DomainEvent.ActivityChanged activity =
                new DomainEvent.ActivityChanged(PROJECT_ID, 3600L, "npc:12", "walk", "idle");
        DomainEvent.MemoryRecorded memory =
                new DomainEvent.MemoryRecorded(PROJECT_ID, 3600L, "npc:12", 42L, 4, "episodic");
        DomainEvent.DecisionMissing missing =
                new DomainEvent.DecisionMissing(PROJECT_ID, 3600L, null, "event", "gate-blocked");

        bus.publish(activity);
        bus.publish(memory);
        bus.publish(missing);

        ArgumentCaptor<JournalEntry> captor = ArgumentCaptor.forClass(JournalEntry.class);
        verify(journal, times(3)).append(captor.capture());
        List<JournalEntry> rows = captor.getAllValues();

        assertEquals(List.of("ActivityChanged", "MemoryRecorded", "DecisionMissing"),
                rows.stream().map(JournalEntry::eventType).toList(),
                "一事件一行，且顺序与发布顺序一致（同步投递 + 顺序执行）");
        for (JournalEntry row : rows) {
            assertEquals(EventJournal.SOURCE_DOMAIN, row.source(), "旁路来源固定是 DOMAIN");
            assertEquals(PROJECT_ID, row.projectId());
            assertEquals(3600L, row.gameSecond(), "世界时刻取自事件信封，不重新读时钟");
            assertTrue(row.payloadJson().startsWith("{") && row.payloadJson().endsWith("}"),
                    "载荷必须是完整 JSON：" + row.payloadJson());
            assertTrue(row.dedupeKey().startsWith("D:" + row.eventType() + ":"),
                    "去重键必须以 D:<类型>: 开头：" + row.dedupeKey());
        }
        assertEquals(3, rows.stream().map(JournalEntry::dedupeKey).distinct().count(),
                "三个事件的去重键必须互不相同（否则第二、三条会被库当成重复吞掉）");
    }

    @Test
    @DisplayName("投递计数与实际落账行数一致（三个发布 = 三次投递 = 三行）")
    void countersMatchJournalRows() {
        bus.publish(new DomainEvent.ActivityChanged(PROJECT_ID, 3600L, "npc:12", "walk", "idle"));
        bus.publish(new DomainEvent.MemoryRecorded(PROJECT_ID, 3600L, "npc:12", 42L, 4, "episodic"));
        bus.publish(new DomainEvent.DecisionMissing(PROJECT_ID, 3600L, null, "event", "gate-blocked"));

        assertEquals(3L, counters.published());
        assertEquals(3L, counters.delivered());
        assertEquals(0L, counters.failed());
        verify(journal, times(3)).append(any(JournalEntry.class));
    }
}
