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

package com.holzyn.actor.domain.companion.persona;

import com.holzyn.actor.domain.companion.entity.CompanionMemory;
import com.holzyn.actor.domain.companion.repository.CompanionMemoryRepository;
import com.holzyn.actor.shared.port.PresenceClockPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 规则抽取的召回与误抽：他交代自己的事要被记住，问她的话不能被记住。
 *
 * <p>这组用例来自实测事故：用户第一天说「我养了只猫，叫豆豆」，记忆一条都没写，第二天她当面否认
 * 他说过；同一段对话里「你是不是也会孤单」却被当成他说过的事实存了下来。两个方向都要守——
 * 漏抽会让"她记得"在最常见的句式中失效，误抽会让她拿问句当他知道的事回敬他。</p>
 */
class CompanionMemoryServiceTest {

    private static final long COMPANION_ID = 1L;

    private CompanionMemoryRepository memories;
    private CompanionMemoryService service;

    @BeforeEach
    void setUp() {
        memories = mock(CompanionMemoryRepository.class);
        when(memories.existsByCompanionIdAndContent(anyLong(), anyString())).thenReturn(false);
        when(memories.findByCompanionIdOrderByIdDesc(anyLong(), any())).thenReturn(List.of());
        when(memories.save(any(CompanionMemory.class))).thenAnswer(invocation -> invocation.getArgument(0));
        PresenceClockPort clock = mock(PresenceClockPort.class);
        when(clock.nowEpochMilli()).thenReturn(System.currentTimeMillis());
        service = new CompanionMemoryService(memories, clock);
    }

    @Test
    @DisplayName("「我养了只猫」要能入库：养/有/搬/换这类谓词都在召回范围内")
    void learnsOwnershipFacts() {
        assertEquals(1, service.learnFromUserMessage(COMPANION_ID, "我养了只猫，叫豆豆"));
        assertEquals(1, service.learnFromUserMessage(COMPANION_ID, "我有个妹妹在读研"));
        assertEquals(1, service.learnFromUserMessage(COMPANION_ID, "我搬到城东去了"));
        assertEquals(1, service.learnFromUserMessage(COMPANION_ID, "我戒了烟，第三周了"));
    }

    @Test
    @DisplayName("写进记忆的是原句，类别是关于他，来源是对话")
    void storesTheSentenceItself() {
        service.learnFromUserMessage(COMPANION_ID, "我养了只猫，叫豆豆");
        ArgumentCaptor<CompanionMemory> captor = ArgumentCaptor.forClass(CompanionMemory.class);
        verify(memories).save(captor.capture());
        CompanionMemory row = captor.getValue();
        assertEquals("我养了只猫，叫豆豆", row.getContent());
        assertEquals(CompanionMemory.KIND_ABOUT_USER, row.getKind());
        assertEquals("chat", row.getSource());
        assertEquals(3, row.getImportance());
    }

    @Test
    @DisplayName("问他而不是说他的句子不入库（「你是不是也会孤单」不是事实）")
    void ignoresQuestionsAboutHer() {
        assertEquals(0, service.learnFromUserMessage(COMPANION_ID, "你是不是也会孤单"));
        assertEquals(0, service.learnFromUserMessage(COMPANION_ID, "你会不会觉得我很烦"));
        verify(memories, never()).save(any(CompanionMemory.class));
    }

    @Test
    @DisplayName("同一条记忆只差标点时不重复入库")
    void dedupesIgnoringPunctuation() {
        CompanionMemory existing = new CompanionMemory();
        existing.setCompanionId(COMPANION_ID);
        existing.setContent("我明天要去看牙。");
        existing.setKind(CompanionMemory.KIND_ABOUT_USER);
        existing.setCreatedAt(LocalDateTime.now());
        when(memories.findByCompanionIdOrderByIdDesc(eq(COMPANION_ID), any())).thenReturn(List.of(existing));

        assertFalse(service.remember(COMPANION_ID, CompanionMemory.KIND_ABOUT_USER, "我明天要去看牙", 4, "chat"));
    }

    @Test
    @DisplayName("一条消息最多记两句：再多就是把聊天记录抄进长期记忆")
    void capsTwoPerMessage() {
        int written = service.learnFromUserMessage(COMPANION_ID,
                "我养了只猫。我有个妹妹。我住在城东。");
        assertEquals(2, written);
    }

    @Test
    @DisplayName("空输入不产生写入")
    void blankIsIgnored() {
        assertEquals(0, service.learnFromUserMessage(COMPANION_ID, "   "));
        assertFalse(service.remember(COMPANION_ID, CompanionMemory.KIND_ABOUT_USER, "  ", 3, "chat"));
    }
}
