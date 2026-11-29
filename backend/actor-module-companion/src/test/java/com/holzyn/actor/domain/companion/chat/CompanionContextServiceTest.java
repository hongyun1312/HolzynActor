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

package com.holzyn.actor.domain.companion.chat;

import com.holzyn.actor.domain.companion.ai.CompanionAiClient;
import com.holzyn.actor.domain.companion.entity.CompanionMessage;
import com.holzyn.actor.domain.companion.entity.CompanionMemory;
import com.holzyn.actor.domain.companion.entity.CompanionProfile;
import com.holzyn.actor.domain.companion.entity.CompanionThread;
import com.holzyn.actor.domain.companion.persona.CompanionMemoryService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 上下文压缩的判定与执行：只看实测水位，压掉的只是"尾部之前"的那一段。
 *
 * <p>这些断言守的是两件容易悄悄坏掉的事：水位没有按实测 token 算（压缩永远不触发或每轮都触发），
 * 以及压缩顺带写记忆没做（摘要之外的长期记忆就断了）。</p>
 */
class CompanionContextServiceTest {

    private static final long COMPANION_ID = 9L;
    private static final long THREAD_ID = 33L;
    private static final long NOW = 1_700_000_000_000L;
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    private CompanionMessageService messages;
    private CompanionMemoryService memories;
    private CompanionAiClient ai;
    private CompanionContextService service;
    private CompanionProfile profile;

    @BeforeEach
    void setUp() {
        messages = mock(CompanionMessageService.class);
        memories = mock(CompanionMemoryService.class);
        ai = mock(CompanionAiClient.class);
        CompanionContextSettings settings = new CompanionContextSettings(8000, 0.4, 4, 8, 3);
        service = new CompanionContextService(messages, memories, ai, settings);

        profile = new CompanionProfile();
        profile.setId(COMPANION_ID);
        profile.setName("小鲸");
        profile.setCallSign("主人");
        profile.setTimezone("Asia/Shanghai");
    }

    @Test
    @DisplayName("水位判定：超过四成 → 压；隔了 9 小时 → 压；刚聊完 → 不压")
    void thresholdRules() {
        CompanionThread high = thread(5000);
        assertTrue(service.shouldCompact(high, NOW, ZONE), "5000/8000 已过四成水位（3200）");

        CompanionThread low = thread(2000);
        low.setLastPromptTokensAt(localOf(NOW - 9 * 3_600_000L));
        assertTrue(service.shouldCompact(low, NOW, ZONE), "隔了 9 小时应先压一次");

        CompanionThread fresh = thread(2000);
        fresh.setLastPromptTokensAt(localOf(NOW - 60_000L));
        assertFalse(service.shouldCompact(fresh, NOW, ZONE));
    }

    @Test
    @DisplayName("压缩旧账、保留尾巴：只压到倒数第 keepTail 条，摘要与覆盖水位一起落库")
    void compactsOnlyOldSpan() {
        CompanionThread thread = thread(5000);
        List<CompanionMessage> all = new ArrayList<>();
        for (int i = 1; i <= 12; i++) {
            all.add(message(i, i % 2 == 1 ? CompanionMessage.ROLE_USER : CompanionMessage.ROLE_COMPANION, "第" + i + "句"));
        }
        when(messages.threadMessages(THREAD_ID)).thenReturn(all);
        when(ai.complete(any(), eq("companion_compress"), anyString(), anyString())).thenReturn("提要内容");

        Optional<CompanionContextService.Compaction> result = service.compactIfNeeded(profile, thread, NOW);

        assertTrue(result.isPresent());
        // 12 条、保留尾部 4 条 → 压掉 1..8，水位落在第 8 条
        assertEquals(8L, result.get().uptoMessageId());
        assertEquals(8, result.get().compactedMessages());
        verify(messages).saveSummary(eq(THREAD_ID), eq("提要内容"), eq(8L), any());
        verify(memories).remember(eq(COMPANION_ID), eq(CompanionMemory.KIND_TOPIC), anyString(), eq(3), eq("compact"));
        verify(memories).learnFromUserMessage(eq(COMPANION_ID), eq("第1句"));
    }

    @Test
    @DisplayName("不够压：尾巴已经占满，或剩余含摘要覆盖的部分太少时不动模型")
    void skipsWhenNothingToCompact() {
        CompanionThread thread = thread(5000);
        List<CompanionMessage> all = new ArrayList<>();
        for (int i = 1; i <= 6; i++) {
            all.add(message(i, CompanionMessage.ROLE_USER, "第" + i + "句"));
        }
        when(messages.threadMessages(THREAD_ID)).thenReturn(all);

        assertTrue(service.compactIfNeeded(profile, thread, NOW).isEmpty());
        verify(ai, never()).complete(any(), anyString(), anyString(), anyString());
    }

    @Test
    @DisplayName("模型没给出摘要：不落水位（下一轮还能再试），不写记忆")
    void keepsWaterlineWhenModelFails() {
        CompanionThread thread = thread(5000);
        List<CompanionMessage> all = new ArrayList<>();
        for (int i = 1; i <= 12; i++) {
            all.add(message(i, CompanionMessage.ROLE_USER, "第" + i + "句"));
        }
        when(messages.threadMessages(THREAD_ID)).thenReturn(all);
        when(ai.complete(any(), anyString(), anyString(), anyString())).thenReturn("");

        assertTrue(service.compactIfNeeded(profile, thread, NOW).isEmpty());
        verify(messages, never()).saveSummary(anyLong(), anyString(), any(), any());
        verify(memories, never()).remember(anyLong(), anyString(), anyString(), anyInt(), anyString());
    }

    @Test
    @DisplayName("水位估算：中日韩按字、其余按字符，宁可高估（估不出来等于压缩永不触发）")
    void estimatesTokensFromText() {
        assertEquals(0, CompanionContextService.estimateTokens(List.of()));
        assertEquals(4, CompanionContextService.estimateTokens(List.of("今天有点累")),
                "5 个汉字 ≈ 3.5 token，向上取整到 4");
        assertEquals(3, CompanionContextService.estimateTokens(List.of("hello world")),
                "11 个西文字符按 4 字符/token ≈ 2.75，向上取整到 3");
        assertTrue(CompanionContextService.estimateTokens(List.of("今天有点累", "hello world")) >= 7);
        assertEquals(0, CompanionContextService.estimateTokens(null));
    }

    private static CompanionThread thread(int promptTokens) {
        CompanionThread thread = new CompanionThread();
        thread.setId(THREAD_ID);
        thread.setCompanionId(COMPANION_ID);
        thread.setLocalDate(LocalDate.of(2026, 11, 23));
        thread.setLastPromptTokens(promptTokens);
        thread.setLastPromptTokensAt(localOf(NOW - 60_000L));
        return thread;
    }

    private static CompanionMessage message(long id, String role, String content) {
        CompanionMessage message = new CompanionMessage();
        message.setId(id);
        message.setThreadId(THREAD_ID);
        message.setCompanionId(COMPANION_ID);
        message.setRole(role);
        message.setContent(content);
        message.setCreatedAt(localOf(NOW));
        return message;
    }

    private static LocalDateTime localOf(long epochMs) {
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(epochMs), ZONE);
    }
}
