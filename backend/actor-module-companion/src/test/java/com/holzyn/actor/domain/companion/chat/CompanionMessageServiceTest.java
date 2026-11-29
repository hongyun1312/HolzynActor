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

import com.holzyn.actor.domain.companion.entity.CompanionMessage;
import com.holzyn.actor.domain.companion.entity.CompanionThread;
import com.holzyn.actor.domain.companion.repository.CompanionMessageRepository;
import com.holzyn.actor.domain.companion.repository.CompanionThreadRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 线程与消息的落库语义：一天一条、换会话要关旧的、她的话默认未读。
 *
 * <p>这些规则错了不会抛异常：同一天两条线程会让历史分裂成两半；换会话不关旧线程会让新消息
 * 继续写进已经"结束"的那一段；她的消息默认已读会让未读红点永远不亮。</p>
 */
class CompanionMessageServiceTest {

    private static final long COMPANION_ID = 7L;
    private static final LocalDate DAY = LocalDate.of(2026, 11, 22);
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 22, 20, 30);

    private CompanionThreadRepository threads;
    private CompanionMessageRepository messages;
    private CompanionMessageService service;

    @BeforeEach
    void setUp() {
        threads = mock(CompanionThreadRepository.class);
        messages = mock(CompanionMessageRepository.class);
        when(threads.save(any(CompanionThread.class))).thenAnswer(invocation -> {
            CompanionThread thread = invocation.getArgument(0);
            if (thread.getId() == null) {
                thread.setId(11L);
            }
            return thread;
        });
        when(messages.save(any(CompanionMessage.class))).thenAnswer(invocation -> invocation.getArgument(0));
        service = new CompanionMessageService(threads, messages);
    }

    @Test
    @DisplayName("当天已有开着的线程：直接复用，不再新建")
    void ensureThreadReusesOpenThread() {
        CompanionThread existing = thread(11L, null);
        when(threads.findFirstByCompanionIdAndLocalDateAndClosedAtIsNullOrderByIdDesc(COMPANION_ID, DAY))
                .thenReturn(Optional.of(existing));

        CompanionThread thread = service.ensureThread(COMPANION_ID, DAY, NOW);

        assertEquals(11L, thread.getId());
        verify(threads, never()).save(any(CompanionThread.class));
    }

    @Test
    @DisplayName("当天还没有线程：新建一条，消息数从 0 开始")
    void ensureThreadCreatesWhenMissing() {
        when(threads.findFirstByCompanionIdAndLocalDateAndClosedAtIsNullOrderByIdDesc(COMPANION_ID, DAY))
                .thenReturn(Optional.empty());

        CompanionThread thread = service.ensureThread(COMPANION_ID, DAY, NOW);

        assertEquals(DAY, thread.getLocalDate());
        assertEquals(0, thread.getMessageCount());
        assertEquals(NOW, thread.getCreatedAt());
    }

    @Test
    @DisplayName("换新会话：先关掉当天仍开着的线程，再开一条")
    void newThreadClosesPrevious() {
        CompanionThread open = thread(11L, null);
        when(threads.findByCompanionIdAndLocalDateOrderByIdDesc(COMPANION_ID, DAY)).thenReturn(List.of(open));

        CompanionThread fresh = service.newThread(COMPANION_ID, DAY, NOW);

        assertEquals(NOW, open.getClosedAt(), "旧线程必须关掉，否则新消息会继续写进旧线程");
        assertNotNull(fresh);
        assertNull(fresh.getClosedAt());
    }

    @Test
    @DisplayName("用户消息视为已读；她的消息默认未读（未读红点才亮得起来）")
    void directionDecidesReadFlag() {
        CompanionThread thread = thread(11L, null);

        CompanionMessage mine = service.appendUser(COMPANION_ID, thread, "在吗", NOW);
        assertEquals(NOW, mine.getReadAt());
        assertEquals(CompanionMessage.ROLE_USER, mine.getRole());

        CompanionMessage hers = service.appendCompanion(COMPANION_ID, thread, "在呢", "[]", false, null, "70:happy", NOW);
        assertNull(hers.getReadAt());
        assertEquals("70:happy", hers.getMoodSnapshot());
        assertEquals(2, thread.getMessageCount(), "线程计数要跟着涨（列表预览依赖它）");
        assertEquals(NOW, thread.getLastMessageAt());
    }

    @Test
    @DisplayName("已读回执只标记「她发来的、未读的、且不晚于已读位置」的消息")
    void markReadOnlyTouchesHerUnreadUpToPosition() {
        CompanionMessage hersUnread = message(5L, CompanionMessage.ROLE_COMPANION, null);
        CompanionMessage mine = message(6L, CompanionMessage.ROLE_USER, NOW);
        CompanionMessage hersRead = message(7L, CompanionMessage.ROLE_COMPANION, NOW);
        CompanionMessage hersLater = message(8L, CompanionMessage.ROLE_COMPANION, null);
        when(messages.findByCompanionIdOrderByIdDesc(anyLong(), any()))
                .thenReturn(List.of(hersLater, hersRead, mine, hersUnread));

        int marked = service.markRead(COMPANION_ID, 5L, NOW);

        assertEquals(1, marked);
        assertEquals(NOW, hersUnread.getReadAt());
        assertNull(hersLater.getReadAt(), "比已读位置更晚的消息不该被标记");
        assertEquals(NOW, mine.getReadAt());
        assertEquals(NOW, hersRead.getReadAt());
    }

    @Test
    @DisplayName("历史按时间正序返回（界面直接渲染，不再自己排）")
    void historyIsChronological() {
        when(messages.findByThreadIdOrderByIdDesc(anyLong(), any())).thenReturn(List.of(
                message(3L, CompanionMessage.ROLE_COMPANION, NOW),
                message(2L, CompanionMessage.ROLE_USER, NOW),
                message(1L, CompanionMessage.ROLE_USER, NOW)));

        List<CompanionMessage> history = service.threadHistory(11L, null, 10);

        assertEquals(List.of(1L, 2L, 3L), history.stream().map(CompanionMessage::getId).toList());
    }

    @Test
    @DisplayName("删除一条消息时线程计数同步减一，不会减到负数")
    void removeDecrementsCount() {
        CompanionMessage message = message(5L, CompanionMessage.ROLE_COMPANION, null);
        message.setThreadId(11L);
        CompanionThread thread = thread(11L, null);
        thread.setMessageCount(0);
        when(threads.findById(11L)).thenReturn(Optional.of(thread));

        service.remove(message);

        assertEquals(0, thread.getMessageCount());
        assertTrue(thread.getMessageCount() >= 0);
        ArgumentCaptor<CompanionMessage> captor = ArgumentCaptor.forClass(CompanionMessage.class);
        verify(messages).delete(captor.capture());
        assertEquals(5L, captor.getValue().getId());
    }

    @Test
    @DisplayName("压缩水位：定向更新那一行（读-改-写会写不回旧快照）")
    void notePromptTokensUpdatesWaterline() {
        service.notePromptTokens(11L, 3200, NOW);

        verify(threads).updatePromptTokens(eq(11L), eq(3200), eq(NOW));
    }

    @Test
    @DisplayName("压缩水位：空值或 0 不写库（没量到就别把已有水位冲掉）")
    void notePromptTokensIgnoresEmpty() {
        service.notePromptTokens(11L, null, NOW);
        service.notePromptTokens(11L, 0, NOW);

        verify(threads, never()).updatePromptTokens(anyLong(), anyInt(), any());
    }

    private static CompanionThread thread(Long id, LocalDateTime closedAt) {
        CompanionThread thread = new CompanionThread();
        thread.setId(id);
        thread.setCompanionId(COMPANION_ID);
        thread.setLocalDate(DAY);
        thread.setMessageCount(0);
        thread.setClosedAt(closedAt);
        thread.setCreatedAt(NOW);
        return thread;
    }

    private static CompanionMessage message(Long id, String role, LocalDateTime readAt) {
        CompanionMessage message = new CompanionMessage();
        message.setId(id);
        message.setCompanionId(COMPANION_ID);
        message.setThreadId(11L);
        message.setRole(role);
        message.setContent("内容" + id);
        message.setReadAt(readAt);
        message.setCreatedAt(NOW);
        return message;
    }
}
