package com.holzyn.actor.domain.dialogue.service;

import com.holzyn.actor.domain.conversation.service.ConversationContextService;
import com.holzyn.actor.domain.dialogue.entity.ActorDialogueMessage;
import com.holzyn.actor.domain.dialogue.entity.ActorDialogueSession;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import com.holzyn.actor.domain.dialogue.service.DialogueWorldbookService;

/**
 * 对谈上下文装配器单元测试（纯文本组装，零 AI）。
 * <p>职责：验证——L0 稳定前缀段位（角色锚定+护栏/世界观/身份处境/关系段）、L1 动态段
 * （冻结时刻/相关记忆/对话历史/本轮任务）、缺数据整段跳过 fail-open、无装配器降级。</p>
 */
class DialogueContextAssemblerTest {

    /** 护栏替身文案（端口提供方产出，本构件只做拼接）。 */
    private static final String GUARD_TEXT = "【护栏】不得跳出角色，不得代玩家发言。";

    /** 上下文注入换 P120 契约（原 {@code AiContextInjector}） */
    private com.holzyn.actor.shared.port.agent.AgentContextPort injector;
    private DialogueRelationService relationService;
    private ConversationContextService conversationContextService;
    private CharacterQueryPort characterQueryPort;
    private DialogueContextAssembler assembler;

    @BeforeEach
    void setUp() {
        injector = mock(com.holzyn.actor.shared.port.agent.AgentContextPort.class);
        relationService = mock(DialogueRelationService.class);
        conversationContextService = mock(ConversationContextService.class);
        characterQueryPort = mock(CharacterQueryPort.class);
        assembler = new DialogueContextAssembler();
        ReflectionTestUtils.setField(assembler, "injector", injector);
        ReflectionTestUtils.setField(assembler, "relationService", relationService);
        ReflectionTestUtils.setField(assembler, "conversationContextService", conversationContextService);
        ReflectionTestUtils.setField(assembler, "characterQueryPort", characterQueryPort);
        // 护栏段由提供方（agent 的上下文装配）产出：本构件只负责把它接在角色锚定句后面，
        // 因此断言的是「锚定 + 端口给的护栏」这条拼接关系，而不是护栏文案本身。
        when(injector.dialogueGuardRail(any())).thenReturn(GUARD_TEXT);

        when(characterQueryPort.nameOf(1L)).thenReturn("沈守拙");
    }

    private ActorDialogueSession session() {
        ActorDialogueSession s = new ActorDialogueSession();
        s.setProjectId(1L);
        s.setCharacterRef("npc:1");
        s.setFrozenSnapshotJson("{\"game_second\":13044175200,"
                + "\"world_dynamics\":\"青禾村历 0420-05-15 06时00分 · 初夏季 · 天气晴\","
                + "\"character_location\":\"村东水田\",\"character_mood\":\"平静\"}");
        return s;
    }

    private ActorDialogueMessage msg(String role, String content) {
        ActorDialogueMessage m = new ActorDialogueMessage();
        m.setRole(role);
        m.setContent(content);
        return m;
    }

    @Test
    void stableSystemContainsL0Segments() {
        when(injector.worldBrief(1L)).thenReturn("这是世界观");
        when(injector.characterCard(1L, "npc:1")).thenReturn("这是角色卡");
        when(relationService.playerNameOf(1L)).thenReturn("阿岚");
        when(relationService.relationSegmentOf(1L, "npc:1", "阿岚")).thenReturn("【与阿岚的关系】好感 60");
        String system = assembler.stableSystem(1L, "npc:1", "沈守拙", "阿岚");
        assertTrue(system.contains("沈守拙"));
        assertTrue(system.contains("[World setting]"));
        assertTrue(system.contains("这是世界观"));
        assertTrue(system.contains("[Who I am and where I stand]"));
        assertTrue(system.contains("这是角色卡"));
        assertTrue(system.contains("【与阿岚的关系】"));
    }

    @Test
    void stableSystemSkipsEmptySegments() {
        when(injector.worldBrief(1L)).thenReturn("");
        when(injector.characterCard(1L, "npc:1")).thenReturn("");
        when(relationService.relationSegmentOf(1L, "npc:1", "阿岚")).thenReturn("");
        String system = assembler.stableSystem(1L, "npc:1", "沈守拙", "阿岚");
        // 只有角色锚定段，世界观/身份/关系段整段跳过
        assertTrue(system.contains("沈守拙"));
        assertFalse(system.contains("[World setting]"));
        assertFalse(system.contains("[Who I am and where I stand]"));
    }

    @Test
    void stableSystemContainsPlayerPersonaSegment() {
        when(injector.worldBrief(1L)).thenReturn("这是世界观");
        when(relationService.playerNameOf(1L)).thenReturn("阿岚");
        when(relationService.playerPersonaSegmentOf(1L, "阿岚")).thenReturn("【关于阿岚】身份：旅行编辑，说话风格：慢条斯理");
        String system = assembler.stableSystem(1L, "npc:1", "沈守拙", "阿岚");
        assertTrue(system.contains("【关于阿岚】"));
        assertTrue(system.contains("身份：旅行编辑"));
        assertTrue(system.contains("说话风格：慢条斯理"));
    }

    @Test
    void stableSystemSkipsEmptyPlayerPersona() {
        when(relationService.playerPersonaSegmentOf(1L, "阿岚")).thenReturn("");
        String system = assembler.stableSystem(1L, "npc:1", "沈守拙", "阿岚");
        assertFalse(system.contains("【关于阿岚】"));
    }

    @Test
    void stableSystemStillAnchorsWithEmptyContext() {
        ReflectionTestUtils.setField(assembler, "injector",
                mock(com.holzyn.actor.shared.port.agent.AgentContextPort.class));
        ReflectionTestUtils.setField(assembler, "relationService", mock(DialogueRelationService.class));
        ReflectionTestUtils.setField(assembler, "characterQueryPort", mock(CharacterQueryPort.class));
        String system = assembler.stableSystem(1L, "npc:1", "沈守拙", "阿岚");
        assertTrue(system.contains("沈守拙"));
    }

    @Test
    void composeSingleBuildsL1Segments() {
        when(injector.worldBrief(1L)).thenReturn("世界观");
        when(relationService.playerNameOf(1L)).thenReturn("阿岚");
        when(conversationContextService.buildContextByRef(anyLong(), anyLong(), anyString(), anyString(), anyList()))
                .thenReturn("【长期记忆】相关记忆");
        List<ActorDialogueMessage> history = List.of(msg("user", "你好"), msg("assistant", "你好呀"));
        DialogueContextAssembler.ComposedContext ctx = assembler.composeSingle(1L, 1L, session(), "今天天气不错", history);
        assertTrue(ctx.system().contains("[World setting]"));
        assertTrue(ctx.user().contains("【Frozen moment】"));
        assertTrue(ctx.user().contains("青禾村历"));
        assertTrue(ctx.user().contains("【长期记忆】相关记忆"));
        assertTrue(ctx.user().contains("[Conversation so far]"));
        assertTrue(ctx.user().contains("阿岚: 你好"));
        assertTrue(ctx.user().contains("沈守拙: 你好呀"));
        assertTrue(ctx.user().contains("[This turn]"));
        assertTrue(ctx.user().contains("今天天气不错"));
    }

    @Test
    void composeSingleCarriesSpeechHabitRules() {
        DialogueContextAssembler.ComposedContext ctx = assembler.composeSingle(1L, 1L, session(), "在吗", List.of());
        assertTrue(ctx.user().contains("[Speech habits]"), "任务段应带语言卫生约束");
        assertTrue(ctx.user().contains("Never number your turns"), "禁轮次编号");
        assertTrue(ctx.user().contains("At most one dialect word"), "口音配额");
    }

    @Test
    void composeSingleNamesRepeatedSentences() {
        List<ActorDialogueMessage> history = List.of(
                msg("assistant", "铜钱布袋压在身下，硬邦邦地硌着。"),
                msg("assistant", "铜钱布袋压在身下硌得慌，短褂还在树根上。"));
        DialogueContextAssembler.ComposedContext ctx = assembler.composeSingle(1L, 1L, session(), "在吗", history);
        assertTrue(ctx.user().contains("[Do not reuse]"), "检出复读时应提示已用过的词");
        assertTrue(ctx.user().contains("铜钱布袋压在身下"), "应点名重复片段");
    }

    @Test
    void composeGroupCarriesSpeechHabitRules() {
        when(characterQueryPort.nameOf(2L)).thenReturn("林听竹");
        when(relationService.playerNameOf(1L)).thenReturn("阿岚");
        DialogueContextAssembler.ComposedContext ctx = assembler.composeGroup(1L, 1L, groupSession(),
                "npc:1", "沈守拙", "阿岚", List.of("沈守拙", "林听竹"), "在吗", List.of());
        assertTrue(ctx.user().contains("[Speech habits]"), "群聊任务段应带语言卫生约束");
        assertTrue(ctx.user().contains("at your own sentence length"), "句长交还档案");
        assertFalse(ctx.user().contains("fifteen to fifty"), "不得再用固定字数区间");
    }

    @Test
    void composeSingleEndsWithTheLineFormat() {
        DialogueContextAssembler.ComposedContext ctx = assembler.composeSingle(1L, 1L, session(), "在吗", List.of());
        // The format block closes the turn message, which is where instructions carry the most weight.
        assertTrue(ctx.user().trim().endsWith(com.holzyn.actor.shared.util.DialogueFormat.rules()),
                "格式段必须落在触发消息末尾：" + ctx.user());
    }

    @Test
    void formatBlockFollowsTheWorldLanguage() {
        // An English world must not be told to wrap its asides in full-width brackets: the example is
        // what the model copies, and the save path then keeps whatever shape it was told to use.
        com.holzyn.actor.shared.port.world.WorldSettingPort port =
                org.mockito.Mockito.mock(com.holzyn.actor.shared.port.world.WorldSettingPort.class);
        when(port.contentLanguage(1L)).thenReturn(com.holzyn.actor.shared.view.ContentLanguage.EN_US);
        assembler.setWorldSettingPort(port);

        DialogueContextAssembler.ComposedContext ctx = assembler.composeSingle(1L, 1L, session(), "在吗", List.of());

        assertTrue(ctx.user().contains("(sets the bowl down)"), "英文世界的动作示例用半角括号：" + ctx.user());
        assertFalse(ctx.user().contains("（sets the bowl down）"), "英文世界不得出现全角示例");
    }

    @Test
    void frozenContextParsesSnapshot() {
        DialogueContextAssembler.ComposedContext ctx = assembler.composeSingle(1L, 1L, session(), "在吗", List.of());
        assertTrue(ctx.user().contains("【Frozen moment】"));
        assertTrue(ctx.user().contains("青禾村历 0420-05-15"));
        assertTrue(ctx.user().contains("you are at 村东水田"));
        assertTrue(ctx.user().contains("mood: 平静"));
    }

    @Test
    void frozenContextFallsBackToLiveWhenSnapshotMissing() {
        ActorDialogueSession s = session();
        s.setFrozenSnapshotJson(null);
        when(injector.worldDynamicsLine(1L)).thenReturn("青禾村历 0420-05-16 · 初夏季 · 天气晴");
        DialogueContextAssembler.ComposedContext ctx = assembler.composeSingle(1L, 1L, s, "在吗", List.of());
        assertTrue(ctx.user().contains("【Frozen moment】"));
        assertTrue(ctx.user().contains("0420-05-16"));
    }

    @Test
    void memoryContextMissingServiceSkips() {
        ReflectionTestUtils.setField(assembler, "conversationContextService", null);
        DialogueContextAssembler.ComposedContext ctx = assembler.composeSingle(1L, 1L, session(), "在吗", List.of());
        assertFalse(ctx.user().contains("【长期记忆】"));
        // 其余段仍在
        assertTrue(ctx.user().contains("【Frozen moment】"));
        assertTrue(ctx.user().contains("[This turn]"));
    }

    @Test
    void historyExcludesBlankAndLabelsSpeakers() {
        when(relationService.playerNameOf(1L)).thenReturn("阿岚");
        List<ActorDialogueMessage> history = List.of(msg("user", "  "), msg("user", "第一条"), msg("assistant", ""));
        DialogueContextAssembler.ComposedContext ctx = assembler.composeSingle(1L, 1L, session(), "现在", history);
        assertTrue(ctx.user().contains("[Conversation so far]"));
        assertTrue(ctx.user().contains("阿岚: 第一条"));
        // Blank lines are dropped, so the speaker label appears exactly once.
        assertEquals(1, countOccurrences(ctx.user(), "阿岚: "));
    }

    @Test
    void historyLongLineIsClipped() {
        // 第 61 轮冒烟抓修·上下文压缩：超长单条历史裁剪到 160 字并标注省略（不再全文注入）
        when(relationService.playerNameOf(1L)).thenReturn("阿岚");
        String longReply = "甲乙".repeat(180); // 360 字，远超 160 上限（尾部「乙」可区分）
        List<ActorDialogueMessage> history = List.of(msg("user", "你好"), msg("assistant", longReply));
        DialogueContextAssembler.ComposedContext ctx = assembler.composeSingle(1L, 1L, session(), "现在", history);
        String hist = ctx.user();
        assertTrue(hist.contains("... (earlier text truncated)"), "超长历史应被裁剪并标注省略");
        assertTrue(hist.contains("甲乙".repeat(80)), "裁剪后保留前 160 字");
        assertFalse(hist.contains("甲乙".repeat(160)), "超长尾部不应整体注入");
    }

    /** 统计子串出现次数（断言辅助）。 */
    private static int countOccurrences(String s, String needle) {
        int count = 0;
        int idx = 0;
        while ((idx = s.indexOf(needle, idx)) >= 0) {
            count++;
            idx += needle.length();
        }
        return count;
    }

    @Test
    void greetingPromptContainsSceneNotMemory() {
        when(relationService.playerNameOf(1L)).thenReturn("阿岚");
        String prompt = assembler.greetingPrompt(1L, session(), "沈守拙", "阿岚");
        assertTrue(prompt.contains("【Frozen moment】"));
        assertTrue(prompt.contains("[Scene]"));
        assertTrue(prompt.contains("opening line"));
        assertFalse(prompt.contains("[Conversation so far]"));
        assertFalse(prompt.contains("[This turn]"));
    }

    // ====================：世界书 / 摘要 / 作者注释 ====================

    @Test
    void worldbookSegmentInjectedWhenKeywordHits() {
        DialogueWorldbookService wb = mock(DialogueWorldbookService.class);
        ReflectionTestUtils.setField(assembler, "worldbookService", wb);
        ActorDialogueSession s = session();
        s.setId(7L);
        when(wb.worldbookContext(eq(7L), anyList(), any()))
                .thenReturn("【Worldbook entry】\n- [keyword \"灵脉\"] 灵脉是青禾村的灵气源头");
        when(relationService.playerNameOf(1L)).thenReturn("阿岚");
        DialogueContextAssembler.ComposedContext ctx =
                assembler.composeSingle(1L, 1L, s, "灵脉在哪", List.of(msg("user", "灵脉在哪")));
        assertTrue(ctx.user().contains("【Worldbook entry】"));
        assertTrue(ctx.user().contains("[keyword \"灵脉\"]"));
    }

    @Test
    void worldbookSkippedWhenNoHitsOrServiceNull() {
        ActorDialogueSession s = session();
        s.setId(7L);
        DialogueContextAssembler.ComposedContext ctx =
                assembler.composeSingle(1L, 1L, s, "灵脉在哪", List.of(msg("user", "灵脉在哪")));
        assertFalse(ctx.user().contains("【Worldbook entry】"));
    }

    @Test
    void historyPrependsSummaryWhenPresent() {
        ActorDialogueSession s = session();
        s.setSummary("前情摘要：去过村东水田，答应帮忙收麦");
        when(relationService.playerNameOf(1L)).thenReturn("阿岚");
        List<ActorDialogueMessage> history = List.of(msg("user", "你好"), msg("assistant", "早"));
        DialogueContextAssembler.ComposedContext ctx = assembler.composeSingle(1L, 1L, s, "现在", history);
        assertTrue(ctx.user().contains("【Dialogue so far】前情摘要：去过村东水田，答应帮忙收麦"));
        assertTrue(ctx.user().contains("阿岚: 你好"));
    }

    @Test
    void authorNoteDepth0PrependsToSystem() {
        ActorDialogueSession s = session();
        s.setAuthorNote("本次对话氛围偏轻松");
        s.setAuthorNoteDepth(0);
        s.setAuthorNoteFrequency(1);
        when(relationService.playerNameOf(1L)).thenReturn("阿岚");
        DialogueContextAssembler.ComposedContext ctx = assembler.composeSingle(1L, 1L, s, "嗨", List.of());
        assertTrue(ctx.system().startsWith("【Author note】本次对话氛围偏轻松"));
        assertTrue(ctx.system().contains("沈守拙"));
    }

    @Test
    void authorNoteDepth1AppendsToSystem() {
        ActorDialogueSession s = session();
        s.setAuthorNote("保持古风说话方式");
        s.setAuthorNoteDepth(1);
        s.setAuthorNoteFrequency(1);
        when(relationService.playerNameOf(1L)).thenReturn("阿岚");
        DialogueContextAssembler.ComposedContext ctx = assembler.composeSingle(1L, 1L, s, "嗨", List.of());
        assertTrue(ctx.system().endsWith("【Author note】保持古风说话方式"));
    }

    @Test
    void authorNoteDepth2PrependsToUser() {
        ActorDialogueSession s = session();
        s.setAuthorNote("引导走向离别话题");
        s.setAuthorNoteDepth(2);
        s.setAuthorNoteFrequency(1);
        DialogueContextAssembler.ComposedContext ctx = assembler.composeSingle(1L, 1L, s, "嗨", List.of());
        assertTrue(ctx.user().startsWith("【Author note】引导走向离别话题"));
        assertFalse(ctx.system().contains("【Author note】"));
    }

    @Test
    void authorNoteFrequencyGateControlsInjection() {
        ActorDialogueSession s = session();
        s.setAuthorNote("每三条注入一次");
        s.setAuthorNoteDepth(1);
        s.setAuthorNoteFrequency(3);
        when(relationService.playerNameOf(1L)).thenReturn("阿岚");
        // 2 条历史：2%3=2 → 不注入
        DialogueContextAssembler.ComposedContext ctx = assembler.composeSingle(1L, 1L, s, "嗨",
                List.of(msg("user", "a"), msg("assistant", "b")));
        assertFalse(ctx.system().contains("【Author note】"));
        // 3 条历史：3%3=0 → 注入
        DialogueContextAssembler.ComposedContext ctx2 = assembler.composeSingle(1L, 1L, s, "嗨",
                List.of(msg("user", "a"), msg("assistant", "b"), msg("user", "c")));
        assertTrue(ctx2.system().contains("【Author note】每三条注入一次"));
    }

    @Test
    void authorNoteBlankSkipsEverywhere() {
        ActorDialogueSession s = session();
        s.setAuthorNote("   ");
        s.setAuthorNoteFrequency(1);
        DialogueContextAssembler.ComposedContext ctx = assembler.composeSingle(1L, 1L, s, "嗨", List.of());
        assertFalse(ctx.system().contains("【Author note】"));
        assertFalse(ctx.user().contains("【Author note】"));
    }

    @Test
    void authorNoteSegmentRespectsFrequencyAndDefaults() {
        ActorDialogueSession s = session();
        s.setAuthorNote("注");
        s.setAuthorNoteFrequency(2);
        assertEquals("【Author note】注", assembler.authorNoteSegment(s, 4));
        assertEquals("", assembler.authorNoteSegment(s, 3));
        // null/<=0 = 恒注入
        s.setAuthorNoteFrequency(null);
        assertEquals("【Author note】注", assembler.authorNoteSegment(s, 0));
        s.setAuthorNoteFrequency(0);
        assertEquals("【Author note】注", assembler.authorNoteSegment(s, 5));
    }

    @Test
    void withSystemAuthorNotePlacesByDepth() {
        ActorDialogueSession s = session();
        s.setAuthorNote("注");
        s.setAuthorNoteDepth(0);
        s.setAuthorNoteFrequency(1);
        assertEquals("【Author note】注\n\n原system", assembler.withSystemAuthorNote("原system", s, 0));
        s.setAuthorNoteDepth(1);
        assertEquals("原system\n\n【Author note】注", assembler.withSystemAuthorNote("原system", s, 0));
        // depth 2 不入 system（调用方并入 user）
        s.setAuthorNoteDepth(2);
        assertEquals("原system", assembler.withSystemAuthorNote("原system", s, 0));
        // 无作者注释 → 原样
        s.setAuthorNote(" ");
        assertEquals("原system", assembler.withSystemAuthorNote("原system", s, 0));
    }

    // ====================：群聊上下文（composeGroup） ====================

    private ActorDialogueSession groupSession() {
        ActorDialogueSession s = new ActorDialogueSession();
        s.setId(7L);
        s.setProjectId(1L);
        s.setType("group");
        s.setLocationId(10L);
        s.setLocationName("村口");
        s.setFrozenSnapshotJson("{\"world_dynamics\":\"青禾村历 0420-05-15 06时00分 · 初夏季 · 天气晴\"}");
        return s;
    }

    @Test
    void composeGroupBuildsSceneCounterpartHistoryAndTask() {
        when(characterQueryPort.nameOf(2L)).thenReturn("林听竹");
        when(injector.worldBrief(1L)).thenReturn("这是世界观");
        when(relationService.playerNameOf(1L)).thenReturn("阿岚");
        List<ActorDialogueMessage> history = List.of(
                msg("group", "诸位今日气色不错"),
                msg("group", "风大，坐屋里说话罢"));
        history.get(0).setCharacterRef("npc:2");
        history.get(1).setCharacterRef("npc:1");

        DialogueContextAssembler.ComposedContext ctx = assembler.composeGroup(1L, 1L, groupSession(),
                "npc:1", "沈守拙", "阿岚", List.of("沈守拙", "林听竹"), "大家今天忙吗", history);

        // L0 稳定前缀：本人角色卡
        assertTrue(ctx.system().contains("沈守拙"));
        assertTrue(ctx.system().contains("[World setting]"));
        // L1 场景段：地点 + 在场名单 + 冻结时刻
        assertTrue(ctx.user().contains("【Scene】"));
        assertTrue(ctx.user().contains("you are at 村口"));
        assertTrue(ctx.user().contains("present: 沈守拙, 林听竹"));
        assertTrue(ctx.user().contains("青禾村历 0420-05-15"));
        // 【Just now】：非本人（npc:2 林听竹）的最近发言只给大意，本人（npc:1）发言被排除
        assertTrue(ctx.user().contains("【Just now】"));
        assertTrue(ctx.user().contains("林听竹"));
        assertFalse(ctx.user().contains("沈守拙：诸位今日气色不错"));
        // 群聊历史：逐消息标注说话人
        assertTrue(ctx.user().contains("[Conversation so far]"));
        assertTrue(ctx.user().contains("沈守拙: 风大，坐屋里说话罢"));
        // 本轮任务：不替他人说话
        assertTrue(ctx.user().contains("[This turn]"));
        assertTrue(ctx.user().contains("says to everyone: 大家今天忙吗"));
        assertTrue(ctx.user().contains("never speak for the other characters"));
    }

    @Test
    void composeGroupSceneSkipsWhenNoLocationOrMembers() {
        ActorDialogueSession s = groupSession();
        s.setLocationId(null);
        s.setLocationName(null);
        DialogueContextAssembler.ComposedContext ctx = assembler.composeGroup(1L, 1L, s,
                "npc:1", "沈守拙", "阿岚", List.of(), "在吗", List.of());
        assertFalse(ctx.user().contains("you are at"));
        assertFalse(ctx.user().contains("present:"));
    }

    @Test
    void composeGroupCounterPartSkipsWhenNoOtherSpeaker() {
        List<ActorDialogueMessage> history = List.of(msg("group", "自己说的"));
        history.get(0).setCharacterRef("npc:1");
        DialogueContextAssembler.ComposedContext ctx = assembler.composeGroup(1L, 1L, groupSession(),
                "npc:1", "沈守拙", "阿岚", List.of("沈守拙"), "在吗", history);
        // 历史只有本人发言 → 话头段整段跳过
        assertFalse(ctx.user().contains("【Just now】"));
        assertTrue(ctx.user().contains("[Conversation so far]"));
    }

    @Test
    void composeGroupGistTruncatesOtherSpeakerLine() {
        // V1.3 修 D13：别人刚说的话只给 ≤20 字大意，不给整句原话（否则模型直接照抄）
        String longLine = "你给我捎句话给大牛，让他明早把船撑到河埠头来等我，工钱我另算给你";
        List<ActorDialogueMessage> history = List.of(msg("group", longLine));
        history.get(0).setCharacterRef("npc:2");
        when(characterQueryPort.nameOf(2L)).thenReturn("林听竹");
        when(relationService.playerNameOf(1L)).thenReturn("阿岚");

        DialogueContextAssembler.ComposedContext ctx = assembler.composeGroup(1L, 1L, groupSession(),
                "npc:1", "沈守拙", "阿岚", List.of("沈守拙", "林听竹"), "在吗", history);

        // 话头段里只有 ≤20 字大意，别人的整句原话不得出现在该段（历史段仍保留完整对话）
        int from = ctx.user().indexOf("【Just now】");
        int to = ctx.user().indexOf("[Conversation so far]");
        assertTrue(from >= 0 && to > from, "话头段应位于对话历史之前");
        String gistSection = ctx.user().substring(from, to);
        assertFalse(gistSection.contains(longLine), "别人的整句原话不得进入话头段");
        assertTrue(gistSection.contains("do not copy their wording"));
    }

    @Test
    void composeGroupTaskCarriesTurnHint() {
        // V1.3 修 D15：本轮提示（点名/接谁的话/可长可短）必须进任务段
        when(characterQueryPort.nameOf(2L)).thenReturn("林听竹");
        when(relationService.playerNameOf(1L)).thenReturn("阿岚");
        DialogueContextAssembler.ComposedContext ctx = assembler.composeGroup(1L, 1L, groupSession(),
                "npc:1", "沈守拙", "阿岚", List.of("沈守拙", "林听竹"), "沈守拙你说说看", List.of(),
                new DialogueContextAssembler.GroupTurnHint(true, "林听竹", true));

        assertTrue(ctx.user().contains("He named you"));
        assertTrue(ctx.user().contains("This line is really aimed at 林听竹"));
        assertTrue(ctx.user().contains("this time you may say a little more"));
        assertTrue(ctx.user().contains("a single sound"));
    }

    @Test
    void composeGroupAppliesAuthorNoteByDepth() {
        ActorDialogueSession s = groupSession();
        s.setAuthorNote("群聊氛围轻松些");
        s.setAuthorNoteDepth(1);
        s.setAuthorNoteFrequency(1);
        DialogueContextAssembler.ComposedContext ctx = assembler.composeGroup(1L, 1L, s,
                "npc:1", "沈守拙", "阿岚", List.of("沈守拙"), "在吗", List.of());
        assertTrue(ctx.system().endsWith("【Author note】群聊氛围轻松些"));
        s.setAuthorNoteDepth(2);
        DialogueContextAssembler.ComposedContext ctx2 = assembler.composeGroup(1L, 1L, s,
                "npc:1", "沈守拙", "阿岚", List.of("沈守拙"), "在吗", List.of());
        assertTrue(ctx2.user().startsWith("【Author note】群聊氛围轻松些"));
        assertFalse(ctx2.system().contains("【Author note】"));
    }

    @Test
    void groupGreetingPromptContainsSceneOnly() {
        String prompt = assembler.groupGreetingPrompt(groupSession(), "沈守拙", "阿岚", List.of("沈守拙", "林听竹"));
        assertTrue(prompt.contains("[Scene]"));
        assertTrue(prompt.contains("you are at 村口"));
        assertTrue(prompt.contains("present: 沈守拙, 林听竹"));
        assertTrue(prompt.contains("opening line"));
        assertFalse(prompt.contains("[Conversation so far]"));
        assertFalse(prompt.contains("[This turn]"));
    }
}
