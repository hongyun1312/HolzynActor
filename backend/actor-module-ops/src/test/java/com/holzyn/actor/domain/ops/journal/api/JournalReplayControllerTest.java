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

package com.holzyn.actor.domain.ops.journal.api;

import com.holzyn.actor.domain.ops.journal.api.JournalReplayController;
import com.holzyn.actor.shared.error.R;
import com.holzyn.actor.shared.kernel.EventJournal;
import com.holzyn.actor.shared.kernel.JournalEntry;
import com.holzyn.actor.shared.kernel.JournalStats;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 账本回放端点（R4a-A3；施工图 §6.4）。
 *
 * <p><b>为什么要测一个「只是转发」的控制器</b>：它有三件容易写错、又不会在编译期暴露的事——
 * ① {@code toGameSecond} 缺省时必须翻译成「不限」而不是 0（0 会让回放永远返回空表，而且
 * 看起来像「账本是空的」）；② 回放是<b>逐行回调</b>，控制器必须把回调收集成列表再返回
 * （直接把 {@code null} 传下去就是空结果）；③ 响应必须走统一信封 {@code R}，
 * 否则前端拿到的是裸数组、与其它端点不一致。</p>
 *
 * <p>不起 Spring 上下文：这里没有路由/序列化语义要验，那部分由 {@code ApplicationContextSmokeTest}
 * 的 Web 启动兜住；为一个纯转发的控制器起分钟级上下文不划算。</p>
 */
class JournalReplayControllerTest {

    private static final long PROJECT_ID = 7L;

    private EventJournal journal;

    private JournalReplayController controller;

    @BeforeEach
    void setUp() {
        journal = mock(EventJournal.class);
        controller = new JournalReplayController(journal);
    }

    /** 一条账本行。 */
    private static JournalEntry entry(long gameSecond, String type) {
        return new JournalEntry(PROJECT_ID, gameSecond, EventJournal.SOURCE_DOMAIN, type,
                null, null, "{}", null, "D:" + type + ":" + gameSecond);
    }

    @Test
    @DisplayName("回放：把逐行回调收集成列表并包在 R 里返回")
    void replayCollectsCallbacks() {
        doAnswer(invocation -> {
            Consumer<JournalEntry> consumer = invocation.getArgument(4);
            consumer.accept(entry(100L, "ActivityChanged"));
            consumer.accept(entry(200L, "MemoryRecorded"));
            return null;
        }).when(journal).replay(anyLong(), anyLong(), anyLong(), anyInt(), org.mockito.ArgumentMatchers.any());

        R<List<JournalEntry>> response = controller.replay(PROJECT_ID, 0L, 300L, 10);

        assertEquals(200, response.getCode());
        assertNotNull(response.getData());
        assertEquals(2, response.getData().size());
        assertEquals(100L, response.getData().get(0).gameSecond());
        assertEquals("MemoryRecorded", response.getData().get(1).eventType());
    }

    @Test
    @DisplayName("不传 toGameSecond：翻译成「到最新一行」，不是 0")
    void missingUpperBoundMeansUnbounded() {
        controller.replay(PROJECT_ID, 0L, null, 10);

        ArgumentCaptor<Long> to = ArgumentCaptor.forClass(Long.class);
        verify(journal).replay(org.mockito.ArgumentMatchers.eq(PROJECT_ID),
                org.mockito.ArgumentMatchers.eq(0L), to.capture(),
                org.mockito.ArgumentMatchers.eq(10), org.mockito.ArgumentMatchers.any());
        assertEquals(Long.MAX_VALUE, to.getValue());
    }

    @Test
    @DisplayName("水位：直接透传契约记录（降级位与失败计数一并返回）")
    void statsPassesThrough() {
        when(journal.stats(PROJECT_ID)).thenReturn(new JournalStats(3L, 100L, 900L, true, 2L));

        R<JournalStats> response = controller.stats(PROJECT_ID);

        assertEquals(200, response.getCode());
        assertEquals(3L, response.getData().totalRows());
        assertEquals(100L, response.getData().minGameSecond().longValue());
        assertEquals(900L, response.getData().maxGameSecond().longValue());
        assertEquals(true, response.getData().degraded());
        assertEquals(2L, response.getData().failedAppends());
    }
}
