package com.holzyn.actor.domain.agent.conversation.autoplay.service;

import com.holzyn.actor.domain.agent.event.ConversationLiveSseHub;
import com.holzyn.actor.domain.agent.roleplay.service.RoleplayService;
import com.holzyn.actor.shared.dto.dialogue.ConversationMemberView;
import com.holzyn.actor.shared.dto.dialogue.ConversationTurnView;
import com.holzyn.actor.shared.dto.dialogue.ConversationView;
import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.shared.port.dialogue.ConversationPort;
import com.holzyn.actor.shared.port.memory.MemoryPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Auto play: the single-chat loop that keeps a character moving the scene after the player hands it a scenario.
 *
 * The service owns a virtual thread per performance, so every case waits for a visible state change instead of
 * sleeping a fixed amount: the loop is either finished (no session left) or has produced the frames under test.
 */
class AutoPlayServiceTest {

    private static final Long CONV = 1L;
    private static final Long USER = 9L;
    private static final Long CHARACTER = 7L;

    private ConversationPort conversationPort;
    private RoleplayService roleplayService;
    private ConversationLiveSseHub hub;
    private MemoryPort memoryPort;
    private AutoPlayService service;

    @BeforeEach
    void setUp() {
        conversationPort = mock(ConversationPort.class);
        roleplayService = mock(RoleplayService.class);
        hub = mock(ConversationLiveSseHub.class);
        memoryPort = mock(MemoryPort.class);
        service = new AutoPlayService(conversationPort, roleplayService, hub, memoryPort);
        ReflectionTestUtils.setField(service, "enabled", true);
        ReflectionTestUtils.setField(service, "intervalMs", 500L);
        ReflectionTestUtils.setField(service, "maxTurns", 12);
        ReflectionTestUtils.setField(service, "maxWallMs", 600_000L);
        when(conversationPort.activeMembersOf(CONV)).thenReturn(List.of(member()));
        when(conversationPort.conversationOf(CONV)).thenReturn(conv("single"));
    }

    @Test
    @DisplayName("群聊不接受自动演出：剧本是一人一贯的续演，多角色请走无玩家群聊轮")
    void startRejectsGroupConversation() {
        when(conversationPort.conversationOfOwned(CONV, USER)).thenReturn(conv("group"));

        BizException error = assertThrows(BizException.class, () -> service.start(CONV, USER, "雨夜"));

        assertTrue(error.getMessage().contains("单聊"), error.getMessage());
    }

    @Test
    @DisplayName("情景落库为 scene 消息，且按上限收尾（不再无限演下去）")
    void runsBeatsUntilTurnCapAndWritesScenarioAndClosingNote() {
        ReflectionTestUtils.setField(service, "intervalMs", 0L);
        ReflectionTestUtils.setField(service, "maxTurns", 2);
        when(conversationPort.conversationOfOwned(CONV, USER)).thenReturn(conv("single"));
        when(roleplayService.generateSingleReplyHeadless(any(), anyLong(), eq(CHARACTER), eq(USER), any()))
                .thenReturn(true);

        service.start(CONV, USER, "深夜，酒馆只剩你们两人，外面下着雨。");

        awaitTrue("演出结束", () -> !Boolean.TRUE.equals(service.status(CONV, USER).get("running")));
        verify(roleplayService, times(2)).generateSingleReplyHeadless(any(), anyLong(), eq(CHARACTER), eq(USER), any());
        verify(conversationPort, atLeastOnce()).appendTurn(argThat(d -> "scene".equals(d.type())
                && d.content() != null && d.content().contains("下着雨")));
        verify(conversationPort, atLeastOnce()).appendTurn(argThat(d -> "system".equals(d.role())
                && "text".equals(d.type())
                && d.content() != null && d.content().contains("上限")));
        verify(memoryPort).extractAfterRound(CONV, USER);
    }

    @Test
    @DisplayName("玩家点停止：本轮立即中断，并在对话里留一句「你停止了自动演出」")
    void stopEndsTheLoopAtTheNextCheck() throws Exception {
        CountDownLatch firstBeat = new CountDownLatch(1);
        when(conversationPort.conversationOfOwned(CONV, USER)).thenReturn(conv("single"));
        when(roleplayService.generateSingleReplyHeadless(any(), anyLong(), eq(CHARACTER), eq(USER), any()))
                .thenAnswer(invocation -> {
                    firstBeat.countDown();
                    return true;
                });

        service.start(CONV, USER, null);
        assertTrue(firstBeat.await(3, TimeUnit.SECONDS), "第一拍应当已经开始");
        service.stop(CONV, USER);

        // stop() only raises the flag: the loop notices at its next check and writes the closing note from
        // settle(), which runs after the session has already been removed. Waiting for running=false
        // therefore returns before the note exists, so wait for the note itself.
        verify(conversationPort, timeout(3_000)).appendTurn(argThat(d -> "system".equals(d.role())
                && d.content() != null && d.content().contains("你停止了自动演出")));
        awaitTrue("演出结束", () -> !Boolean.TRUE.equals(service.status(CONV, USER).get("running")));
        // The stop landed during the pause between beats: no second beat is started.
        verify(roleplayService, times(1)).generateSingleReplyHeadless(any(), anyLong(), eq(CHARACTER), eq(USER), any());
    }

    @Test
    @DisplayName("玩家插话即停：不再由角色抢话，也不写收尾注释打断对话")
    void playerMessageStopsTheLoopSilently() {
        ReflectionTestUtils.setField(service, "intervalMs", 0L);
        ConversationTurnView playerTurn = turn(20L, "user", "text", "等等，我先说一句");
        when(conversationPort.conversationOfOwned(CONV, USER)).thenReturn(conv("single"));
        // First read records the starting point (empty conversation), the second already sees the new line.
        when(conversationPort.lastTurnOf(CONV)).thenReturn(null, playerTurn);

        service.start(CONV, USER, null);

        awaitTrue("演出结束", () -> !Boolean.TRUE.equals(service.status(CONV, USER).get("running")));
        verify(roleplayService, never()).generateSingleReplyHeadless(any(), anyLong(), anyLong(), anyLong(), any());
        verify(conversationPort, never()).appendTurn(argThat(d -> "system".equals(d.role())
                && d.content() != null && d.content().contains("自动演出")));
    }

    @Test
    @DisplayName("同一会话不允许并发两场演出")
    void startRejectsSecondPerformanceForTheSameConversation() throws Exception {
        CountDownLatch running = new CountDownLatch(1);
        when(conversationPort.conversationOfOwned(CONV, USER)).thenReturn(conv("single"));
        when(roleplayService.generateSingleReplyHeadless(any(), anyLong(), eq(CHARACTER), eq(USER), any()))
                .thenAnswer(invocation -> {
                    running.countDown();
                    return true;
                });

        service.start(CONV, USER, null);
        assertTrue(running.await(3, TimeUnit.SECONDS), "第一场应当已经开始");

        BizException error = assertThrows(BizException.class, () -> service.start(CONV, USER, null));
        assertEquals(409, error.getCode());
        service.stop(CONV, USER);
        awaitTrue("演出结束", () -> !Boolean.TRUE.equals(service.status(CONV, USER).get("running")));
    }

    @Test
    @DisplayName("配置关闭时拒绝开始，而不是静默不演")
    void startRefusesWhenDisabled() {
        ReflectionTestUtils.setField(service, "enabled", false);
        when(conversationPort.conversationOfOwned(CONV, USER)).thenReturn(conv("single"));

        BizException error = assertThrows(BizException.class, () -> service.start(CONV, USER, null));

        assertTrue(error.getMessage().contains("关闭"), error.getMessage());
    }

    // ==================== fixtures ====================

    /** Waits for a condition, failing the case with the reason when the deadline passes. */
    private static void awaitTrue(String what, java.util.function.BooleanSupplier condition) {
        long deadline = System.currentTimeMillis() + 4000L;
        while (System.currentTimeMillis() < deadline) {
            if (condition.getAsBoolean()) {
                return;
            }
            try {
                Thread.sleep(20L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                fail(what + "：等待被中断");
            }
        }
        fail(what + "：4 秒内未成立");
    }

    /** Minimal conversation projection; only mode and id matter to the loop. */
    private static ConversationView conv(String mode) {
        return new ConversationView(CONV, 1L, USER, mode, "雨夜对话", "酒馆", null, "第 1 日 21:00",
                1, null, "active", null, LocalDateTime.now(), LocalDateTime.now(), LocalDateTime.now());
    }

    /** One active member, the character who keeps speaking. */
    private static ConversationMemberView member() {
        return new ConversationMemberView(11L, CONV, CHARACTER, "special", "林霜", LocalDateTime.now());
    }

    /** Historical row helper. */
    private static ConversationTurnView turn(Long id, String role, String type, String content) {
        return new ConversationTurnView(id, CONV, "user".equals(role) ? null : CHARACTER, role, type, content,
                null, "done", LocalDateTime.now());
    }
}
