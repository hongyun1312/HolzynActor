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

package com.holzyn.actor.domain.dialogue.service;

import com.holzyn.actor.domain.conversation.service.ConversationService;
import com.holzyn.actor.domain.dialogue.entity.ActorConversation;
import com.holzyn.actor.domain.dialogue.entity.ActorDialogueMessage;
import com.holzyn.actor.domain.dialogue.entity.ActorDialogueSession;
import com.holzyn.actor.domain.dialogue.vo.ReplySuggestionVO;
import com.holzyn.actor.shared.dto.ai.AiChatRequest;
import com.holzyn.actor.shared.dto.ai.AiChatResult;
import com.holzyn.actor.shared.dto.dialogue.ConversationMemberView;
import com.holzyn.actor.shared.dto.dialogue.ConversationTurnView;
import com.holzyn.actor.shared.error.AiCallException;
import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.shared.port.agent.AgentContextPort;
import com.holzyn.actor.shared.port.AiGateway;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import com.holzyn.actor.shared.port.dialogue.ConversationPort;
import com.holzyn.actor.shared.port.UsageMeter;
import com.holzyn.actor.testsupport.DialogueTestFixtures;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Reply candidate orchestration: which turn is answered, what reaches the prompt, when the batch is
 * stored, and how each failure degrades.
 *
 * <p>The AI gateway is a mock throughout, so no test spends a token; the model answer is a fixed
 * JSON string.
 */
class ReplySuggestionServiceTest {

    private static final String ANSWER = """
            {"options":[
              {"tone":"advance","text":"行，我明天一早把药送来。"},
              {"tone":"probe","text":"你方才说价钱好商量，这话还作数么？"},
              {"tone":"retreat","text":"我再想想，回头给你信儿。"}
            ]}""";

    private DialogueMessageService messageService;
    private ConversationService conversationService;
    private ConversationPort conversationPort;
    private DialogueRelationService relationService;
    private CharacterQueryPort characterQueryPort;
    private AgentContextPort agentContextPort;
    private AiGateway aiChatGateway;
    private UsageMeter usageMeter;
    private ReplySuggestionService service;

    @BeforeEach
    void setUp() {
        messageService = mock(DialogueMessageService.class);
        conversationService = mock(ConversationService.class);
        conversationPort = mock(ConversationPort.class);
        relationService = mock(DialogueRelationService.class);
        characterQueryPort = mock(CharacterQueryPort.class);
        agentContextPort = mock(AgentContextPort.class);
        aiChatGateway = mock(AiGateway.class);
        usageMeter = mock(UsageMeter.class);
        service = new ReplySuggestionService(messageService, conversationService, conversationPort,
                relationService, characterQueryPort, agentContextPort, aiChatGateway,
                DialogueTestFixtures.promptCatalog(), usageMeter, DialogueTestFixtures.traceContext());
        when(relationService.playerNameOf(1L)).thenReturn("阿岚");
        when(characterQueryPort.nameOf(2L)).thenReturn("沈守拙");
        when(agentContextPort.worldBrief(1L)).thenReturn("清末山乡，茶盐兼营。");
        when(aiChatGateway.chatCompletionJson(eq(1L), eq(1L), eq(null), any()))
                .thenReturn(new AiChatResult(ANSWER, "m", 900, 120, 1020, 0, 0, null));
    }

    // ==================== talk sessions ====================

    @Test
    @DisplayName("对谈单聊：答最后一条角色发言，落库并返回三条")
    void suggestsForDialogueAndStores() {
        when(messageService.requireSession(1L, 7L)).thenReturn(talkSession("single", "npc:2"));
        when(messageService.listEntities(1L, 7L)).thenReturn(List.of(
                talkMessage(1L, "user", null, "我来了。"),
                talkMessage(2L, "assistant", "npc:2", "（放下茶碗）坐吧，茶还热着。")));

        ReplySuggestionVO out = service.suggestForDialogue(1L, 1L, 7L);

        assertEquals(2L, out.messageId());
        assertEquals(3, out.options().size());
        verify(messageService).saveSuggestions(eq(2L), contains("advance"));
        verify(usageMeter).record(any());
    }

    @Test
    @DisplayName("提示词：带上玩家人格、场景、转录与【本轮要答的那句】，且要求 JSON")
    void promptCarriesContextAndAsksForJson() {
        when(messageService.requireSession(1L, 7L)).thenReturn(talkSession("group", null));
        when(messageService.listEntities(1L, 7L)).thenReturn(List.of(
                talkMessage(1L, "user", null, "你们怎么看？"),
                talkMessage(2L, "group", "npc:2", "我看悬。")));
        when(relationService.playerPersonaSegmentOf(1L, "阿岚")).thenReturn("【About: 阿岚】身份：行商");

        service.suggestForDialogue(1L, 1L, 7L);

        ArgumentCaptor<AiChatRequest> captor = ArgumentCaptor.forClass(AiChatRequest.class);
        verify(aiChatGateway).chatCompletionJson(eq(1L), eq(1L), eq(null), captor.capture());
        AiChatRequest request = captor.getValue();
        assertTrue(request.jsonMode());
        assertEquals(1, request.messages().size());
        String prompt = request.messages().get(0).content();
        assertTrue(prompt.contains("[Task] Player reply options"), prompt);
        assertTrue(prompt.contains("[About 阿岚]"), prompt);
        assertTrue(prompt.contains("[Last words to answer] 沈守拙: 我看悬。"), prompt);
        assertTrue(prompt.contains("阿岚: 你们怎么看？"), prompt);
        assertTrue(prompt.contains("This is a group"), prompt);
        assertTrue(prompt.contains("{\"options\""), prompt);
    }

    @Test
    @DisplayName("最后一条是玩家：没有可答的角色发言，不调 AI")
    void skipsWhenLastMessageIsPlayer() {
        when(messageService.requireSession(1L, 7L)).thenReturn(talkSession("single", "npc:2"));
        when(messageService.listEntities(1L, 7L)).thenReturn(List.of(
                talkMessage(2L, "assistant", "npc:2", "坐吧。"),
                talkMessage(3L, "user", null, "我走了。")));

        ReplySuggestionVO out = service.suggestForDialogue(1L, 1L, 7L);

        assertTrue(out.options().isEmpty());
        verifyNoInteractions(aiChatGateway);
    }

    @Test
    @DisplayName("AI 失败：抛 502，不落库")
    void aiFailureIsBizException() {
        when(messageService.requireSession(1L, 7L)).thenReturn(talkSession("single", "npc:2"));
        when(messageService.listEntities(1L, 7L)).thenReturn(List.of(
                talkMessage(2L, "assistant", "npc:2", "坐吧。")));
        when(aiChatGateway.chatCompletionJson(eq(1L), eq(1L), eq(null), any()))
                .thenThrow(new AiCallException("boom"));

        BizException e = assertThrows(BizException.class, () -> service.suggestForDialogue(1L, 1L, 7L));
        assertEquals(502, e.getCode());
        verify(messageService, never()).saveSuggestions(any(), any());
    }

    @Test
    @DisplayName("模型只给一条可用候选：整批作废，不落库")
    void tooFewOptionsFailsWithoutStoring() {
        when(messageService.requireSession(1L, 7L)).thenReturn(talkSession("single", "npc:2"));
        when(messageService.listEntities(1L, 7L)).thenReturn(List.of(
                talkMessage(2L, "assistant", "npc:2", "坐吧。")));
        when(aiChatGateway.chatCompletionJson(eq(1L), eq(1L), eq(null), any()))
                .thenReturn(new AiChatResult("{\"options\":[{\"text\":\"好。\"}]}", "m", 1, 1, 2, null, null, null));

        assertThrows(BizException.class, () -> service.suggestForDialogue(1L, 1L, 7L));
        verify(messageService, never()).saveSuggestions(any(), any());
    }

    @Test
    @DisplayName("读取：返回已存批次，不调 AI")
    void latestReadsStoredBatch() {
        when(messageService.requireSession(1L, 7L)).thenReturn(talkSession("single", "npc:2"));
        when(messageService.listEntities(1L, 7L)).thenReturn(List.of(
                talkMessage(2L, "assistant", "npc:2", "坐吧。")));
        when(messageService.suggestionsOf(2L)).thenReturn(ReplySuggestionParse.toJson(List.of(
                new ReplySuggestionVO.Option("advance", "好。"),
                new ReplySuggestionVO.Option("probe", "多少钱？"))));

        ReplySuggestionVO out = service.latestForDialogue(1L, 7L);

        assertEquals(2L, out.messageId());
        assertEquals(2, out.options().size());
        verifyNoInteractions(aiChatGateway);
    }

    // ==================== chat-page conversations ====================

    @Test
    @DisplayName("对话页群聊：答最后一条 assistant，落库到该条消息")
    void suggestsForConversationAndStores() {
        when(conversationService.requireOwned(9L, 1L)).thenReturn(conversation("group", "老茶馆"));
        when(conversationPort.turnsOf(9L)).thenReturn(List.of(
                turn(20L, "user", null, "人都到齐了？"),
                turn(21L, "assistant", 2L, "齐了，就等你。")));
        when(conversationPort.activeMembersOf(9L)).thenReturn(List.of(
                new ConversationMemberView(5L, 9L, 2L, "special", "沈守拙", LocalDateTime.now())));

        ReplySuggestionVO out = service.suggestForConversation(1L, 9L);

        assertEquals(21L, out.messageId());
        assertEquals(3, out.options().size());
        verify(conversationPort).saveSuggestions(eq(21L), any());
    }

    @Test
    @DisplayName("对话页：最后一条是玩家发言时不生成")
    void conversationSkipsWhenPlayerSpokeLast() {
        when(conversationService.requireOwned(9L, 1L)).thenReturn(conversation("single", null));
        when(conversationPort.turnsOf(9L)).thenReturn(List.of(
                turn(21L, "assistant", 2L, "齐了。"),
                turn(22L, "user", null, "那我先走了。")));

        ReplySuggestionVO out = service.suggestForConversation(1L, 9L);

        assertTrue(out.options().isEmpty());
        verifyNoInteractions(aiChatGateway);
    }

    @Test
    @DisplayName("对话页读取：无已存批次返回空壳")
    void latestConversationEmptyWhenNothingStored() {
        when(conversationService.requireOwned(9L, 1L)).thenReturn(conversation("single", null));
        when(conversationPort.turnsOf(9L)).thenReturn(List.of(turn(21L, "assistant", 2L, "齐了。")));
        when(conversationPort.suggestionsOf(21L)).thenReturn("");

        ReplySuggestionVO out = service.latestForConversation(1L, 9L);

        assertNull(out.messageId());
        assertTrue(out.options().isEmpty());
    }

    // ==================== fixtures ====================

    private ActorDialogueSession talkSession(String type, String characterRef) {
        ActorDialogueSession s = new ActorDialogueSession();
        s.setId(7L);
        s.setProjectId(1L);
        s.setType(type);
        s.setCharacterRef(characterRef);
        s.setLocationName("老茶馆");
        return s;
    }

    private ActorDialogueMessage talkMessage(Long id, String role, String characterRef, String content) {
        ActorDialogueMessage m = new ActorDialogueMessage();
        m.setId(id);
        m.setSessionId(7L);
        m.setRole(role);
        m.setCharacterRef(characterRef);
        m.setContent(content);
        return m;
    }

    private ActorConversation conversation(String mode, String location) {
        ActorConversation c = new ActorConversation();
        c.setId(9L);
        c.setProjectId(1L);
        c.setUserId(1L);
        c.setMode(mode);
        c.setLocation(location);
        return c;
    }

    private ConversationTurnView turn(Long id, String role, Long characterId, String content) {
        return new ConversationTurnView(id, 9L, characterId, role, "text", content, null, "done", LocalDateTime.now());
    }
}
