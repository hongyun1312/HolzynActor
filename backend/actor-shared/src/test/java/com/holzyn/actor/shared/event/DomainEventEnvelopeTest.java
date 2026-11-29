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

package com.holzyn.actor.shared.event;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 信封方法的遮蔽守卫（R4a-A4 实测事故的回归用例）。
 *
 * <p><b>事故</b>：{@code MemoryRecorded} 原来有个分量叫 {@code type}（记忆类型）。record 分量的
 * 访问器优先级高于接口 {@code default} 方法，于是 {@code event.type()} 返回的是
 * {@code "episodic"} 而不是 {@code "MemoryRecorded"}——总线计数、账本行的事件类型、去重键
 * 全部被写成记忆类型。编译不报错、单测只要不跨模块合流也发现不了，只有「三个事件各落一行」
 * 这种端到端断言会把它照出来。</p>
 *
 * <p><b>为什么用反射而不是逐个 new</b>：13 个 record 的分量各不相同，逐个构造既啰嗦又漏得掉
 * 新加的 record；反射扫的是 {@code permits} 全集，新增事件自动纳入。</p>
 */
class DomainEventEnvelopeTest {

    /** 信封方法：任何 record 分量都不许用这些名字（否则遮蔽 default 实现）。 */
    private static final List<String> ENVELOPE_METHODS = List.of("type");

    @Test
    @DisplayName("15 个事件 record 的分量不遮蔽信封方法（type()/projectId()/gameSecond()）")
    void noRecordComponentShadowsEnvelopeMethod() {
        Class<?>[] permitted = DomainEvent.class.getPermittedSubclasses();
        assertEquals(15, permitted.length, "事件全集必须恰好 15 个 record（sealed permits）");

        List<String> problems = new ArrayList<>();
        for (Class<?> event : permitted) {
            for (RecordComponent component : event.getRecordComponents()) {
                if (ENVELOPE_METHODS.contains(component.getName())) {
                    problems.add(event.getSimpleName() + "." + component.getName());
                }
            }
        }
        assertTrue(problems.isEmpty(),
                "以下 record 分量遮蔽了 DomainEvent 的信封方法（会把事件名写成业务值）：" + problems);
    }

    @Test
    @DisplayName("type() 恒为 record 简单名（含带 memoryType 分量的 MemoryRecorded）")
    void typeIsAlwaysRecordSimpleName() {
        DomainEvent.MemoryRecorded memory =
                new DomainEvent.MemoryRecorded(1L, 240L, "npc:1", 9L, 4, "episodic");
        assertEquals("MemoryRecorded", memory.type(), "信封方法必须返回事件名，不是记忆类型");
        assertEquals("episodic", memory.memoryType(), "记忆类型有独立访问器");
        assertNotEquals(memory.memoryType(), memory.type());

        assertEquals("ActivityChanged", new DomainEvent.ActivityChanged(1L, 60L, "npc:1", "walk", null).type());
        assertEquals("PluginLoaded", new DomainEvent.PluginLoaded("world", "1.0").type());
    }
}
