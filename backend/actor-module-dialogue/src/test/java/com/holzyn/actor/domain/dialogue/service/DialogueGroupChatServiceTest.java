package com.holzyn.actor.domain.dialogue.service;

import com.holzyn.actor.shared.error.AiCallException;
import com.holzyn.actor.shared.port.AiGateway;
import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.domain.dialogue.entity.ActorDialogueMessage;
import com.holzyn.actor.domain.dialogue.entity.ActorDialogueSession;
import com.holzyn.actor.domain.dialogue.vo.DialogueGroupMemberVO;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import com.holzyn.actor.domain.dialogue.service.DialogueGroupService;
import com.holzyn.actor.domain.dialogue.service.DialogueMessageService;
import com.holzyn.actor.domain.dialogue.service.DialogueSessionService;

/**
 * Unit tests for group reply orchestration; the gateway is mocked, so no real call is made.
 *
 * Covers the streamed event order, later members seeing earlier replies, asleep members skipped and
 * the all-asleep fallback, the consecutive-speaker guard, the progress check, a member failing while
 * the round continues, an empty roster, non-group rejection, usage recording and the summary trigger.
 */
class DialogueGroupChatServiceTest {

    private DialogueSessionService sessionService;
    private DialogueMessageService messageService;
    private DialogueGroupService groupService;
    private DialogueContextAssembler assembler;
    private DialogueRelationService relationService;
    private CharacterQueryPort characterQueryPort;
    private AiGateway aiChatGateway;
    private DialogueGroupChatService service;

    @BeforeEach
    void setUp() {
        sessionService = mock(DialogueSessionService.class);
        messageService = mock(DialogueMessageService.class);
        groupService = mock(DialogueGroupService.class);
        assembler = mock(DialogueContextAssembler.class);
        relationService = mock(DialogueRelationService.class);
        characterQueryPort = mock(CharacterQueryPort.class);
        aiChatGateway = mock(AiGateway.class);
        service = new DialogueGroupChatService();
        ReflectionTestUtils.setField(service, "sessionService", sessionService);
        ReflectionTestUtils.setField(service, "messageService", messageService);
        ReflectionTestUtils.setField(service, "groupService", groupService);
        ReflectionTestUtils.setField(service, "assembler", assembler);
        ReflectionTestUtils.setField(service, "relationService", relationService);
        ReflectionTestUtils.setField(service, "characterQueryPort", characterQueryPort);
        ReflectionTestUtils.setField(service, "aiChatGateway", aiChatGateway);
        ReflectionTestUtils.setField(service, "promptCatalog", com.holzyn.actor.testsupport.DialogueTestFixtures.promptCatalog());
        ReflectionTestUtils.setField(service, "traceContextPort", com.holzyn.actor.testsupport.DialogueTestFixtures.traceContext());

        when(assembler.composeGroup(any(), any(), any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(new DialogueContextAssembler.ComposedContext("sys", "usr"));
        when(relationService.playerNameOf(1L)).thenReturn("阿岚");

        when(characterQueryPort.nameOf(1L)).thenReturn("沈守拙");
        // Ports are required at the injection point, so a hand-built instance supplies the world-dialog gate,
        // which reads as disabled and therefore leaves the plain group session path untouched.
        ReflectionTestUtils.setField(service, "dialogWorldService",
                org.mockito.Mockito.mock(com.holzyn.actor.shared.port.world.WorldDialogPort.class));
    }

    private ActorDialogueSession groupSession() {
        ActorDialogueSession s = new ActorDialogueSession();
        s.setId(7L);
        s.setProjectId(1L);
        s.setType("group");
        s.setLocationId(10L);
        s.setLocationName("村口");
        s.setFrozenSnapshotJson("{\"world_dynamics\":\"青禾村历 0420-05-15 06时00分\"}");
        return s;
    }

    private DialogueGroupMemberVO member(Long id, String ref, String name) {
        return new DialogueGroupMemberVO(id, 7L, ref, name, "present", LocalDateTime.now());
    }

    private ActorDialogueMessage msg(Long id, String role, String ref, String content) {
        ActorDialogueMessage m = new ActorDialogueMessage();
        m.setId(id);
        m.setSessionId(7L);
        m.setRole(role);
        m.setCharacterRef(ref);
        m.setContent(content);
        m.setSeq(id.intValue());
        return m;
    }

    /** SSE sink that keeps every event in order. */
    private static final class CaptureSink implements DialogueChatService.SseSink {
        final List<Map.Entry<String, Object>> events = new ArrayList<>();

        @Override
        public boolean send(String name, Object data) {
            events.add(Map.entry(name, data));
            return true;
        }
    }

    /** Streams one text per gateway call, in the given order. */
    private void streamSequence(String... texts) {
        int[] call = {0};
        doAnswer(inv -> {
            java.util.function.Consumer<String> onToken = inv.getArgument(4);
            String t = texts[Math.min(call[0], texts.length - 1)];
            call[0]++;
            onToken.accept(t);
            return null;
        }).when(aiChatGateway).chatCompletionStream(eq(1L), eq(1L), eq(null), any(), any(), any());
    }

    /** Standard roster: two members on stage, both awake. */
    private void stubTwoAwakeMembers() {
        when(groupService.members(1L, 7L))
                .thenReturn(List.of(member(1L, "npc:1", "沈守拙"), member(2L, "npc:2", "林听竹")));
        when(groupService.awakeMembers(1L, 7L))
                .thenReturn(List.of(member(1L, "npc:1", "沈守拙"), member(2L, "npc:2", "林听竹")));
    }

    @Test
    @SuppressWarnings("unchecked")
    void groupChatStreamsPlannedMembers() {
        when(messageService.appendUser(1L, 7L, "大家好")).thenReturn(msg(1L, "user", null, "大家好"));
        when(sessionService.require(1L, 7L)).thenReturn(groupSession());
        when(messageService.listEntities(1L, 7L)).thenReturn(List.of(msg(1L, "user", null, "大家好")));
        stubTwoAwakeMembers();
        streamSequence("诸位安好", "我也在");
        // Since the speaking order is shuffled, the assertions no longer bind who speaks first.
        when(messageService.appendGroup(any(), any(), any(), any(), any())).thenAnswer(inv ->
                msg(10L, "group", inv.getArgument(2), inv.getArgument(3)));

        CaptureSink sink = new CaptureSink();
        service.groupChat(1L, 1L, 7L, "大家好", sink);

        // Event order: meta, then one meta/token/done run per member, then done.
        assertEquals("meta", sink.events.get(0).getKey());
        assertEquals("group-member", sink.events.get(1).getKey());
        assertTrue(sink.events.stream().anyMatch(e -> "group-member-done".equals(e.getKey())
                && "npc:1".equals(((Map<?, ?>) e.getValue()).get("characterRef"))));
        assertTrue(sink.events.stream().anyMatch(e -> "group-member-done".equals(e.getKey())
                && "npc:2".equals(((Map<?, ?>) e.getValue()).get("characterRef"))));
        Map<String, Object> done = (Map<String, Object>) sink.events.get(sink.events.size() - 1).getValue();
        assertEquals("done", sink.events.get(sink.events.size() - 1).getKey());
        assertEquals(2, done.get("replied"));
        assertEquals(0, done.get("skipped"));
        assertEquals(0, done.get("failed"));
        org.mockito.Mockito.verify(messageService).appendGroup(eq(1L), eq(7L), eq("npc:1"),
                org.mockito.ArgumentMatchers.anyString(), eq(null));
        org.mockito.Mockito.verify(messageService).appendGroup(eq(1L), eq(7L), eq("npc:2"),
                org.mockito.ArgumentMatchers.anyString(), eq(null));
    }

    @Test
    @SuppressWarnings("unchecked")
    void groupChatPassesPreviousRepliesToNextMember() {
        when(messageService.appendUser(1L, 7L, "大家好")).thenReturn(msg(1L, "user", null, "大家好"));
        when(sessionService.require(1L, 7L)).thenReturn(groupSession());
        // History is the round's own player line, which is dropped, leaving it empty.
        when(messageService.listEntities(1L, 7L)).thenReturn(List.of(msg(1L, "user", null, "大家好")));
        stubTwoAwakeMembers();
        streamSequence("诸位安好", "我也在");
        when(messageService.appendGroup(any(), any(), any(), any(), any())).thenAnswer(inv ->
                msg(inv.getArgument(2).equals("npc:1") ? 10L : 11L, "group", inv.getArgument(2), inv.getArgument(3)));
        // Snapshot the history at call time: the running list is mutable and would only show its end state.
        List<List<String>> seen = new ArrayList<>();
        when(assembler.composeGroup(any(), any(), any(), any(), any(), any(), any(), any(), anyList(), any()))
                .thenAnswer(inv -> {
                    List<ActorDialogueMessage> h = inv.getArgument(8);
                    seen.add(h.stream().map(ActorDialogueMessage::getContent).toList());
                    return new DialogueContextAssembler.ComposedContext("sys", "usr");
                });

        CaptureSink sink = new CaptureSink();
        service.groupChat(1L, 1L, 7L, "大家好", sink);

        // The first member sees no history; the second sees the first reply and can answer it.
        assertEquals(2, seen.size());
        assertEquals(0, seen.get(0).size());
        assertEquals(1, seen.get(1).size());
        assertEquals("诸位安好", seen.get(1).get(0));
    }

    @Test
    void groupChatSkipsAsleepMember() {
        when(messageService.appendUser(1L, 7L, "大家好")).thenReturn(msg(1L, "user", null, "大家好"));
        when(sessionService.require(1L, 7L)).thenReturn(groupSession());
        when(messageService.listEntities(1L, 7L)).thenReturn(List.of(msg(1L, "user", null, "大家好")));
        // Two members on the roster but only np1 is awake; np2 is asleep.
        when(groupService.members(1L, 7L))
                .thenReturn(List.of(member(1L, "npc:1", "沈守拙"), member(2L, "npc:2", "林听竹")));
        when(groupService.awakeMembers(1L, 7L)).thenReturn(List.of(member(1L, "npc:1", "沈守拙")));
        streamSequence("好");
        when(messageService.appendGroup(any(), any(), any(), any(), any()))
                .thenReturn(msg(10L, "group", "npc:1", "好"));

        CaptureSink sink = new CaptureSink();
        service.groupChat(1L, 1L, 7L, "大家好", sink);

        Map<String, Object> done = (Map<String, Object>) sink.events.get(sink.events.size() - 1).getValue();
        assertEquals(1, done.get("replied"));
        verify(messageService).appendGroup(1L, 7L, "npc:1", "好", null);
        verify(messageService, never()).appendGroup(1L, 7L, "npc:2", "好", null);
    }

    @Test
    void groupChatStoresOneKindPerLine() {
        when(messageService.appendUser(1L, 7L, "大家好")).thenReturn(msg(1L, "user", null, "大家好"));
        when(sessionService.require(1L, 7L)).thenReturn(groupSession());
        when(messageService.listEntities(1L, 7L)).thenReturn(List.of(msg(1L, "user", null, "大家好")));
        when(groupService.members(1L, 7L)).thenReturn(List.of(member(1L, "npc:1", "沈守拙")));
        when(groupService.awakeMembers(1L, 7L)).thenReturn(List.of(member(1L, "npc:1", "沈守拙")));
        // Same shape as the single chat: a movement and the line arrive as one paragraph.
        streamSequence("（放下茶碗）我记下了。");
        when(messageService.appendGroup(any(), any(), any(), any(), any()))
                .thenReturn(msg(10L, "group", "npc:1", "x"));

        service.groupChat(1L, 1L, 7L, "大家好", new CaptureSink());

        verify(messageService).appendGroup(eq(1L), eq(7L), eq("npc:1"),
                eq("（放下茶碗）\n我记下了。"), eq(null));
    }

    @Test
    void groupChatFallsBackToAllMembersWhenAllAsleep() {
        when(messageService.appendUser(1L, 7L, "大家好")).thenReturn(msg(1L, "user", null, "大家好"));
        when(sessionService.require(1L, 7L)).thenReturn(groupSession());
        when(messageService.listEntities(1L, 7L)).thenReturn(List.of(msg(1L, "user", null, "大家好")));
        when(groupService.members(1L, 7L))
                .thenReturn(List.of(member(1L, "npc:1", "沈守拙"), member(2L, "npc:2", "林听竹")));
        when(groupService.awakeMembers(1L, 7L)).thenReturn(List.of());
        streamSequence("好", "也");
        when(messageService.appendGroup(any(), any(), any(), any(), any())).thenAnswer(inv ->
                msg(inv.getArgument(2).equals("npc:1") ? 10L : 11L, "group", inv.getArgument(2), inv.getArgument(3)));

        CaptureSink sink = new CaptureSink();
        service.groupChat(1L, 1L, 7L, "大家好", sink);

        Map<String, Object> done = (Map<String, Object>) sink.events.get(sink.events.size() - 1).getValue();
        assertEquals(2, done.get("replied"));
    }

    @Test
    void groupChatSkipsConsecutiveSameSpeaker() {
        when(messageService.appendUser(1L, 7L, "大家好")).thenReturn(msg(1L, "user", null, "大家好"));
        when(sessionService.require(1L, 7L)).thenReturn(groupSession());
        // History ends with npc:1 after the player line is dropped, so the guard skips that member.
        when(messageService.listEntities(1L, 7L))
                .thenReturn(List.of(msg(1L, "group", "npc:1", "之前说的"), msg(2L, "user", null, "大家好")));
        when(groupService.members(1L, 7L)).thenReturn(List.of(member(1L, "npc:1", "沈守拙")));
        when(groupService.awakeMembers(1L, 7L)).thenReturn(List.of(member(1L, "npc:1", "沈守拙")));

        CaptureSink sink = new CaptureSink();
        service.groupChat(1L, 1L, 7L, "大家好", sink);

        Map<String, Object> done = (Map<String, Object>) sink.events.get(sink.events.size() - 1).getValue();
        assertEquals(0, done.get("replied"));
        assertEquals(1, done.get("skipped"));
        verify(aiChatGateway, never()).chatCompletionStream(any(), any(), any(), any(), any(), any());
        verify(messageService, never()).appendGroup(any(), any(), any(), any(), any());
    }

    @Test
    void groupChatNearDuplicateSkipped() {
        when(messageService.appendUser(1L, 7L, "大家好")).thenReturn(msg(1L, "user", null, "大家好"));
        when(sessionService.require(1L, 7L)).thenReturn(groupSession());
        // The last group line already holds what this member is about to generate.
        when(messageService.listEntities(1L, 7L))
                .thenReturn(List.of(msg(1L, "group", "npc:2", "今日风大，不宜出门"), msg(2L, "user", null, "大家好")));
        when(groupService.members(1L, 7L)).thenReturn(List.of(member(1L, "npc:1", "沈守拙")));
        when(groupService.awakeMembers(1L, 7L)).thenReturn(List.of(member(1L, "npc:1", "沈守拙")));
        // The generated reply repeats the previous line verbatim.
        streamSequence("今日风大，不宜出门");

        CaptureSink sink = new CaptureSink();
        service.groupChat(1L, 1L, 7L, "大家好", sink);

        Map<String, Object> done = (Map<String, Object>) sink.events.get(sink.events.size() - 1).getValue();
        assertEquals(0, done.get("replied"));
        assertEquals(1, done.get("skipped"));
        verify(messageService, never()).appendGroup(any(), any(), any(), any(), any());
    }

    @Test
    void groupChatMemberFailureContinuesRound() {
        when(messageService.appendUser(1L, 7L, "大家好")).thenReturn(msg(1L, "user", null, "大家好"));
        when(sessionService.require(1L, 7L)).thenReturn(groupSession());
        when(messageService.listEntities(1L, 7L)).thenReturn(List.of(msg(1L, "user", null, "大家好")));
        stubTwoAwakeMembers();
        // The first member fails and reports its own error; the second answers and the round continues.
        doThrow(new AiCallException("网关超时"))
                .doAnswer(inv -> {
                    java.util.function.Consumer<String> onToken = inv.getArgument(4);
                    onToken.accept("我接一句");
                    return null;
                }).when(aiChatGateway).chatCompletionStream(eq(1L), eq(1L), eq(null), any(), any(), any());
        when(messageService.appendGroup(any(), any(), any(), any(), any()))
                .thenReturn(msg(11L, "group", "npc:2", "我接一句"));

        CaptureSink sink = new CaptureSink();
        service.groupChat(1L, 1L, 7L, "大家好", sink);

        // A member failure is reported as group-member-error with its ref, never as a terminal error.
        assertTrue(sink.events.stream().anyMatch(e -> "group-member-error".equals(e.getKey())
                && ((Map<?, ?>) e.getValue()).get("memberRef") != null));
        Map<String, Object> done = (Map<String, Object>) sink.events.get(sink.events.size() - 1).getValue();
        assertEquals(1, done.get("replied"));
        assertEquals(1, done.get("failed"));
        verify(messageService, times(1)).appendGroup(eq(1L), eq(7L), org.mockito.ArgumentMatchers.anyString(),
                eq("我接一句"), eq(null));
    }

    @Test
    void groupChatEmptyRosterSendsError() {
        when(messageService.appendUser(1L, 7L, "大家好")).thenReturn(msg(1L, "user", null, "大家好"));
        when(sessionService.require(1L, 7L)).thenReturn(groupSession());
        when(messageService.listEntities(1L, 7L)).thenReturn(List.of(msg(1L, "user", null, "大家好")));
        when(groupService.members(1L, 7L)).thenReturn(List.of());
        when(groupService.awakeMembers(1L, 7L)).thenReturn(List.of());

        CaptureSink sink = new CaptureSink();
        service.groupChat(1L, 1L, 7L, "大家好", sink);

        Map<String, Object> error = (Map<String, Object>) sink.events.get(0).getValue();
        assertEquals("error", sink.events.get(0).getKey());
        assertTrue(String.valueOf(error.get("message")).contains("还没有成员"));
        verify(aiChatGateway, never()).chatCompletionStream(any(), any(), any(), any(), any(), any());
    }

    @Test
    void groupChatRejectsNonGroupSession() {
        ActorDialogueSession single = new ActorDialogueSession();
        single.setId(7L);
        single.setProjectId(1L);
        single.setType("single");
        when(sessionService.require(1L, 7L)).thenReturn(single);

        CaptureSink sink = new CaptureSink();
        BizException e = assertThrows(BizException.class, () -> service.groupChat(1L, 1L, 7L, "你好", sink));
        assertTrue(e.getMessage().contains("仅群聊会话"));
        verify(messageService, never()).appendUser(any(), any(), any());
    }

    @Test
    void groupChatRecordsUsageSceneGroupChat() throws Exception {
        when(messageService.appendUser(1L, 7L, "大家好")).thenReturn(msg(1L, "user", null, "大家好"));
        when(sessionService.require(1L, 7L)).thenReturn(groupSession());
        when(messageService.listEntities(1L, 7L)).thenReturn(List.of(msg(1L, "user", null, "大家好")));
        stubTwoAwakeMembers();
        streamSequence("好", "也");
        when(messageService.appendGroup(any(), any(), any(), any(), any())).thenAnswer(inv ->
                msg(inv.getArgument(2).equals("npc:1") ? 10L : 11L, "group", inv.getArgument(2), inv.getArgument(3)));
        com.holzyn.actor.shared.port.UsageMeter usageLogService =
                mock(com.holzyn.actor.shared.port.UsageMeter.class);
        ReflectionTestUtils.setField(service, "usageLogService", usageLogService);

        CaptureSink sink = new CaptureSink();
        service.groupChat(1L, 1L, 7L, "大家好", sink);

        verify(usageLogService, times(2)).record(org.mockito.ArgumentMatchers.argThat(r ->
                r != null && DialogueGroupChatService.SCENE_USAGE_GROUP.equals(r.scene())));
    }

    @Test
    void groupChatTriggersSummaryAfterRound() {
        when(messageService.appendUser(1L, 7L, "大家好")).thenReturn(msg(1L, "user", null, "大家好"));
        when(sessionService.require(1L, 7L)).thenReturn(groupSession());
        when(messageService.listEntities(1L, 7L)).thenReturn(List.of(msg(1L, "user", null, "大家好")));
        stubTwoAwakeMembers();
        streamSequence("好", "也");
        when(messageService.appendGroup(any(), any(), any(), any(), any())).thenAnswer(inv ->
                msg(inv.getArgument(2).equals("npc:1") ? 10L : 11L, "group", inv.getArgument(2), inv.getArgument(3)));
        DialogueSummaryService summaryService = mock(DialogueSummaryService.class);
        ReflectionTestUtils.setField(service, "summaryService", summaryService);

        CaptureSink sink = new CaptureSink();
        service.groupChat(1L, 1L, 7L, "大家好", sink);

        verify(summaryService).maybeSummarize(1L, 1L, 7L);
    }

    @Test
    void groupChatUsageFailureIsSwallowed() {
        when(messageService.appendUser(1L, 7L, "大家好")).thenReturn(msg(1L, "user", null, "大家好"));
        when(sessionService.require(1L, 7L)).thenReturn(groupSession());
        when(messageService.listEntities(1L, 7L)).thenReturn(List.of(msg(1L, "user", null, "大家好")));
        when(groupService.members(1L, 7L)).thenReturn(List.of(member(1L, "npc:1", "沈守拙")));
        when(groupService.awakeMembers(1L, 7L)).thenReturn(List.of(member(1L, "npc:1", "沈守拙")));
        streamSequence("好");
        when(messageService.appendGroup(any(), any(), any(), any(), any()))
                .thenReturn(msg(10L, "group", "npc:1", "好"));
        com.holzyn.actor.shared.port.UsageMeter usageLogService =
                mock(com.holzyn.actor.shared.port.UsageMeter.class);
        org.mockito.Mockito.doThrow(new RuntimeException("写库失败"))
                .when(usageLogService).record(any());
        ReflectionTestUtils.setField(service, "usageLogService", usageLogService);

        CaptureSink sink = new CaptureSink();
        service.groupChat(1L, 1L, 7L, "大家好", sink);

        // A failed usage write never blocks the round: the closing done still arrives.
        assertEquals("done", sink.events.get(sink.events.size() - 1).getKey());
    }

    // ==================== speaking plan and echo pruning ====================

    @Test
    void planRoundPutsAddressedMemberFirst() {
        // Naming a member forces that member to speak, and to speak first.
        List<DialogueGroupMemberVO> roster = List.of(
                member(1L, "npc:1", "沈守拙"), member(2L, "npc:2", "林听竹"),
                member(3L, "npc:3", "周小翠"), member(4L, "npc:4", "周先生"));
        List<DialogueGroupMemberVO> plan = service.planRound(roster, List.of(), "周先生，你说说看");
        assertTrue(plan.size() >= 2 && plan.size() <= DialogueGroupChatService.MAX_REPLIES_PER_ROUND);
        assertEquals("npc:4", plan.get(0).characterRef());
    }

    @Test
    void planRoundVariesOrderAndCanLeaveSomeoneOut() {
        // A table of four no longer takes turns in a fixed order, so rounds must differ and may drop someone.
        List<DialogueGroupMemberVO> roster = List.of(
                member(1L, "npc:1", "沈守拙"), member(2L, "npc:2", "林听竹"),
                member(3L, "npc:3", "周小翠"), member(4L, "npc:4", "周先生"));
        java.util.Set<String> orders = new java.util.HashSet<>();
        java.util.Set<Integer> sizes = new java.util.HashSet<>();
        for (int i = 0; i < 40; i++) {
            // Each round has a different player line, and the seed derives from it.
            List<DialogueGroupMemberVO> plan = service.planRound(roster, List.of(), "第" + i + "句：大家今天忙吗");
            orders.add(plan.stream().map(DialogueGroupMemberVO::characterRef).collect(java.util.stream.Collectors.joining(",")));
            sizes.add(plan.size());
        }
        assertTrue(orders.size() > 1, "发言序列不应恒定（节拍器），实测唯一序列=" + orders.size());
        assertTrue(sizes.size() > 1 || sizes.contains(3), "发言人数应有抖动，实测=" + sizes);
        assertTrue(sizes.stream().allMatch(s -> s >= 2 && s <= 4), "人数应在 2~4 之间，实测=" + sizes);
    }

    @Test
    void cleanReplyStripsCopiedSentence() {
        // A clause of twelve or more characters copied from the other speaker is cut; the rest stays.
        List<ActorDialogueMessage> running = List.of(
                msg(1L, "group", "npc:2", "你给我捎句话给大牛，让他明早把船撑到河埠头来等我"));
        String out = service.cleanReply("行，我记下了。你给我捎句话给大牛，让他明早把船撑到河埠头来等我。",
                running, member(1L, "npc:1", "沈守拙"));
        assertFalse(out.contains("河埠头"));
        assertTrue(out.contains("行，我记下了"));
    }

    @Test
    void cleanReplyDropsWholeReplyWhenAllCopied() {
        List<ActorDialogueMessage> running = List.of(
                msg(1L, "group", "npc:2", "你给我捎句话给大牛，让他明早把船撑到河埠头来等我"));
        String out = service.cleanReply("你给我捎句话给大牛，让他明早把船撑到河埠头来等我。",
                running, member(1L, "npc:1", "沈守拙"));
        assertEquals("", out, "a reply made only of another speaker's words leaves nothing to say");
    }

    @Test
    void cleanReplyStripsPlayerLineEcho() {
        // Characters tend to open by repeating the player's line and then adding one of their own.
        String playerLine = "几位都在啊，今儿这雨下得怪。";
        String out = service.cleanReply("几位都在啊，今儿这雨下得怪。闷了一整日，这会儿倒淋得人心里发慌。",
                List.of(), member(1L, "npc:1", "沈守拙"), playerLine);
        assertFalse(out.contains("几位都在啊"), "the player's line must not be repeated verbatim");
        assertTrue(out.contains("闷了一整日"));
    }

    @Test
    void cleanReplyDropsEchoedPromptLabel() {
        // Real failure: the model echoed the prompt marker and the reply reached the player as an
        // empty bubble reading "【This turn】". A label is scaffolding, not the character's line.
        String out = service.cleanReply(
                "Rain's heavy enough already. [This turn]",
                List.of(), member(1L, "npc:1", "Geoffrey"));
        assertFalse(out.contains("This turn"), "the prompt label must not survive cleaning: " + out);
        assertTrue(out.contains("Rain's heavy enough already"), "the spoken line stays: " + out);
    }

    @Test
    void cleanReplyDropsReplyThatIsOnlyAPromptLabel() {
        String out = service.cleanReply("[This turn]", List.of(), member(1L, "npc:1", "Geoffrey"));
        assertEquals("", out, "a marker-only answer leaves no line to store: " + out);
    }

    @Test
    void withoutPromptMarkersLeavesCleanReplyUntouched() {
        String text = "（sets down the jug）The brook's run high since midnight.";
        assertEquals(text, DialogueGroupChatService.withoutPromptMarkers(text),
                "already-clean replies must keep their exact shape so no replace event is sent");
    }
}
