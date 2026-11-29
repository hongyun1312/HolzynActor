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

import com.holzyn.actor.domain.agent.perception.PerceptionService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link PerceptionTextPortAdapter}（P152）单元测试。
 *
 * <p>适配器只做直委托：参数原样传给 {@code buildPerceptionText}，返回值与异常都不加工。
 * 这里特意断言 null 透传——世界引擎自己决定兜底文案，适配器提前造一段文本会让
 * 「感知为空」这一事实消失。</p>
 */
class PerceptionTextPortAdapterTest {

    @Test
    @DisplayName("参数原样委托，返回值透传")
    void delegatesToPerceptionService() {
        PerceptionService service = mock(PerceptionService.class);
        when(service.buildPerceptionText(3L, "npc:5", 7200L)).thenReturn("【当前所见】酒馆");
        PerceptionTextPortAdapter adapter = new PerceptionTextPortAdapter(service);

        assertEquals("【当前所见】酒馆", adapter.perceptionText(3L, "npc:5", 7200L));
        verify(service).buildPerceptionText(3L, "npc:5", 7200L);
    }

    @Test
    @DisplayName("gameSecond 为 null 时原样传 null（读世界时钟语义）")
    void passesNullGameSecond() {
        PerceptionService service = mock(PerceptionService.class);
        PerceptionTextPortAdapter adapter = new PerceptionTextPortAdapter(service);

        assertNull(adapter.perceptionText(3L, "npc:5", null));
        verify(service).buildPerceptionText(3L, "npc:5", null);
    }

    @Test
    @DisplayName("感知异常原样透传（由世界引擎统一入队重试/缺失留痕）")
    void propagatesException() {
        PerceptionService service = mock(PerceptionService.class);
        when(service.buildPerceptionText(1L, "npc:1", 0L))
                .thenThrow(new IllegalStateException("感知失败"));
        PerceptionTextPortAdapter adapter = new PerceptionTextPortAdapter(service);

        IllegalStateException thrown = assertThrows(IllegalStateException.class,
                () -> adapter.perceptionText(1L, "npc:1", 0L));
        assertEquals("感知失败", thrown.getMessage());
    }
}
