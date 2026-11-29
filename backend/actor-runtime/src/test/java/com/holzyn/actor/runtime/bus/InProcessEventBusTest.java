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

package com.holzyn.actor.runtime.bus;

import com.holzyn.actor.shared.event.DomainEvent;
import com.holzyn.actor.shared.kernel.DomainEventListener;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 进程内事件总线的投递语义（R4a；施工图 §4.3）。
 *
 * <p><b>为什么这几条必须有用例</b>：总线的三条承诺——「订阅方都收到」「一个坏了不影响别的」
 * 「没人订阅也不炸」——全是<b>负向</b>承诺，正常路径看不出来。真实世界里它们的失效方式分别是：
 * 事件静默丢失（世界看起来没反应）、一个观测旁路把 tick 拖挂（世界推进报错）、
 * 空实现导致启动失败（部署即炸）。这三条都能在一个纯单元测试里证明。</p>
 *
 * <p><b>为什么用 {@link DefaultListableBeanFactory} 而不是 Mockito</b>：{@code ObjectProvider}
 * 的行为（有序流、空集合、后注册可见）正是被测对象的一部分，mock 掉就等于把要验证的东西替换成
 * 假答案。用真实 BeanFactory 注册真实订阅方，得到的是生产同款语义。</p>
 */
class InProcessEventBusTest {

    private static final DomainEvent EVENT = new DomainEvent.ActivityChanged(7L, 3600L, "npc:1", "劳作", "休息");

    private static final class RecordingListener implements DomainEventListener {

        private final String name;

        private final List<DomainEvent> received = new CopyOnWriteArrayList<>();

        private boolean accepts = true;

        private boolean explode;

        private RecordingListener(String name) {
            this.name = name;
        }

        @Override
        public boolean supports(DomainEvent event) {
            return accepts;
        }

        @Override
        public void onEvent(DomainEvent event) {
            if (explode) {
                throw new IllegalStateException(name + " 故意失败");
            }
            received.add(event);
        }
    }

    private static InProcessEventBus bus(ObjectProvider<DomainEventListener> provider, EventCounters counters) {
        return new InProcessEventBus(provider, counters);
    }

    @Test
    @DisplayName("发布后所有订阅方都收到，且发布/投递计数准确")
    void everyListenerReceivesTheEvent() {
        DefaultListableBeanFactory factory = new DefaultListableBeanFactory();
        RecordingListener first = new RecordingListener("a");
        RecordingListener second = new RecordingListener("b");
        factory.registerSingleton("a", first);
        factory.registerSingleton("b", second);
        EventCounters counters = new EventCounters();

        bus(factory.getBeanProvider(DomainEventListener.class), counters).publish(EVENT);

        assertEquals(List.of(EVENT), first.received);
        assertEquals(List.of(EVENT), second.received);
        assertEquals(1L, counters.published());
        assertEquals(2L, counters.delivered());
        assertEquals(0L, counters.failed());
        assertEquals(1L, counters.publishedByType().get("ActivityChanged"));
    }

    @Test
    @DisplayName("supports 返回 false 的订阅方不接收（也不计入投递）")
    void unsupportedListenersAreSkipped() {
        DefaultListableBeanFactory factory = new DefaultListableBeanFactory();
        RecordingListener yes = new RecordingListener("yes");
        RecordingListener no = new RecordingListener("no");
        no.accepts = false;
        factory.registerSingleton("yes", yes);
        factory.registerSingleton("no", no);
        EventCounters counters = new EventCounters();

        bus(factory.getBeanProvider(DomainEventListener.class), counters).publish(EVENT);

        assertEquals(1, yes.received.size());
        assertTrue(no.received.isEmpty());
        assertEquals(1L, counters.delivered());
    }

    @Test
    @DisplayName("一个订阅方抛异常被隔离：其它订阅方照常收到，失败被计数，发布方不感知")
    void failuresAreIsolatedPerListener() {
        DefaultListableBeanFactory factory = new DefaultListableBeanFactory();
        RecordingListener broken = new RecordingListener("broken");
        broken.explode = true;
        RecordingListener healthy = new RecordingListener("healthy");
        factory.registerSingleton("broken", broken);
        factory.registerSingleton("healthy", healthy);
        EventCounters counters = new EventCounters();

        assertDoesNotThrow(() ->
                bus(factory.getBeanProvider(DomainEventListener.class), counters).publish(EVENT));

        assertEquals(1, healthy.received.size(), "坏订阅方不得影响好订阅方");
        assertEquals(1L, counters.failed());
        assertEquals(1L, counters.delivered());
    }

    @Test
    @DisplayName("没有订阅方时发布是空操作，不抛异常（容器事件在 A1 就是这种状态）")
    void publishingWithoutListenersIsQuiet() {
        DefaultListableBeanFactory factory = new DefaultListableBeanFactory();
        EventCounters counters = new EventCounters();
        InProcessEventBus bus = bus(factory.getBeanProvider(DomainEventListener.class), counters);

        assertEquals(0, bus.listenerCount());
        assertDoesNotThrow(() -> bus.publish(EVENT));
        assertEquals(1L, counters.published());
        assertEquals(0L, counters.delivered());
    }

    @Test
    @DisplayName("发布 null 事件直接拒绝（说明调用方逻辑有洞，不能静默吞掉）")
    void nullEventIsRejected() {
        DefaultListableBeanFactory factory = new DefaultListableBeanFactory();
        InProcessEventBus bus = bus(factory.getBeanProvider(DomainEventListener.class), new EventCounters());
        assertThrows(NullPointerException.class, () -> bus.publish(null));
    }
}
