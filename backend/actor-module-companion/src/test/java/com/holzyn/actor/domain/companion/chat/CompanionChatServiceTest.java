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
import com.holzyn.actor.domain.companion.entity.CompanionProfile;
import com.holzyn.actor.domain.companion.entity.CompanionThread;
import com.holzyn.actor.domain.companion.life.CompanionCommitmentService;
import com.holzyn.actor.domain.companion.life.CompanionLifeService;
import com.holzyn.actor.domain.companion.life.CompanionMoodJudge;
import com.holzyn.actor.domain.companion.life.CompanionPresence;
import com.holzyn.actor.domain.companion.persona.CompanionMemoryService;
import com.holzyn.actor.domain.companion.rhythm.CompanionRhythmSettings;
import com.holzyn.actor.domain.companion.space.CompanionProfileService;
import com.holzyn.actor.shared.dto.AiChatRequest;
import com.holzyn.actor.shared.dto.AiChatResult;
import com.holzyn.actor.shared.dto.CompanionStatusView;
import com.holzyn.actor.shared.error.AiCallException;
import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.shared.port.AiGateway;
import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.shared.port.PromptCatalog;
import com.holzyn.actor.shared.port.TraceContextPort;
import com.holzyn.actor.shared.port.UsageMeter;
import com.holzyn.actor.shared.util.CompanionPhase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 一轮陪伴对话的完整链路：事件顺序、分段节奏、落库与失败降级。
 *
 * <p>这里断言的顺序就是产品语义：先回执、再已读、再「正在输入」、再逐段出现、最后完成。
 * 顺序错了不会报错，只会让人觉得"她在敷衍"或"界面卡住了"。</p>
 */
class CompanionChatServiceTest {

    private static final long COMPANION_ID = 7L;
    private static final long NOW = 1_700_000_000_000L;
    private static final LocalDate DAY = LocalDate.of(2026, 11, 22);

    private CompanionProfileService profiles;
    private CompanionMessageService messages;
    private CompanionLifeService life;
    private CompanionMemoryService memories;
    private CompanionMoodJudge moodJudge;
    private CompanionCommitmentService commitments;
    private CompanionContextService context;
    private AiGateway gateway;
    private CompanionChatService service;
    private final List<Long> sleeps = new ArrayList<>();

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        profiles = mock(CompanionProfileService.class);
        messages = mock(CompanionMessageService.class);
        life = mock(CompanionLifeService.class);
        memories = mock(CompanionMemoryService.class);
        moodJudge = mock(CompanionMoodJudge.class);
        commitments = mock(CompanionCommitmentService.class);
        context = mock(CompanionContextService.class);
        gateway = mock(AiGateway.class);
        PromptCatalog promptCatalog = mock(PromptCatalog.class);
        TraceContextPort traceContext = mock(TraceContextPort.class);
        UsageMeter usageMeter = mock(UsageMeter.class);
        IdentityPort identity = mock(IdentityPort.class);

        CompanionProfile profile = new CompanionProfile();
        profile.setId(COMPANION_ID);
        profile.setName("小鲸");
        profile.setCallSign("主人");
        profile.setTemplateKey("jingjing");
        profile.setPersonaJson("{\"identity\":\"住在电脑里的小鲸鱼\"}");
        profile.setTimezone("Asia/Shanghai");
        profile.setStatus(1);
        when(profiles.require(COMPANION_ID)).thenReturn(profile);

        when(life.now()).thenReturn(NOW);
        when(life.localDayOf(any(), anyLong())).thenReturn(DAY);
        when(life.presenceOf(anyLong(), anyLong()))
                .thenReturn(new CompanionPresence(CompanionPhase.AWAKE, false, "醒着（今天 07:30 起的）"));
        when(life.status(anyLong(), anyLong())).thenReturn(new CompanionStatusView(COMPANION_ID,
                CompanionPhase.AWAKE, false, 70, "挺开心", "🙂", List.of(), "", NOW, 0.7, 0.1, 0, false, NOW));
        when(life.moodSnapshot(anyLong(), anyLong())).thenReturn("70:");

        CompanionThread thread = new CompanionThread();
        thread.setId(11L);
        thread.setCompanionId(COMPANION_ID);
        thread.setLocalDate(DAY);
        thread.setMessageCount(0);
        when(messages.ensureThread(eq(COMPANION_ID), eq(DAY), any())).thenReturn(thread);

        CompanionMessage userMessage = new CompanionMessage();
        userMessage.setId(21L);
        userMessage.setRole(CompanionMessage.ROLE_USER);
        userMessage.setContent("在吗");
        when(messages.appendUser(eq(COMPANION_ID), eq(thread), anyString(), any())).thenReturn(userMessage);
        when(messages.appendCompanion(eq(COMPANION_ID), eq(thread), anyString(), any(), anyBoolean(),
                any(), any(), any())).thenAnswer(invocation -> {
            CompanionMessage reply = new CompanionMessage();
            reply.setId(31L);
            reply.setRole(CompanionMessage.ROLE_COMPANION);
            reply.setContent(invocation.getArgument(2));
            reply.setSegmentsJson(invocation.getArgument(3));
            return reply;
        });
        when(messages.recent(anyLong(), any(Integer.class))).thenReturn(List.of());
        when(messages.between(anyLong(), any(), any())).thenReturn(List.of());

        when(promptCatalog.temperatureOf("companion_chat")).thenReturn(0.8);
        when(promptCatalog.maxOutputTokensOf("companion_chat")).thenReturn(300);
        when(traceContext.traceAiCall(anyString(), any(), any()))
                .thenAnswer(invocation -> ((Supplier<AiChatResult>) invocation.getArgument(2)).get());
        when(identity.currentUserId()).thenReturn(1L);
        when(memories.recent(COMPANION_ID)).thenReturn(List.of());
        when(memories.learnFromUserMessage(anyLong(), anyString())).thenReturn(0);

        ObjectProvider<AiGateway> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(gateway);

        CompanionRhythmSettings settings = new CompanionRhythmSettings(
                5.0, 900, 9000, 0.25, 600, 1600, 15000, 2.5, 8.0, 1200, 3, true, "on-seen");
        CompanionChatTimer timer = new CompanionChatTimer() {
            @Override
            public double nextDouble() {
                return 0.5;
            }

            @Override
            public void sleep(long millis) {
                sleeps.add(millis);
            }
        };
        service = new CompanionChatService(profiles, messages, life, memories, settings, moodJudge, commitments,
                timer, context, provider, promptCatalog, traceContext, usageMeter, identity);
    }

    @Test
    @DisplayName("正常一轮：ack → read → typing → segment×N → done，并按字数等一会儿")
    void happyPathStreamsSegmentsWithPacing() {
        when(gateway.chatCompletion(any(), any(), any(), any()))
                .thenReturn(new AiChatResult("在呢\n刚吃完饭", "test-model", 120, 20, 140, 1L));
        List<String> events = new ArrayList<>();
        List<Object> payloads = new ArrayList<>();

        CompanionChatService.CompanionTurn turn = service.chat(COMPANION_ID, "在吗",
                (event, data) -> {
                    events.add(event);
                    payloads.add(data);
                    return true;
                });

        assertEquals(List.of("ack", "read", "typing", "segment", "segment", "done"), events);
        assertEquals(List.of("在呢", "刚吃完饭"), turn.segments());
        assertFalse(turn.silent());
        assertEquals(31L, turn.replyMessageId());

        // 「在呢」2 字 → 400ms 夹到下限 900ms；第二条是分段停顿（600–1600 的中点 1100ms）
        assertEquals(List.of(900L, 1100L), sleeps);

        ArgumentCaptor<String> segmentsJson = ArgumentCaptor.forClass(String.class);
        verify(messages).appendCompanion(eq(COMPANION_ID), any(), eq("在呢\n刚吃完饭"),
                segmentsJson.capture(), eq(false), isNull(), any(), any());
        assertTrue(segmentsJson.getValue().contains("在呢"), segmentsJson.getValue());
        assertTrue(segmentsJson.getValue().contains("刚吃完饭"), segmentsJson.getValue());
        verify(memories).learnFromUserMessage(COMPANION_ID, "在吗");
    }

    @Test
    @DisplayName("设定卡在首条 user（稳定前缀），「此刻」与这句话在末条 user，且不出现 system")
    void promptKeepsMomentInUserTurn() {
        when(gateway.chatCompletion(any(), any(), any(), any()))
                .thenReturn(new AiChatResult("嗯", "test-model", 10, 2, 12, null));
        ArgumentCaptor<AiChatRequest> request = ArgumentCaptor.forClass(AiChatRequest.class);

        service.chat(COMPANION_ID, "在吗", (event, data) -> true);

        verify(gateway).chatCompletion(any(), any(), any(), request.capture());
        AiChatRequest captured = request.getValue();
        assertEquals("user", captured.messages().get(0).role(),
                "网关会把 system 改挂到末尾，设定卡必须以 user 下发才能留在最前");
        assertTrue(captured.messages().get(0).content().contains("你怎么说话"),
                captured.messages().get(0).content());
        assertEquals(0, captured.messages().stream().filter(m -> "system".equals(m.role())).count(),
                "自己声明 system 会被网关挪到对话最后，人设就落到「此刻」后面了");
        String user = captured.messages().get(captured.messages().size() - 1).content();
        assertTrue(user.contains("<此刻>"), user);
        assertTrue(user.contains("<主人 时间="), user);
        assertTrue(user.contains("在吗"), user);
        assertFalse(captured.messages().get(0).content().contains("<此刻>"),
                "「此刻」不能进设定卡：那样每一轮的前缀都不一样，缓存永远命中不了");
    }

    @Test
    @DisplayName("水位：模型不回用量时按字符估算并记进线程（否则「占满四成」永远不成立）")
    void recordsEstimatedPromptTokensWhenUsageMissing() {
        when(gateway.chatCompletion(any(), any(), any(), any()))
                .thenReturn(new AiChatResult("嗯", "test-model", null, null, null, null));
        ArgumentCaptor<Integer> tokens = ArgumentCaptor.forClass(Integer.class);

        service.chat(COMPANION_ID, "在吗", (event, data) -> true);

        verify(messages).notePromptTokens(eq(11L), tokens.capture(), any());
        assertTrue(tokens.getValue() != null && tokens.getValue() > 0,
                "估算水位必须为正，否则压缩一次都不会触发（实际=" + tokens.getValue() + "）");
    }

    @Test
    @DisplayName("心情判定：本线程太短时往前拨到跨线程的最近几条（换日后的第一句也有上下文）")
    void moodJudgeFallsBackToCrossThreadHistory() {
        CompanionMessage earlier = new CompanionMessage();
        earlier.setId(5L);
        earlier.setRole(CompanionMessage.ROLE_USER);
        earlier.setContent("昨天聊到很晚");
        when(messages.threadHistory(eq(11L), isNull(), anyInt())).thenReturn(List.of());
        when(messages.recent(eq(COMPANION_ID), anyInt())).thenReturn(List.of(earlier));
        when(gateway.chatCompletion(any(), any(), any(), any()))
                .thenReturn(new AiChatResult("嗯", "test-model", 10, 2, 12, null));

        service.chat(COMPANION_ID, "在吗", (event, data) -> true);

        verify(moodJudge).judge(any(), anyLong(), eq(List.of(earlier)), eq("在吗"), any(), any());
    }

    @Test
    @DisplayName("她选择不回：不落她的消息，只发一个 silent 的完成事件")
    void silentReplyProducesNoMessage() {
        when(gateway.chatCompletion(any(), any(), any(), any()))
                .thenReturn(new AiChatResult("（独白：今天有点累）\n（不回）", "test-model", 10, 2, 12, null));
        List<String> events = new ArrayList<>();
        List<Object> payloads = new ArrayList<>();

        CompanionChatService.CompanionTurn turn = service.chat(COMPANION_ID, "在吗",
                (event, data) -> {
                    events.add(event);
                    payloads.add(data);
                    return true;
                });

        assertTrue(turn.silent());
        assertEquals(List.of("ack", "read", "done"), events);
        verify(messages, never()).appendCompanion(anyLong(), any(), anyString(), any(), anyBoolean(),
                any(), any(), any());
        assertTrue(sleeps.isEmpty(), "不回的路径不应该有任何等待");
    }

    @Test
    @DisplayName("模型失败：抛 503（用户那句话仍然已经落库）")
    void modelFailureLeavesUserMessage() {
        when(gateway.chatCompletion(any(), any(), any(), any()))
                .thenThrow(new AiCallException("provider down"));

        BizException error = assertThrows(BizException.class,
                () -> service.chat(COMPANION_ID, "在吗", (event, data) -> true));

        assertEquals(503, error.getCode());
        verify(messages).appendUser(eq(COMPANION_ID), any(), eq("在吗"), any());
    }

    @Test
    @DisplayName("空输入直接拒绝（不发请求、不落库）")
    void blankInputIsRejected() {
        BizException error = assertThrows(BizException.class,
                () -> service.chat(COMPANION_ID, "   ", (event, data) -> true));
        assertEquals(400, error.getCode());
        verify(messages, never()).appendUser(anyLong(), any(), anyString(), any());
    }

    @Test
    @DisplayName("重说：丢掉她上一条回复，再用同样的上下文生成一次（跳过节奏等待）")
    void regenerateReplacesLastReply() {
        CompanionMessage previous = new CompanionMessage();
        previous.setId(30L);
        previous.setRole(CompanionMessage.ROLE_COMPANION);
        previous.setContent("旧的一句话");
        when(messages.lastCompanionMessage(11L)).thenReturn(java.util.Optional.of(previous));
        CompanionMessage lastUser = new CompanionMessage();
        lastUser.setId(21L);
        lastUser.setRole(CompanionMessage.ROLE_USER);
        lastUser.setContent("在吗");
        when(messages.threadMessages(11L)).thenReturn(List.of(lastUser));
        when(gateway.chatCompletion(any(), any(), any(), any()))
                .thenReturn(new AiChatResult("换一句说法", "test-model", 10, 2, 12, null));

        CompanionChatService.CompanionTurn turn = service.regenerate(COMPANION_ID, (event, data) -> true);

        verify(messages).remove(previous);
        assertNotNull(turn.replyMessageId());
        assertEquals(List.of("换一句说法"), turn.segments());
    }

    @Test
    @DisplayName("AI 网关未装配：501（插件被裁掉时给出可解释的错，而不是空指针）")
    @SuppressWarnings("unchecked")
    void missingGatewayIsExplained() {
        ObjectProvider<AiGateway> empty = mock(ObjectProvider.class);
        when(empty.getIfAvailable()).thenReturn(null);
        CompanionChatService withoutGateway = new CompanionChatService(profiles, messages, life, memories,
                new CompanionRhythmSettings(5.0, 900, 9000, 0.25, 600, 1600, 15000, 2.5, 8.0, 1200, 3, true,
                        "on-seen"),
                moodJudge, commitments,
                new CompanionChatTimer() {
                    @Override
                    public double nextDouble() {
                        return 0.5;
                    }

                    @Override
                    public void sleep(long millis) {
                    }
                },
                context, empty, mock(PromptCatalog.class), mock(TraceContextPort.class), mock(UsageMeter.class),
                mock(IdentityPort.class));

        BizException error = assertThrows(BizException.class,
                () -> withoutGateway.chat(COMPANION_ID, "在吗", (event, data) -> true));
        assertEquals(501, error.getCode());
    }

    @Test
    @DisplayName("连接断了就停：不再往后推分段")
    void brokenSinkStopsStreaming() {
        when(gateway.chatCompletion(any(), any(), any(), any()))
                .thenReturn(new AiChatResult("一\n二\n三", "test-model", 10, 2, 12, null));
        List<String> events = new ArrayList<>();

        service.chat(COMPANION_ID, "在吗", (event, data) -> {
            events.add(event);
            return !"segment".equals(event);
        });

        assertEquals(List.of("ack", "read", "typing", "segment"), events);
    }
}
