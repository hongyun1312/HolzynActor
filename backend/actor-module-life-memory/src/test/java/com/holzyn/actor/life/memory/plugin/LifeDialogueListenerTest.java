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

package com.holzyn.actor.life.memory.plugin;

import com.holzyn.actor.life.memory.service.LifeMemoryWriter;
import com.holzyn.actor.shared.dto.WorldEventView;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * 对话事件订阅：只接 dialog、按参与者逐个写、失败不外抛。
 */
class LifeDialogueListenerTest {

    private final LifeMemoryWriter writer = mock(LifeMemoryWriter.class);

    private final LifeDialogueListener listener = new LifeDialogueListener(writer);

    private WorldEventView event(String kind, String content, List<String> refs) {
        return new WorldEventView(1L, 7L, kind, "dialog", "private", "对话 · 祠堂", content, null,
                refs, 3L, "祠堂", 2, 0L, "dialog:1", null, null, null, null, null, 0, null);
    }

    @Test
    @DisplayName("dialog 事件按每个参与者写一份，玩家角色由写入侧自行跳过")
    void writesPerParticipant() {
        listener.onEvent(event("dialog", "玩家：你好\n沈砚秋：好。", List.of("npc:1", "npc:21")));
        verify(writer).recordDialogue(eq(7L), eq("npc:1"), eq("玩家：你好\n沈砚秋：好。"), eq("祠堂"), eq(2));
        verify(writer).recordDialogue(eq(7L), eq("npc:21"), anyString(), anyString(), anyInt());
    }

    @Test
    @DisplayName("非 dialog 事件不碰：旧通道已经写过")
    void ignoresOtherKinds() {
        listener.onEvent(event("world", "老井夜鸣三声", List.of("npc:1")));
        verify(writer, never()).recordDialogue(anyLong(), anyString(), anyString(), any(), anyInt());
    }

    @Test
    @DisplayName("空正文/空参与者不写")
    void ignoresEmpty() {
        listener.onEvent(event("dialog", " ", List.of("npc:1")));
        listener.onEvent(event("dialog", "玩家：你好", List.of()));
        verify(writer, never()).recordDialogue(anyLong(), anyString(), anyString(), any(), anyInt());
    }

    @Test
    @DisplayName("写入失败只记日志，不打断事件广播")
    void swallowsWriteFailure() {
        doThrow(new IllegalStateException("db down"))
                .when(writer).recordDialogue(anyLong(), anyString(), anyString(), any(), anyInt());
        listener.onEvent(event("dialog", "玩家：你好\n沈砚秋：好。", List.of("npc:1", "npc:21")));
        verify(writer, times(2)).recordDialogue(anyLong(), anyString(), anyString(), any(), anyInt());
    }
}
