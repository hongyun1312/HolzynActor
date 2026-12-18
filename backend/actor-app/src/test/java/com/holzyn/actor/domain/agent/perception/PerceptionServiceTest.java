package com.holzyn.actor.domain.agent.perception;

import com.holzyn.actor.shared.dto.memory.KnowledgeHit;
import com.holzyn.actor.domain.agent.event.EventQuery;
import com.holzyn.actor.domain.agent.event.WorldEventBus;
import com.holzyn.actor.domain.npc.profile.entity.ActorCharacter;
import com.holzyn.actor.domain.npc.relation.entity.ActorCharacterRelation;
import com.holzyn.actor.domain.npc.relation.repository.ActorCharacterRelationRepository;
import com.holzyn.actor.shared.util.NpcRefs;
import com.holzyn.actor.domain.npc.profile.repository.ActorCharacterRepository;
import com.holzyn.actor.domain.npc.profile.service.NpcTypeResolver;
import com.holzyn.actor.domain.npc.state.entity.ActorNpcState;
import com.holzyn.actor.domain.npc.state.repository.ActorNpcStateRepository;
import com.holzyn.actor.domain.npc.state.service.NpcActivityStateService;
import com.holzyn.actor.domain.knowledge.service.KnowledgeRetrievalService;
import com.holzyn.actor.domain.world.entity.ActorEvent;
import com.holzyn.actor.domain.world.fact.service.WorldFactQuery;
import com.holzyn.actor.domain.world.service.WorldClockService;
import com.holzyn.actor.shared.dto.map.MapMovementView;
import com.holzyn.actor.shared.dto.map.SandboxStateView;
import com.holzyn.actor.shared.port.map.MapQueryPort;
import com.holzyn.actor.shared.port.map.MovementPort;
import com.holzyn.actor.shared.port.map.SpatialQueryPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for the perception context of PerceptionService (F2), in the same package as the implementation and
 * reaching the static pure logic directly.
 *
 * It verifies the assembly of the perception context, covering the game time, the own state, which for a special
 * character is current_activity and for an ordinary one is the runtime state in actor_state, the visible events
 * filtered by the visibility of the event bus, and the relationship summary by id or by name, together with the
 * rendering of the currently seen text, both for the empty case and for skipping sections.
 *
 * The O6 G1a criterion uses the unified npc:{id} reference without encoding the type, which is read from
 * actor_profile.type. For an ordinary character the runtime home of state and last_action is actor_state, read and
 * written through NpcActivityStateService.
 */
class PerceptionServiceTest {

    private ActorCharacterRepository characterRepository;
    private ActorCharacterRelationRepository relationRepository;
    private WorldClockService worldClockService;
    private WorldEventBus worldEventBus;
    private ActorNpcStateRepository stateRepository;
    private PerceptionService service;

    @BeforeEach
    void setUp() {
        characterRepository = Mockito.mock(ActorCharacterRepository.class);
        relationRepository = Mockito.mock(ActorCharacterRelationRepository.class);
        worldClockService = Mockito.mock(WorldClockService.class);
        worldEventBus = Mockito.mock(WorldEventBus.class);
        stateRepository = Mockito.mock(ActorNpcStateRepository.class);
        // perception only knows contracts, so the real adapter wraps the mock repository and the test still stubs
        // at the repository.
        service = new PerceptionService(
                com.holzyn.actor.testsupport.ViewFixtures.queryPort(characterRepository, relationRepository),
                worldClockService, worldEventBus);
        ReflectionTestUtils.setField(service, "npcActivityStateService",
                com.holzyn.actor.testsupport.ViewFixtures.activityPort(
                        // the event bus and the clock were added as dependencies, and this test does not
                        // exercise events, so null means nothing is published.
                        new NpcActivityStateService(stateRepository, null, null)));
        when(worldClockService.currentGameHour(1L)).thenReturn(888L);
        when(worldClockService.gameTimeTextOf(eq(1L), any())).thenReturn("罗小黑战记历 0001年01月19日 20时00分");
        when(worldEventBus.query(anyLong(), any(EventQuery.class))).thenReturn(List.of());
        when(relationRepository.findByProjectId(anyLong())).thenReturn(List.of());
        com.holzyn.actor.testsupport.PortStubs.fill(service);
    }

    // ==================== Assembly (special) ====================

    /**
     * Special character perception assembly: the game time, the own state with current_activity and location, the
     * visible events and the relationship summary.
     */
    @Test
    void buildPerceptionForSpecialCharacter() {
        ActorCharacter ch = new ActorCharacter();
        ch.setId(3L);
        ch.setName("罗小黑");
        ch.setProjectId(1L);
        ch.setCurrentActivity("巡视妖灵会馆");
        ch.setLocation("妖灵会馆大厅");
        when(characterRepository.findById(3L)).thenReturn(Optional.of(ch));

        ActorEvent action = new ActorEvent();
        action.setTitle("罗小黑：巡视妖灵会馆");
        action.setContent("在会馆大厅巡视\n排查可疑动静");
        action.setKind("action");
        when(worldEventBus.query(anyLong(), any(EventQuery.class))).thenReturn(List.of(action.toView()));

        ActorCharacterRelation rel = new ActorCharacterRelation();
        rel.setFromCharacterId(3L);
        rel.setToCharacterId(9L);
        rel.setFromName("罗小黑");
        rel.setToName("鹿野");
        rel.setRelationType("搭档");
        rel.setDescription("共同巡守妖灵会馆");
        when(relationRepository.findByProjectId(1L)).thenReturn(List.of(rel));

        PerceptionVO vo = service.buildPerception(1L, "npc:3", null);
        assertNotNull(vo);
        assertEquals(888L, vo.gameHour());
        assertEquals("罗小黑战记历 0001年01月19日 20时00分", vo.gameTimeText());
        assertEquals("妖灵会馆大厅", vo.locationName());
        assertEquals("巡视妖灵会馆", vo.ownState());
        assertEquals(1, vo.visibleEvents().size());
        assertEquals("罗小黑：巡视妖灵会馆：在会馆大厅巡视", vo.visibleEvents().get(0));
        assertEquals(1, vo.relationSummary().size());
        assertTrue(vo.relationSummary().get(0).contains("鹿野"));
        assertTrue(vo.relationSummary().get(0).contains("搭档"));
    }

    /**
     * Relation learning events are engine accounting ("好感 15→24（累计 Δ9…）"), not something anyone can watch
     * happen. The visible list keeps the action event and drops the bookkeeping one, so the thought bubble and the
     * prompt never show raw affinity counters.
     */
    @Test
    void visibleEventsDropRelationBookkeeping() {
        ActorCharacter ch = new ActorCharacter();
        ch.setId(3L);
        ch.setName("罗小黑");
        ch.setProjectId(1L);
        ch.setCurrentActivity("巡视妖灵会馆");
        ch.setLocation("妖灵会馆大厅");
        when(characterRepository.findById(3L)).thenReturn(Optional.of(ch));

        ActorEvent rel = new ActorEvent();
        rel.setTitle("罗小黑 与 鹿野 往来渐密");
        rel.setContent("好感 15→24（累计 Δ9，7 次往来），信任 0→1，状态=相识；起因：群聊互动");
        rel.setKind("relation");
        ActorEvent action = new ActorEvent();
        action.setTitle("罗小黑：巡视妖灵会馆");
        action.setContent("在会馆大厅巡视");
        action.setKind("action");
        when(worldEventBus.query(anyLong(), any(EventQuery.class)))
                .thenReturn(List.of(rel.toView(), action.toView()));

        PerceptionVO vo = service.buildPerception(1L, "npc:3", null);

        assertEquals(1, vo.visibleEvents().size());
        assertEquals("罗小黑：巡视妖灵会馆：在会馆大厅巡视", vo.visibleEvents().get(0));
    }

    /**
     * The frame generator writes completion rows ("第377715日世界帧已生成（来源=ai）") that are pure engine
     * bookkeeping. They reached the thought bubble as 「我注意到：世界帧·第377715日：…」, so the visibility
     * filter must drop them the same way it drops relation counters.
     */
    @Test
    void visibleEventsDropWorldFrameBookkeeping() {
        ActorCharacter ch = new ActorCharacter();
        ch.setId(4L);
        ch.setName("陈老栓");
        ch.setProjectId(1L);
        ch.setCurrentActivity("在码头等水");
        ch.setLocation("河岸码头");
        when(characterRepository.findById(4L)).thenReturn(Optional.of(ch));

        ActorEvent frame = new ActorEvent();
        frame.setTitle("世界帧·第377715日");
        frame.setContent("第377715日世界帧已生成（来源=ai），今日无重大宏观事件。");
        frame.setKind("world_frame");
        ActorEvent action = new ActorEvent();
        action.setTitle("陈老栓：查看水位");
        action.setContent("蹲在码头看水痕");
        action.setKind("action");
        when(worldEventBus.query(anyLong(), any(EventQuery.class)))
                .thenReturn(List.of(frame.toView(), action.toView()));

        PerceptionVO vo = service.buildPerception(1L, "npc:4", null);

        assertEquals(1, vo.visibleEvents().size());
        assertEquals("陈老栓：查看水位：蹲在码头看水痕", vo.visibleEvents().get(0));
    }

    /**
     * Ordinary NPC: the own state comes from the runtime state in actor_state, holding activity_state and last_action,
     * and relationships are matched by name.
     */
    @Test
    void buildPerceptionForCommonNpcRef() {
        ActorCharacter npc = new ActorCharacter();
        npc.setId(12L);
        npc.setName("石鳞");
        npc.setProjectId(1L);
        // G1a: with the single main table an ordinary character must set type=common explicitly, because the entity
        // default is special.
        npc.setType("common");
        npc.setLocation("城东市场");
        when(characterRepository.findById(12L)).thenReturn(Optional.of(npc));
        // G1a: the only home of state and last_action is actor_state, since the main-table entity no longer has those
        // columns.
        ActorNpcState st = new ActorNpcState();
        st.setProjectId(1L);
        st.setNpcRef("npc:12");
        st.setNpcType("common");
        st.setActivityState("talk");
        st.setLastAction("在摊位前与商人交谈");
        when(stateRepository.findByProjectIdAndNpcRef(1L, "npc:12")).thenReturn(Optional.of(st));

        ActorCharacterRelation rel = new ActorCharacterRelation();
        // G1a: with the unified npc:{id} reference the relationship summary matches on actor_profile.id for from and
        // to, falling back to name matching only when resolution fails, so an ordinary relationship row must carry the
        // id 12. That is exactly the problem the single-table merge fixed, where an ordinary relationship row without an
        // id could only be matched by name.
        rel.setFromCharacterId(12L);
        rel.setToCharacterId(0L);
        rel.setFromName("石鳞");
        rel.setToName("老掌柜");
        rel.setRelationType("主顾");
        when(relationRepository.findByProjectId(1L)).thenReturn(List.of(rel));

        PerceptionVO vo = service.buildPerception(1L, "npc:12", null);
        assertNotNull(vo);
        assertEquals("城东市场", vo.locationName());
        assertEquals("talk（在摊位前与商人交谈）", vo.ownState());
        assertEquals(1, vo.relationSummary().size());
        assertTrue(vo.relationSummary().get(0).contains("老掌柜"));
        assertTrue(vo.relationSummary().get(0).contains("主顾"));
    }

    /**
     * An illegal ref or a character that does not exist yields an empty view rather than a crash, so the caller can
     * skip safely.
     *
     * When the character does not exist the game time is still present, since time can always be injected, but there is
     * no own state, no events and no relationship, so the rendered text carries no state sentence.
     */
    @Test
    void buildPerceptionEmptyForMissingCharacter() {
        when(characterRepository.findById(99L)).thenReturn(Optional.empty());
        PerceptionVO vo = service.buildPerception(1L, "npc:99", null);
        assertNotNull(vo);
        assertNull(vo.locationName());
        assertNull(vo.ownState());
        String text = service.buildPerceptionText(1L, "npc:99", null);
        assertFalse(text.contains("你正在"));
        assertFalse(text.contains("你身处"));
        assertFalse(text.contains("最近你知晓"));
        assertTrue(text.contains("现在是"), "游戏时间始终可注入");
    }

    /**
     * An unavailable clock, hence no time, together with nothing perceivable yields an empty string, and the caller
     * skips the injection as before.
     */
    @Test
    void renderEmptyWhenClockUnavailable() {
        when(worldClockService.currentGameHour(1L)).thenReturn(null);
        when(worldClockService.gameTimeTextOf(eq(1L), any())).thenReturn(null);
        when(characterRepository.findById(99L)).thenReturn(Optional.empty());
        assertEquals("", service.buildPerceptionText(1L, "npc:99", null));
    }

    /**
     * An illegal characterRef yields null and the caller skips safely.
     */
    @Test
    void buildPerceptionNullForInvalidRef() {
        assertNull(service.buildPerception(1L, null, null));
        assertNull(service.buildPerception(null, "npc:3", null));
    }

    // ==================== Text rendering (pure static) ====================

    /**
     * Full rendering: the time, the place and state, the events and the relationships.
     */
    @Test
    void renderFullText() {
        PerceptionVO vo = new PerceptionVO(888L, "罗小黑战记历 0001年01月19日 20时00分", "妖灵会馆大厅",
                "巡视妖灵会馆", List.of("城东市场发生骚乱"), List.of("与鹿野：搭档"), "【当前目标】- 修复与旧友的关系", "【今日计划】- 当前（8时）：前往城东市场采购药材",
                List.of("世界规则：禁灵咒：本世界禁止对人类使用禁灵咒"));
        String text = PerceptionText.render(vo);
        assertTrue(text.startsWith("【What you see】"));
        assertTrue(text.contains("现在是罗小黑战记历 0001年01月19日 20时00分"));
        assertTrue(text.contains("你在妖灵会馆大厅，正在巡视妖灵会馆"));
        assertTrue(text.contains("城东市场发生骚乱"));
        assertTrue(text.contains("与鹿野：搭档"));
        // D2 F7: the goal and plan section is injected.
        assertTrue(text.contains("【当前目标】"));
        assertTrue(text.contains("【今日计划】"));
        // D3 F8: the situational knowledge section is injected.
        assertTrue(text.contains("你知晓的相关世界知识"));
        assertTrue(text.contains("禁灵咒"));
    }

    // ==================== D3 F8 situational knowledge ====================

    /** F8: perception carries situational knowledge fragments, so a knowledge retrieval hit fills knowledgeHints and is injected into the rendered text. */
    @Test
    void buildPerceptionIncludesKnowledgeHints() throws Exception {
        ActorCharacter ch = new ActorCharacter();
        ch.setId(3L);
        ch.setName("罗小黑");
        ch.setProjectId(1L);
        ch.setCurrentActivity("巡视妖灵会馆");
        ch.setLocation("妖灵会馆大厅");
        when(characterRepository.findById(3L)).thenReturn(Optional.of(ch));

        KnowledgeRetrievalService knowledgeRetrievalService = Mockito.mock(KnowledgeRetrievalService.class);
        when(knowledgeRetrievalService.search(anyLong(), eq(1L), eq(3L), anyString(), eq(3)))
                .thenReturn(List.of(new KnowledgeHit(
                        9L, "世界规则", "禁灵咒：本世界禁止对人类使用禁灵咒。违反者将受到严惩。", 8.0, null)));
        setField(service, "knowledgeRetrievalService", knowledgeRetrievalService);
        setField(service, "knowledgeEnabled", true);

        PerceptionVO vo = service.buildPerception(1L, "npc:3", null);
        assertNotNull(vo);
        assertNotNull(vo.knowledgeHints());
        assertEquals(1, vo.knowledgeHints().size());
        assertTrue(vo.knowledgeHints().get(0).contains("禁灵咒"));
        assertTrue(vo.knowledgeHints().get(0).startsWith("世界规则："));

        String text = service.buildPerceptionText(1L, "npc:3", null);
        assertTrue(text.contains("你知晓的相关世界知识"));
        assertTrue(text.contains("禁灵咒"));
    }

    /** F8: a retrieval miss yields an empty list and perception proceeds normally, which is degradation at zero cost. */
    @Test
    void knowledgeEmptyWhenNoHits() throws Exception {
        ActorCharacter ch = new ActorCharacter();
        ch.setId(3L);
        ch.setName("罗小黑");
        ch.setProjectId(1L);
        ch.setCurrentActivity("巡视妖灵会馆");
        ch.setLocation("妖灵会馆大厅");
        when(characterRepository.findById(3L)).thenReturn(Optional.of(ch));

        KnowledgeRetrievalService knowledgeRetrievalService = Mockito.mock(KnowledgeRetrievalService.class);
        when(knowledgeRetrievalService.search(anyLong(), eq(1L), eq(3L), anyString(), eq(3)))
                .thenReturn(List.of());
        setField(service, "knowledgeRetrievalService", knowledgeRetrievalService);
        setField(service, "knowledgeEnabled", true);

        PerceptionVO vo = service.buildPerception(1L, "npc:3", null);
        assertNotNull(vo.knowledgeHints());
        assertTrue(vo.knowledgeHints().isEmpty());
        String text = service.buildPerceptionText(1L, "npc:3", null);
        assertFalse(text.contains("你知晓的相关世界知识"));
    }

    /** F8: with the switch off nothing is retrieved and nothing is injected, matching the behaviour of D2. */
    @Test
    void knowledgeSkippedWhenDisabled() throws Exception {
        ActorCharacter ch = new ActorCharacter();
        ch.setId(3L);
        ch.setName("罗小黑");
        ch.setProjectId(1L);
        ch.setCurrentActivity("巡视妖灵会馆");
        ch.setLocation("妖灵会馆大厅");
        when(characterRepository.findById(3L)).thenReturn(Optional.of(ch));

        KnowledgeRetrievalService knowledgeRetrievalService = Mockito.mock(KnowledgeRetrievalService.class);
        setField(service, "knowledgeRetrievalService", knowledgeRetrievalService);
        setField(service, "knowledgeEnabled", false);

        PerceptionVO vo = service.buildPerception(1L, "npc:3", null);
        assertNotNull(vo.knowledgeHints());
        assertTrue(vo.knowledgeHints().isEmpty());
        verify(knowledgeRetrievalService, never()).search(anyLong(), anyLong(), anyLong(), anyString(), eq(3));
    }

    // ==================== D3 F10 presence filtering in perception ====================

    /** F10: the visible event query passes the normalised location_id of the character, so a location event is visible only to those present at that place. */
    @Test
    void visibleEventsPassesCharacterLocationId() {
        ActorCharacter ch = new ActorCharacter();
        ch.setId(3L);
        ch.setName("罗小黑");
        ch.setProjectId(1L);
        ch.setCurrentActivity("巡视妖灵会馆");
        ch.setLocation("妖灵会馆大厅");
        ch.setLocationId(2L);
        when(characterRepository.findById(3L)).thenReturn(Optional.of(ch));

        service.buildPerception(1L, "npc:3", null);

        ArgumentCaptor<EventQuery> captor = ArgumentCaptor.forClass(EventQuery.class);
        verify(worldEventBus).query(eq(1L), captor.capture());
        assertEquals(2L, captor.getValue().locationId(), "感知应把角色归一化 location_id 传入事件查询（在场过滤）");
        assertEquals("npc:3", captor.getValue().characterRef());
    }

    /** Sets a private field through reflection, for tests only, which keeps the constructor unchanged and lets the field injection of the service be verified separately. */
    private static void setField(Object target, String fieldName, Object value) throws Exception {
        java.lang.reflect.Field f = target.getClass().getDeclaredField(fieldName);
        f.setAccessible(true);
        f.set(target, value);
    }

    /**
 * L1 working memory: when the perception text is built, first the perception snapshot and the situational
     * knowledge context are written as working items into a single slot, and then the current situation hot buffer is
     * appended.
     */
    @Test
    void buildPerceptionTextWritesWorkingSnapshotsAndInjectsSegment() throws Exception {
        ActorCharacter ch = new ActorCharacter();
        ch.setId(3L);
        ch.setName("罗小黑");
        ch.setProjectId(1L);
        ch.setCurrentActivity("巡视妖灵会馆");
        ch.setLocation("妖灵会馆大厅");
        when(characterRepository.findById(3L)).thenReturn(Optional.of(ch));

        KnowledgeRetrievalService knowledgeRetrievalService = Mockito.mock(KnowledgeRetrievalService.class);
        when(knowledgeRetrievalService.search(anyLong(), eq(1L), eq(3L), anyString(), eq(3)))
                .thenReturn(List.of(new KnowledgeHit(
                        9L, "世界规则", "禁灵咒：本世界禁止对人类使用禁灵咒。违反者将受到严惩。", 8.0, null)));
        setField(service, "knowledgeRetrievalService", knowledgeRetrievalService);
        setField(service, "knowledgeEnabled", true);

        com.holzyn.actor.shared.port.memory.WorkingMemoryPort workingService =
                Mockito.mock(com.holzyn.actor.shared.port.memory.WorkingMemoryPort.class);
        setField(service, "memoryWorkingService", workingService);
        setField(service, "workingPerceptionEnabled", true);
        when(workingService.injectWorkingSegment(eq(1L), eq("npc:3")))
                .thenReturn("【Working focus】以下是该角色当前进行中的关注项（工作记忆），回答时自然参考：\n- [任务] 当前行动：巡视会馆");

        String text = service.buildPerceptionText(1L, "npc:3", null);

        // The perception snapshot and the situational knowledge context are written as working items into one slot.
        verify(workingService).writePerception(eq(1L), eq("npc:3"),
                org.mockito.ArgumentMatchers.contains("妖灵会馆大厅"), eq(2));
        verify(workingService).writeContext(eq(1L), eq("npc:3"),
                org.mockito.ArgumentMatchers.contains("禁灵咒"), eq(2));
        // The current situation hot buffer is appended to the perception text.
        assertTrue(text.contains("【Working focus】"));
        assertTrue(text.contains("当前行动：巡视会馆"));
    }

    /**
 * L3 core memory: buildPerceptionText injects the always-present core memory section by default at the head of
     * the perception injection, and includeCore=false, used to deduplicate in dialogue scenarios, skips it.
     */
    @Test
    void buildPerceptionTextCoreSegmentIncludeControl() throws Exception {
        ActorCharacter ch = new ActorCharacter();
        ch.setId(3L);
        ch.setName("罗小黑");
        ch.setProjectId(1L);
        ch.setCurrentActivity("巡视妖灵会馆");
        ch.setLocation("妖灵会馆大厅");
        when(characterRepository.findById(3L)).thenReturn(Optional.of(ch));

        com.holzyn.actor.shared.port.memory.MemoryQueryPort coreService =
                Mockito.mock(com.holzyn.actor.shared.port.memory.MemoryQueryPort.class);
        setField(service, "coreMemoryService", coreService);
        when(coreService.coreSegmentOf(eq(1L), eq("npc:3")))
                .thenReturn("【Core memory】以下是该角色恒定在上下文的核心身份信息（静态基线 + 核心块），回答时始终以此为准：\n-- Identity baseline --\n身份：罗小黑");

        String withCore = service.buildPerceptionText(1L, "npc:3", null);
        String withoutCore = service.buildPerceptionText(1L, "npc:3", null, false);

        assertTrue(withCore.contains("【Core memory】"), "默认应注入 L3 核心记忆段");
        assertTrue(withCore.indexOf("【Core memory】") < withCore.indexOf("现在是"), "L3 段应在感知文本首部");
        assertFalse(withoutCore.contains("【Core memory】"), "includeCore=false 时感知段不重复注入 L3");
    }

    /**
 * The current state section is injected by default in buildPerceptionText, after the core section and before the
     * currently seen section, skipped when includeState=false, and injected by buildDialogPerceptionText following the
 * dialogue switch, since the decision confirmed a full dual track.
     */
    @Test
    void buildPerceptionTextStateSegmentIncludeControl() throws Exception {
        ActorCharacter ch = new ActorCharacter();
        ch.setId(3L);
        ch.setName("罗小黑");
        ch.setProjectId(1L);
        ch.setCurrentActivity("巡视妖灵会馆");
        ch.setLocation("妖灵会馆大厅");
        when(characterRepository.findById(3L)).thenReturn(Optional.of(ch));

        com.holzyn.actor.domain.npc.state.service.NpcStateService stateService =
                Mockito.mock(com.holzyn.actor.domain.npc.state.service.NpcStateService.class);
        // the field now uses the NpcStatePort contract, with a provider adapter wrapping it.
        setField(service, "npcStateService", com.holzyn.actor.testsupport.ViewFixtures.npcStatePort(
                stateService, Mockito.mock(com.holzyn.actor.domain.npc.state.repository.ActorNpcStateRepository.class)));
        when(stateService.stateSegment(eq(1L), eq("npc:3"), any()))
                .thenReturn("【Current state】\n- 需求：饥饿 68/100（略饿）");
        setField(service, "injectAiDecision", true);
        setField(service, "injectDialog", true);

        String withState = service.buildPerceptionText(1L, "npc:3", null);
        String withoutState = service.buildPerceptionText(1L, "npc:3", null, true, false);
        String dialogText = service.buildDialogPerceptionText(1L, "npc:3", null);

        assertTrue(withState.contains("【Current state】"), "决策默认应注入【Current state】段");
        assertTrue(withState.indexOf("【Current state】") < withState.indexOf("现在是"), "状态段在感知文本前（核心后、当前所见前）");
        assertFalse(withoutState.contains("【Current state】"), "includeState=false 跳过");
        assertTrue(dialogText.contains("【Current state】"), "对话注入开关开 → 对话也注入全量状态段");
    }

    /**
     * Batch 3, decision and perception: the perception injection aligns segments 2D, 2E and 2H, so buildPerceptionText
     * combines segment 2D world dynamics from InfoPerceptionService, segment 2E current state from stateSegment and
     * segment 2H currently seen from the PerceptionText base into three complete sections that decision and dialogue can
     * read from the character viewpoint.
     */
    @Test
    void buildPerceptionTextAlignsSegment2D2E2H() throws Exception {
        ActorCharacter ch = new ActorCharacter();
        ch.setId(3L);
        ch.setName("罗小黑");
        ch.setProjectId(1L);
        ch.setCurrentActivity("巡视妖灵会馆");
        ch.setLocation("妖灵会馆大厅");
        when(characterRepository.findById(3L)).thenReturn(Optional.of(ch));

        // Segment 2E current state.
        com.holzyn.actor.domain.npc.state.service.NpcStateService stateService =
                Mockito.mock(com.holzyn.actor.domain.npc.state.service.NpcStateService.class);
        setField(service, "npcStateService", com.holzyn.actor.testsupport.ViewFixtures.npcStatePort(
                stateService, Mockito.mock(com.holzyn.actor.domain.npc.state.repository.ActorNpcStateRepository.class)));
        when(stateService.stateSegment(eq(1L), eq("npc:3"), any()))
                .thenReturn("【Current state】\n- 需求：饥饿 68/100（略饿）");
        setField(service, "injectAiDecision", true);
        setField(service, "injectDialog", true);
        // Segment 2D world dynamics, through the three-layer information perception filter.
        com.holzyn.actor.shared.port.world.WorldPerceptionPort infoPerception =
                Mockito.mock(com.holzyn.actor.shared.port.world.WorldPerceptionPort.class);
        setField(service, "worldPerceptionPort", infoPerception);
        when(infoPerception.worldDynamicsSegment(eq(1L), eq("npc:3"), any()))
                .thenReturn("【World changes】\n· 村口：米价涨了（经路人传来）");
        // Segment 2H visible events, the data source of the currently seen section.
        ActorEvent e = new ActorEvent();
        e.setTitle("村口粮铺米价上涨");
        e.setContent("米价上涨");
        e.setVisibility("global");
        when(worldEventBus.query(anyLong(), any(EventQuery.class))).thenReturn(List.of(e.toView()));

        String text = service.buildPerceptionText(1L, "npc:3", null);

        // Segment 2D world dynamics comes before segment 2E and before segment 2H.
        assertTrue(text.contains("【World changes】"), "应含段2D 世界动态: " + text);
        assertTrue(text.contains("米价涨了"), "段2D 内容注入: " + text);
        // Segment 2E current state.
        assertTrue(text.contains("【Current state】"), "应含段2E 当前状态: " + text);
        // Segment 2H currently seen, which is the perception text base and holds the visible events.
        assertTrue(text.contains("【What you see】"), "应含段2H 当前所见: " + text);
        assertTrue(text.contains("村口粮铺米价上涨"), "段2H 事件注入: " + text);
        // Order: segments 2E and 2D both come before segment 2H, following the existing perception funnel of core,
        // state, world dynamics and currently seen.
        assertTrue(text.indexOf("【Current state】") < text.indexOf("【What you see】"), "段2E 在段2H 前");
        assertTrue(text.indexOf("【World changes】") < text.indexOf("【What you see】"), "段2D 在段2H 前");
    }

    /**
 * The what I know section injects a fixed digest when there is cognition, and still emits the stateVersion line
     * when there is none, which is A33.
     */
    @Test
    void buildPerceptionTextInjectsFactSegmentAndEmptyVersion() throws Exception {
        ActorCharacter ch = new ActorCharacter();
        ch.setId(3L);
        ch.setName("罗小黑");
        ch.setProjectId(1L);
        ch.setLocation("妖灵会馆大厅");
        when(characterRepository.findById(3L)).thenReturn(Optional.of(ch));

        com.holzyn.actor.shared.port.world.WorldFactPort facts =
                Mockito.mock(com.holzyn.actor.shared.port.world.WorldFactPort.class);
        setField(service, "worldFactQuery", facts);
        when(facts.digestForPrompt(eq(1L), eq("npc:3"), anyLong(), eq(8)))
                .thenReturn("【What I know】\n- 磨坊：门关着（我今天亲眼看见）\n[World state version gs1/v1]");

        String text = service.buildPerceptionText(1L, "npc:3", null);
        assertTrue(text.contains("【What I know】"), text);
        assertTrue(text.contains("磨坊：门关着"), text);
        assertTrue(text.contains("[World state version gs1/v1]"), text);

        when(facts.digestForPrompt(eq(1L), eq("npc:3"), anyLong(), eq(8))).thenReturn("");
        when(facts.stateVersion(eq(1L), anyLong())).thenReturn("gs1/v0");
        String empty = service.buildPerceptionText(1L, "npc:3", null);
        assertTrue(empty.contains("[World state version gs1/v0]"), "零认知也要有版本行: " + empty);
    }

    /**
     * An empty view yields an empty string, since there is nothing to inject, and the caller skips it.
     */
    @Test
    void renderEmptyReturnsBlank() {
        assertEquals("", PerceptionText.render(null));
        assertEquals("", PerceptionText.render(new PerceptionVO(null, null, null, null, List.of(), List.of(), "", "", List.of())));
    }

    /**
     * Only the time is available, so only the time sentence is rendered.
     */
    @Test
    void renderTimeOnly() {
        PerceptionVO vo = new PerceptionVO(100L, "世界历 0002年01月01日 00时00分", null, null, List.of(), List.of(), "", "", List.of());
        String text = PerceptionText.render(vo);
        assertTrue(text.contains("现在是世界历 0002年01月01日 00时00分"));
        assertFalse(text.contains("最近你知晓"));
    }

    /**
     * Event text is the title followed by the first line of the content, and only the title when the content equals it
     * or is empty.
     */
    @Test
    void eventTextExtractsFirstLine() {
        ActorEvent e = new ActorEvent();
        e.setTitle("事件标题");
        e.setContent("第一行内容\n第二行");
        assertEquals("事件标题：第一行内容", PerceptionService.eventText(e.toView()));
        e.setContent("事件标题");
        assertEquals("事件标题", PerceptionService.eventText(e.toView()));
        e.setContent(null);
        assertEquals("事件标题", PerceptionService.eventText(e.toView()));
        assertEquals("", PerceptionService.eventText(null));
    }

    /**
     * Ref id resolution accepts only the unified single npc:{id} prefix, and a historical double prefix or anything
     * illegal returns null.
     *
     * Since G1a the private double-prefix parser PerceptionService.parseId(ref, prefix) is gone and everything goes
     * through NpcRefs.idOf(String).
     */
    @Test
    void parseRefId() {
        assertEquals(3L, NpcRefs.idOf("npc:3"));
        assertEquals(12L, NpcRefs.idOf("npc:12"));
        assertNull(NpcRefs.idOf("special:3"), "历史 special: 前缀不再是合法身份引用");
        assertNull(NpcRefs.idOf("crowd:12"), "历史 crowd: 前缀不再是合法身份引用");
        assertNull(NpcRefs.idOf("npc:abc"));
        assertNull(NpcRefs.idOf("npc:0"), "非正数 id 非法");
        assertNull(NpcRefs.idOf(null));
    }

    // ==================== Time and season system: the current environment section ====================

    /**
     * Decision perception: buildPerceptionText must inject the current environment section at the very top, before the
     * core section, while the dialogue path with includeCore=false injects it according to the inject-dialogue switch.
     */
    @Test
    void buildPerceptionTextInjectsEnvironmentSegmentAtTop() throws Exception {
        ActorCharacter ch = new ActorCharacter();
        ch.setId(3L);
        ch.setName("罗小黑");
        ch.setProjectId(1L);
        ch.setCurrentActivity("巡视妖灵会馆");
        ch.setLocation("妖灵会馆大厅");
        when(characterRepository.findById(3L)).thenReturn(Optional.of(ch));

        com.holzyn.actor.shared.port.world.WorldPerceptionPort env =
                Mockito.mock(com.holzyn.actor.shared.port.world.WorldPerceptionPort.class);
        setField(service, "worldPerceptionPort", env);
        when(env.environmentInjectionSegment(eq(1L), any(), org.mockito.ArgumentMatchers.anyInt()))
                .thenReturn("【Environment】冬日的傍晚，天已经全黑了，飘着雪（体感 −9℃，日落 17:30）");
        setField(service, "injectEnvironmentPerception", true);
        setField(service, "injectEnvironmentDialogue", true);

        String decision = service.buildPerceptionText(1L, "npc:3", null);
        assertTrue(decision.contains("【Environment】"), "决策感知应注入环境段: " + decision);
        assertTrue(decision.indexOf("【Environment】") == 0, "环境段应置顶（首部）: " + decision);

        String dialog = service.buildDialogPerceptionText(1L, "npc:3", null);
        assertTrue(dialog.contains("【Environment】"), "对话应注入环境段: " + dialog);

        // With the switch off nothing is injected, matching the behaviour before.
        setField(service, "injectEnvironmentPerception", false);
        String off = service.buildPerceptionText(1L, "npc:3", null);
        assertFalse(off.contains("【Environment】"), "inject-perception=false 不注入");
    }

    /**
     * Without the environment service wired, meaning null, the code degrades silently and the perception text matches
     * the existing behaviour with no environment section.
     */
    @Test
    void buildPerceptionTextNoEnvironmentServiceSkips() throws Exception {
        ActorCharacter ch = new ActorCharacter();
        ch.setId(3L);
        ch.setName("罗小黑");
        ch.setProjectId(1L);
        ch.setCurrentActivity("巡视妖灵会馆");
        ch.setLocation("妖灵会馆大厅");
        when(characterRepository.findById(3L)).thenReturn(Optional.of(ch));
        setField(service, "injectEnvironmentPerception", true);
        setField(service, "injectEnvironmentDialogue", true);

        String text = service.buildPerceptionText(1L, "npc:3", null);
        assertFalse(text.contains("【Environment】"), "服务未装配跳过环境段（静默降级）");
    }

    // ==================== perception linkage: the current position and heading section ====================

    /**
 * Wires the spatial ports, the fixture for the spatial section.
     *
 * Since the coordinates, the area, the nearby entities, the paths in progress and the sandbox rows all go
     * through contracts. This class asserts how perception speaks, which is independent of how the map stores things,
     * so only the three ports SpatialQueryPort, MovementPort and MapQueryPort are mocked.
     */
    private void setupSpatial(SpatialQueryPort spatial, MovementPort movement, MapQueryPort mapQuery) {
        ReflectionTestUtils.setField(service, "npcSpatialView", spatial);
        ReflectionTestUtils.setField(service, "movementService", movement);
        ReflectionTestUtils.setField(service, "sandboxStateRepository", mapQuery);
    }

    /** The sandbox state view, which counts as the coordinate source only when fixOf is empty. */
    private SandboxStateView sandboxState(String ref, double x, double z) {
        return new SandboxStateView(ref, 1L, x, z, 0L, "idle");
    }

    /** The sandbox movement view for a path in progress, holding grid coordinates and the target name. */
    private MapMovementView sandboxMove(double fromX, double fromZ, double toX, double toZ, String target) {
        return new MapMovementView(1L, 1L, "npc:3", fromX, fromZ, toX, toZ, 0L, 3600L, 0.05,
                MapMovementView.STATUS_WALKING, MovementPort.REASON_DECISION, null, target);
    }

    /**
     * Staying in place with sandbox coordinates and an area lookup hit yields the current position and heading section
     * reading as being in the colloquial description of the area, without exact coordinates.
     */
    @Test
    void buildPerceptionTextSpatial_stationary() {
        ActorCharacter ch = new ActorCharacter();
        ch.setId(3L);
        ch.setName("罗小黑");
        ch.setProjectId(1L);
        ch.setCurrentActivity("在村口歇脚");
        ch.setLocation("村口石牌坊");
        when(characterRepository.findById(3L)).thenReturn(Optional.of(ch));

        SpatialQueryPort spatial = Mockito.mock(SpatialQueryPort.class);
        MovementPort movement = Mockito.mock(MovementPort.class);
        MapQueryPort mapQuery = Mockito.mock(MapQueryPort.class);
        setupSpatial(spatial, movement, mapQuery);
        when(mapQuery.sandboxStateOf(1L, "npc:3"))
                .thenReturn(Optional.of(sandboxState("npc:3", -40d, 180d)));
        when(movement.inTransitMove(1L, "npc:3")).thenReturn(null);
        when(spatial.regionAt(1L, -40d, 180d)).thenReturn("村西口，进村第一景");
        when(spatial.nearbyRefs(1L, -40d, 180d, "npc:3", 30)).thenReturn(java.util.List.of());

        String text = service.buildPerceptionText(1L, "npc:3", null);
        assertTrue(text.contains("【Position & heading】在村西口，进村第一景"), "驻留应注入区域口语描述: " + text);
        assertFalse(text.matches(".*-?\\d+\\.?\\d*[,-].*-?\\d+\\.?\\d*.*"), "不得出现精确坐标数字: " + text);
    }

    /**
     * Moving, with a path in progress, yields that the character is on the way to the target in colloquial direction and
     * distance terms, without exact coordinates.
     */
    @Test
    void buildPerceptionTextSpatial_inTransit() {
        ActorCharacter ch = new ActorCharacter();
        ch.setId(3L);
        ch.setName("罗小黑");
        ch.setProjectId(1L);
        ch.setCurrentActivity("正赶路");
        ch.setLocation("村西");
        when(characterRepository.findById(3L)).thenReturn(Optional.of(ch));

        SpatialQueryPort spatial = Mockito.mock(SpatialQueryPort.class);
        MovementPort movement = Mockito.mock(MovementPort.class);
        MapQueryPort mapQuery = Mockito.mock(MapQueryPort.class);
        setupSpatial(spatial, movement, mapQuery);
        when(mapQuery.sandboxStateOf(1L, "npc:3"))
                .thenReturn(Optional.of(sandboxState("npc:3", -40d, 180d)));
        when(movement.inTransitMove(1L, "npc:3")).thenReturn(sandboxMove(-40d, 180d, 10d, 10d, "医馆"));
        when(spatial.regionAt(1L, -40d, 180d)).thenReturn("村西");
        when(spatial.regionAt(1L, 10d, 10d)).thenReturn("村中");
        when(spatial.nearbyRefs(1L, -40d, 180d, "npc:3", 30)).thenReturn(java.util.List.of());

        String text = service.buildPerceptionText(1L, "npc:3", null);
        assertTrue(text.contains("正走在去医馆的路上"), "移动中应注入目标与路程: " + text);
        assertTrue(text.contains("村西"), "起点方位: " + text);
        assertTrue(text.contains("村中"), "终点方位: " + text);
        assertFalse(text.matches(".*-?\\d+\\.?\\d*[,-].*-?\\d+\\.?\\d*.*"), "不得出现精确坐标数字: " + text);
    }

    /**
     * An encounter on the way, which is visible while moving: another character nearby makes the text read as meeting
     * that character head on and nodding in greeting.
     */
    @Test
    void buildPerceptionTextSpatial_encounter() {
        ActorCharacter ch = new ActorCharacter();
        ch.setId(3L);
        ch.setName("罗小黑");
        ch.setProjectId(1L);
        ch.setCurrentActivity("正赶路");
        ch.setLocation("村西");
        when(characterRepository.findById(3L)).thenReturn(Optional.of(ch));
        ActorCharacter other = new ActorCharacter();
        other.setId(9L);
        other.setName("鹿野");
        other.setProjectId(1L);
        when(characterRepository.findById(9L)).thenReturn(Optional.of(other));

        SpatialQueryPort spatial = Mockito.mock(SpatialQueryPort.class);
        MovementPort movement = Mockito.mock(MovementPort.class);
        MapQueryPort mapQuery = Mockito.mock(MapQueryPort.class);
        setupSpatial(spatial, movement, mapQuery);
        when(mapQuery.sandboxStateOf(1L, "npc:3"))
                .thenReturn(Optional.of(sandboxState("npc:3", -40d, 180d)));
        when(movement.inTransitMove(1L, "npc:3")).thenReturn(sandboxMove(-40d, 180d, 10d, 10d, "医馆"));
        when(spatial.regionAt(1L, -40d, 180d)).thenReturn("村西");
        when(spatial.regionAt(1L, 10d, 10d)).thenReturn("村中");
        when(spatial.nearbyRefs(1L, -40d, 180d, "npc:3", 30)).thenReturn(java.util.List.of("npc:9"));

        String text = service.buildPerceptionText(1L, "npc:3", null);
        assertTrue(text.contains("迎面遇到鹿野"), "途中遭遇应注入「迎面遇到 X」: " + text);
        assertTrue(text.contains("点头致意"), "招呼动作: " + text);
    }

    /**
     * The other half of encounters, visible while staying in place: a character who is staying sees a mover passing
     * nearby and the text reads as seeing that character go past.
     */
    @Test
    void buildPerceptionTextSpatial_stationarySeesPasserby() {
        ActorCharacter ch = new ActorCharacter();
        ch.setId(3L);
        ch.setName("罗小黑");
        ch.setProjectId(1L);
        ch.setCurrentActivity("在村口歇脚");
        ch.setLocation("村口石牌坊");
        when(characterRepository.findById(3L)).thenReturn(Optional.of(ch));
        ActorCharacter other = new ActorCharacter();
        other.setId(9L);
        other.setName("鹿野");
        other.setProjectId(1L);
        when(characterRepository.findById(9L)).thenReturn(Optional.of(other));

        SpatialQueryPort spatial = Mockito.mock(SpatialQueryPort.class);
        MovementPort movement = Mockito.mock(MovementPort.class);
        MapQueryPort mapQuery = Mockito.mock(MapQueryPort.class);
        setupSpatial(spatial, movement, mapQuery);
        when(mapQuery.sandboxStateOf(1L, "npc:3"))
                .thenReturn(Optional.of(sandboxState("npc:3", -40d, 180d)));
        when(movement.inTransitMove(1L, "npc:3")).thenReturn(null);
        when(spatial.regionAt(1L, -40d, 180d)).thenReturn("村西口");
        when(spatial.nearbyRefs(1L, -40d, 180d, "npc:3", 30)).thenReturn(java.util.List.of("npc:9"));

        String text = service.buildPerceptionText(1L, "npc:3", null);
        assertTrue(text.contains("看到鹿野正从身旁经过"), "驻留可见注入: " + text);
    }

    /**
     * Without the ports wired, meaning null, the code degrades silently and the perception text has no current position
 * and heading section, matching the behaviour before.
     */
    @Test
    void buildPerceptionTextSpatial_servicesAbsentSkips() {
        ActorCharacter ch = new ActorCharacter();
        ch.setId(3L);
        ch.setName("罗小黑");
        ch.setProjectId(1L);
        ch.setCurrentActivity("巡视妖灵会馆");
        ch.setLocation("妖灵会馆大厅");
        when(characterRepository.findById(3L)).thenReturn(Optional.of(ch));

        String text = service.buildPerceptionText(1L, "npc:3", null);
        assertFalse(text.contains("【Position & heading】"), "服务未装配跳过空间段（静默降级）: " + text);
    }

    // ==================== Removing repetition from event text ====================

    /**
     * When the body already says what the title says the character did, the prefix is not prepended again.
     *
     * The polluted text observed in practice was an event titled "Qian Sanjin: fetching water to wash" followed by a
     * first body line "fetching water to wash, target: fetching water to wash", which joined into "Qian Sanjin: fetching
     * water to wash: fetching water to wash, target: fetching water to wash" and said the same thing three times. That
     * text reaches the thought bubble of the character and the perception injection, which makes it the most visible
     * source of repetition for the player.
     */
    @Test
    void repeatsTitleDetectsSameActionInBody() {
        assertTrue(PerceptionService.repeatsTitle("钱三斤：寻水洗漱", "寻水洗漱（目标：寻水洗漱）"));
        assertTrue(PerceptionService.repeatsTitle("陈景安：回陈家药铺", "回陈家药铺，拢今日账"));
        assertFalse(PerceptionService.repeatsTitle("钱三斤：寻水洗漱", "他问了一圈，镇上并没有这个去处。"),
                "不同的事不能误判成重复");
        assertFalse(PerceptionService.repeatsTitle("事件", "任意正文"), "标题没有「谁：」结构时不参与判定");
    }
}
