package com.holzyn.actor.domain.agent.runtime;

import com.holzyn.actor.domain.agent.event.WorldEventBus;
import com.holzyn.actor.domain.npc.profile.entity.ActorCharacter;
import com.holzyn.actor.domain.npc.profile.repository.ActorCharacterRepository;
import com.holzyn.actor.domain.npc.profile.service.NpcTypeResolver;
import com.holzyn.actor.domain.world.entity.ActorEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for the real-time behavioural decision service, of the real-time behavioural decision system, in the
 * same package domain/agent/runtime.
 *
 * They verify 1. the three-layer resolution of trigger targets (the characters involved, those present at the same
 * location and the global audience, with deduplication and deleted characters skipped); 2. the three stimulus entry
 * points (the event importance threshold, the kind=action type mapping, urgency escalation that only fires on a real
 * bump, and onNpcApproach firing at the same location while excluding the mover); 3. the arbitration guard rails (a
 * per-character per-stimulus-source game-time cooldown with an emergency override, plus the read-only budget
 * pre-check that skips when the engine window is exhausted and passes when no window exists); 4. the immediate
 * decision context (the STIMULUS trigger source carrying stimulusType, stimulusText, reason and situation) together
 * with asynchronous triggering, asserted by draining through awaitIdle.
 *
 * The design basis is section 4.2, 4.6 and 7 of the development path document for the real-time behavioural
 * decision system V1.0. Note the project-wide Mockito quirk: an unstubbed Long-returning method yields 0 rather than
 * null, so BudgetGuard.budgetTotal must be explicitly stubbed to -1 (no window) by default, otherwise it is misread
 * as a window that exists with its budget already spent.
 */
class RealTimeDecisionServiceTest {

    private RealtimeDecisionProperties props;
    private WorldEventBus worldEventBus;
    private AgentRuntime agentRuntime;
    private BudgetGuard budgetGuard;
    private ActorCharacterRepository characterRepository;
    private com.holzyn.actor.shared.port.character.NpcStatePort npcStatePort;
    private InterruptRecoveryService interruptRecoveryService;
    private PersonalityInjectionService personalityInjectionService;
    private RealtimeDecisionActivationService activationService;
    private RealTimeDecisionService service;

    /** Recorded calls of the asynchronous trigger, each holding a snapshot of the ctx passed to trigger. */
    private final List<DecisionContext> triggeredCtxs = new ArrayList<>();

    @BeforeEach
    void setUp() throws Exception {
        props = new RealtimeDecisionProperties();
        worldEventBus = Mockito.mock(WorldEventBus.class);
        agentRuntime = Mockito.mock(AgentRuntime.class);
        budgetGuard = Mockito.mock(BudgetGuard.class);
        characterRepository = Mockito.mock(ActorCharacterRepository.class);
        npcStatePort = Mockito.mock(com.holzyn.actor.shared.port.character.NpcStatePort.class);
        interruptRecoveryService = Mockito.mock(InterruptRecoveryService.class);
        personalityInjectionService = Mockito.mock(PersonalityInjectionService.class);
        // real-time decision activation gate: active by default, which keeps the existing cases meaningful while
        // the world runs; the cases that need it inactive stub false themselves
        activationService = Mockito.mock(RealtimeDecisionActivationService.class);
        when(activationService.isActive(any())).thenReturn(true);

        // characters are read only through CharacterQueryPort, so a real adapter wraps the mock repository
        service = new RealTimeDecisionService(props, worldEventBus, agentRuntime, budgetGuard,
                com.holzyn.actor.testsupport.ViewFixtures.queryPort(characterRepository, null),
                activationService,
                com.holzyn.actor.testsupport.ViewFixtures.queryPort(characterRepository, null),
                npcStatePort,
                // event bus and world clock; this suite does not verify the decision-missing trail, see
                // DecisionMissingEventTest
                null, null);
        // interrupt-and-resume service wiring, which yields no interrupted plan id by default
        java.lang.reflect.Field f2 = RealTimeDecisionService.class.getDeclaredField("interruptRecoveryService");
        f2.setAccessible(true);
        f2.set(service, interruptRecoveryService);
        when(interruptRecoveryService.interrupt(any(), any(), any())).thenReturn(null);
        // the pre-interrupt probe returns null by default, which stands for AI unavailable and therefore the
        // default interrupt, keeping the behaviour
        when(interruptRecoveryService.probeInterrupt(any(), any(), any(), any(), any())).thenReturn(null);
        // personality injection wiring; an empty string by default makes the situation fall back to the plain
        // stimulus of, leaving the existing cases untouched
        java.lang.reflect.Field f3 = RealTimeDecisionService.class.getDeclaredField("personalityInjectionService");
        f3.setAccessible(true);
        f3.set(service, personalityInjectionService);
        when(personalityInjectionService.buildPersonalitySegment(any(), any(), any(), any())).thenReturn("");

        // Default: the engine has no budget window, so the call passes and the AgentRuntime facade opens the window
        // through ownsTick
        when(budgetGuard.budgetTotal(any())).thenReturn(-1);
        when(budgetGuard.remaining(any())).thenReturn(0);
        // characterRepository returns an empty list by default, avoiding the mock's default null
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(any(), any())).thenReturn(List.of());
        // npcStatePort has no row by default, so the character is not in an emergency
        when(npcStatePort.innerStateOf(anyLong(), any())).thenReturn(null);
        // agentRuntime.trigger records the ctx and returns a successful result
        Mockito.doAnswer(inv -> {
            triggeredCtxs.add(inv.getArgument(2));
            return AgentResult.success(inv.getArgument(0), inv.getArgument(1), null, List.of(), "mock");
        }).when(agentRuntime).trigger(any(), any(), any());
        com.holzyn.actor.testsupport.PortStubs.fill(service);
    }

    /** Contract view accepted by the static entries such as resolveEventTargets and resolveLocationTargets. */
    private com.holzyn.actor.shared.dto.character.CharacterProfileView charView(Long id, String name, String location,
                                                                      Long locationId) {
        return com.holzyn.actor.testsupport.ViewFixtures.profile()
                .id(id).name(name).location(location).locationId(locationId).build();
    }

    private ActorCharacter newChar(Long id, String name, String location, Long locationId) {
        ActorCharacter ch = new ActorCharacter();
        ch.setId(id);
        ch.setName(name);
        ch.setLocation(location);
        ch.setLocationId(locationId);
        ch.setDeleted(0);
        return ch;
    }

    private ActorEvent newEvent(Long projectId, String kind, Integer importance, String characterIds,
                                Long locationId, String locationName, String visibility) {
        ActorEvent e = new ActorEvent();
        e.setProjectId(projectId);
        e.setKind(kind);
        e.setImportance(importance);
        e.setCharacterIds(characterIds);
        e.setLocationId(locationId);
        e.setLocationName(locationName);
        e.setVisibility(visibility);
        return e;
    }

    // ==================== Three-layer trigger target resolution (static) ====================

    @Test
    void resolveEventTargets_participantsFirstThenLocationThenGlobal() {
        List<com.holzyn.actor.shared.dto.character.CharacterProfileView> chars = List.of(
                charView(1L, "甲", "王都酒馆", 10L),
                charView(2L, "乙", "城东市场", 11L),
                charView(3L, "丙", "王都酒馆", 10L));
        // A location visibility event: the character involved is special:1 and the character present at the same
        // location (the royal capital tavern) is special:3
        ActorEvent e = newEvent(1L, "world", 4, "npc:1", 10L, "王都酒馆", "location");
        List<String> targets = RealTimeDecisionService.resolveEventTargets(e.toView(), chars);
        assertEquals(List.of("npc:1", "npc:3"), targets, "当事人优先，其次同地点在场，非 global 不含全部");
    }

    @Test
    void resolveEventTargets_globalAddsAllOthers() {
        List<com.holzyn.actor.shared.dto.character.CharacterProfileView> chars = List.of(
                charView(1L, "甲", "王都酒馆", 10L),
                charView(2L, "乙", "城东市场", 11L),
                charView(3L, "丙", "王都酒馆", 10L));
        ActorEvent e = newEvent(1L, "world", 4, "npc:2", null, null, "global");
        List<String> targets = RealTimeDecisionService.resolveEventTargets(e.toView(), chars);
        assertEquals(List.of("npc:2", "npc:1", "npc:3"), targets,
                "global：当事人 special:2 优先，其余全部特殊 NPC 按列表序补齐");
    }

    @Test
    void resolveEventTargets_locationNameFallbackWhenNoLocationId() {
        List<com.holzyn.actor.shared.dto.character.CharacterProfileView> chars = List.of(
                charView(1L, "甲", "王都酒馆", null),
                charView(2L, "乙", "城东市场", 11L));
        // No locationId, only locationName, so matching relies on the normalized name
        ActorEvent e = newEvent(1L, "world", 4, null, null, " 王都酒馆 ", "location");
        List<String> targets = RealTimeDecisionService.resolveEventTargets(e.toView(), chars);
        assertEquals(List.of("npc:1"), targets);
    }

    @Test
    void resolveEventTargets_skipsDeletedAndDedups() {
        var deleted = com.holzyn.actor.testsupport.ViewFixtures.profile()
                .id(5L).name("己").location("王都酒馆").locationId(10L).deleted(true).build();
        List<com.holzyn.actor.shared.dto.character.CharacterProfileView> chars = List.of(
                charView(1L, "甲", "王都酒馆", 10L),
                deleted);
        // The character involved also appears among those present, so it is deduplicated; deleted characters are
        // skipped
        ActorEvent e = newEvent(1L, "world", 4, "npc:1,special:5", 10L, "王都酒馆", "global");
        List<String> targets = RealTimeDecisionService.resolveEventTargets(e.toView(), chars);
        assertEquals(List.of("npc:1"), targets);
    }

    @Test
    void resolveLocationTargets_matchesLocationAndExcludesMover() {
        List<com.holzyn.actor.shared.dto.character.CharacterProfileView> chars = List.of(
                charView(1L, "甲", "王都酒馆", null),
                charView(2L, "乙", "王都酒馆", null),
                charView(3L, "丙", "城东市场", null));
        List<String> targets = RealTimeDecisionService.resolveLocationTargets("王都酒馆", chars, "npc:1");
        assertEquals(List.of("npc:2"), targets, "同地点且排除移动者自身");
    }

    @Test
    void eventStimulusType_mapsActionKind() {
        assertEquals(StimulusType.NPC_ACTION,
                RealTimeDecisionService.eventStimulusType(newEvent(1L, "action", 4, null, null, null, null).toView()));
        assertEquals(StimulusType.WORLD_EVENT,
                RealTimeDecisionService.eventStimulusType(newEvent(1L, "world", 4, null, null, null, null).toView()));
        assertEquals(StimulusType.WORLD_EVENT,
                RealTimeDecisionService.eventStimulusType(newEvent(1L, "evolution", 4, null, null, null, null).toView()));
        assertEquals(StimulusType.FACT_CHANGED,
                RealTimeDecisionService.eventStimulusType(newEvent(1L, "fact", 3, null, null, null, null).toView()));
    }

    @Test
    void eventStimulusText_combinesTitleAndContent() {
        ActorEvent e = newEvent(1L, "world", 4, null, null, null, null);
        e.setTitle("集市异动");
        e.setContent("商贩压低声音议论");
        assertEquals("集市异动：商贩压低声音议论", RealTimeDecisionService.eventStimulusText(e.toView()));
    }

    @Test
    void coolingActive_boundaryLogic() {
        assertTrue(RealTimeDecisionService.coolingActive(1000L, 1599L, 600), "差 599 秒 < 600 → 冷却中");
        assertFalse(RealTimeDecisionService.coolingActive(1000L, 1600L, 600), "差 600 秒 = 冷却时长 → 已过");
        assertFalse(RealTimeDecisionService.coolingActive(1000L, 3000L, 600));
        assertFalse(RealTimeDecisionService.coolingActive(1000L, 3000L, 0), "冷却时长 <=0 视为不冷却");
    }

    @Test
    void locationEquals_ignoresCaseAndTrim() {
        assertTrue(RealTimeDecisionService.locationEquals(" 王都酒馆 ", "王都酒馆"));
        assertFalse(RealTimeDecisionService.locationEquals("王都酒馆", "城东市场"));
        assertFalse(RealTimeDecisionService.locationEquals(null, "王都酒馆"));
    }

    @Test
    void isGlobal_and_cooldownKey() {
        assertTrue(RealTimeDecisionService.isGlobal("GLOBAL"));
        assertFalse(RealTimeDecisionService.isGlobal("location"));
        assertFalse(RealTimeDecisionService.isGlobal(null));
        assertEquals("1:npc:2:world_event",
                RealTimeDecisionService.cooldownKey(1L, "npc:2", StimulusType.WORLD_EVENT));
    }

    // ==================== Event triggering (action-class stimuli 2 and 3) ====================

    @Test
    void onEvent_importanceAboveThresholdTriggersParticipant() {
        List<ActorCharacter> chars = List.of(newChar(1L, "甲", "王都酒馆", 10L));
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(eq(1L), eq(0))).thenReturn(chars);
        ActorEvent e = newEvent(1L, "world", 3, "npc:1", 10L, "王都酒馆", "location");
        e.setTitle("集市异动");
        service.onEvent(e.toView());
        service.awaitIdle(2000);

        assertEquals(1, triggeredCtxs.size());
        DecisionContext ctx = triggeredCtxs.get(0);
        assertEquals("world_event", ctx.stimulusType());
        assertNotNull(ctx.stimulusText());
        assertTrue(ctx.stimulusText().contains("集市异动"));
        assertNotNull(ctx.situation(), "刺激文本同时进 situation 供思考决策");
        assertTrue(ctx.reason().startsWith("刺激：world_event："));
        verify(agentRuntime).trigger(eq(AgentTrigger.STIMULUS), eq("npc:1"), any());
    }

    @Test
    void onEvent_importanceBelowThresholdSkips() {
        ActorEvent e = newEvent(1L, "world", 2, "npc:1", null, null, "location");
        service.onEvent(e.toView());
        service.awaitIdle(500);
        assertTrue(triggeredCtxs.isEmpty(), "重要度 2 < 阈值 3 → 只记录不触发");
    }

    @Test
    void onEvent_actionKindMapsNpcActionStimulus() {
        // Chaining is on by default, which takes over kind=action entirely; this case turns chaining off
        // explicitly to verify the old NPC_ACTION path still works
        props.setChainReactionEnabled(false);
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(eq(1L), eq(0)))
                .thenReturn(List.of(newChar(1L, "甲", "王都酒馆", 10L)));
        ActorEvent e = newEvent(1L, "action", 4, "npc:1", 10L, "王都酒馆", "location");
        e.setTitle("甲在酒馆与乙交谈");
        service.onEvent(e.toView());
        service.awaitIdle(2000);
        assertEquals(1, triggeredCtxs.size());
        assertEquals("npc_action", triggeredCtxs.get(0).stimulusType());
    }

    @Test
    void onEvent_actionKindExcludesActorSelf() {
        // Chaining is on by default, which takes over kind=action entirely; this case turns chaining off
        // explicitly to verify that the old path still excludes the actor itself
        props.setChainReactionEnabled(false);
        // Another character acts: the actor itself is not triggered (characterId=73 maps to special:73, which is
        // excluded) and only the others present react
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(eq(1L), eq(0)))
                .thenReturn(List.of(newChar(73L, "甲", "王都酒馆", 10L), newChar(74L, "乙", "王都酒馆", 10L)));
        ActorEvent e = newEvent(1L, "action", 4, "npc:73", 10L, "王都酒馆", "location");
        e.setCharacterId(73L);
        e.setTitle("甲前往城东粮仓协助抢救");
        service.onEvent(e.toView());
        service.awaitIdle(2000);
        assertEquals(1, triggeredCtxs.size(), "行动者自身被排除，仅同地点其他角色（乙 special:74）触发");
        verify(agentRuntime).trigger(eq(AgentTrigger.STIMULUS), eq("npc:74"), any());
        verify(agentRuntime, never()).trigger(eq(AgentTrigger.STIMULUS), eq("npc:73"), any());
    }

    @Test
    void onEvent_actionKindSkippedWhenChainEnabled() {
        // Chaining (user decision Q9) is on by default, so the kind=action event branch is skipped: same-location
        // triggering is taken over by ChainReactionService, which prevents NPC_ACTION and CHAIN_REACTION double firing
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(eq(1L), eq(0)))
                .thenReturn(List.of(newChar(1L, "甲", "王都酒馆", 10L), newChar(2L, "乙", "王都酒馆", 10L)));
        ActorEvent e = newEvent(1L, "action", 4, "npc:1", 10L, "王都酒馆", "location");
        e.setTitle("甲在酒馆与乙交谈");
        service.onEvent(e.toView());
        service.awaitIdle(2000);
        assertTrue(triggeredCtxs.isEmpty(), "链式开启：kind=action 事件分支不直接触发（由链式接管）");
        verify(agentRuntime, never()).trigger(any(), any(), any());
    }

    @Test
    void onEvent_globalBroadcastsToAllSpecial() {
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(eq(1L), eq(0)))
                .thenReturn(List.of(newChar(1L, "甲", "王都酒馆", 10L), newChar(2L, "乙", "城东市场", 11L)));
        ActorEvent e = newEvent(1L, "world", 5, null, null, null, "global");
        service.onEvent(e.toView());
        service.awaitIdle(2000);
        assertEquals(2, triggeredCtxs.size(), "global 事件触发全部特殊 NPC 即时决策");
    }

    // ==================== Cooldown and budget (cost guard rails) ====================

    @Test
    void onStimulus_cooldownBlocksSameSourceWithinWindow() {
        // The urgency escalation entry point controls game seconds precisely at engine tick granularity: triggered at
        // second 1000, the same source at second 1300 (+300, still inside the 600-second cooldown) is intercepted
        service.onStateUrgencyRise(1L, "npc:1", 0, 2, 1000L);
        service.awaitIdle(2000);
        service.onStateUrgencyRise(1L, "npc:1", 1, 2, 1300L);
        service.awaitIdle(2000);
        assertEquals(1, triggeredCtxs.size(), "同角色同刺激源 10 游戏分钟内第二次被冷却拦截");
    }

    @Test
    void onStimulus_cooldownExpiresAfterWindow() {
        // Triggered at second 1000 and again at second 2000 (+1000, past the 600-second cooldown), the same source
        // fires a second time
        service.onStateUrgencyRise(1L, "npc:1", 0, 2, 1000L);
        service.awaitIdle(2000);
        service.onStateUrgencyRise(1L, "npc:1", 1, 2, 2000L);
        service.awaitIdle(2000);
        assertEquals(2, triggeredCtxs.size(), "冷却期过后同源再次触发");
    }

    @Test
    void onStimulus_differentSourceNotBlockedByCooldown() {
        // Same character: once state_urgency has fired, world_event, a different stimulus source, is not blocked by
        // the same cooldown key
        service.onStateUrgencyRise(1L, "npc:1", 0, 2, 1000L);
        service.awaitIdle(2000);
        service.onStimulus(1L, "npc:1", StimulusType.WORLD_EVENT, "集市异动", 1300L);
        service.awaitIdle(2000);
        assertEquals(2, triggeredCtxs.size(), "不同刺激源独立冷却");
    }

    @Test
    void onEvent_sameGameHourDedupByCooldown() {
        // Events resolve at gameHour granularity: two same-source events inside one game hour carry the same
        // gameSecond, so the cooldown debounce intercepts the second one
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(eq(1L), eq(0)))
                .thenReturn(List.of(newChar(1L, "甲", "王都酒馆", 10L)));
        ActorEvent e1 = newEvent(1L, "world", 4, "npc:1", null, null, "location");
        e1.setGameHour(100L);
        ActorEvent e2 = newEvent(1L, "world", 4, "npc:1", null, null, "location");
        e2.setGameHour(100L);
        service.onEvent(e1.toView());
        service.awaitIdle(2000);
        service.onEvent(e2.toView());
        service.awaitIdle(2000);
        assertEquals(1, triggeredCtxs.size(), "同游戏小时同源事件被冷却防抖拦截");
        // Across game hours, two hours apart and well past 600 seconds, the same source may fire again
        ActorEvent e3 = newEvent(1L, "world", 4, "npc:1", null, null, "location");
        e3.setGameHour(102L);
        service.onEvent(e3.toView());
        service.awaitIdle(2000);
        assertEquals(2, triggeredCtxs.size(), "跨游戏小时冷却已过允许再次触发");
    }

    @Test
    void onStimulus_urgentBypassesCooldown() throws Exception {
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(eq(1L), eq(0)))
                .thenReturn(List.of(newChar(1L, "甲", "王都酒馆", 10L)));
        // The character's current urgency is 3, a health emergency, so the cooldown can be overridden
        when(npcStatePort.innerStateOf(eq(1L), eq("npc:1")))
                .thenReturn(new com.holzyn.actor.shared.dto.character.NpcInnerStateView(
                        null, null, null, null, null, null, null, null, null, null, null, 3, null, null, null));
        ActorEvent e1 = newEvent(1L, "world", 4, "npc:1", null, null, "location");
        e1.setGameHour(100L);
        ActorEvent e2 = newEvent(1L, "world", 4, "npc:1", null, null, "location");
        e2.setGameHour(105L);
        service.onEvent(e1.toView());
        service.awaitIdle(2000);
        service.onEvent(e2.toView());
        service.awaitIdle(2000);
        assertEquals(2, triggeredCtxs.size(), "紧急状态（urgency≥2）突破冷却");
    }

    @Test
    void onStimulus_budgetWindowExhaustedSkips() {
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(eq(1L), eq(0)))
                .thenReturn(List.of(newChar(1L, "甲", "王都酒馆", 10L)));
        // The engine tick window exists and its budget is already spent, so the call is skipped; the window is shared
        // with the periodic channel and the guard rail applies
        when(budgetGuard.budgetTotal(1L)).thenReturn(5);
        when(budgetGuard.remaining(1L)).thenReturn(0);
        ActorEvent e = newEvent(1L, "world", 4, "npc:1", null, null, "location");
        service.onEvent(e.toView());
        service.awaitIdle(1000);
        assertTrue(triggeredCtxs.isEmpty(), "预算窗口内耗尽 → 跳过即时决策");
    }

    @Test
    void onStimulus_noBudgetWindowPasses() {
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(eq(1L), eq(0)))
                .thenReturn(List.of(newChar(1L, "甲", "王都酒馆", 10L)));
        // No window exists because the engine is idle, so the call passes and the AgentRuntime facade opens the
        // window through ownsTick
        when(budgetGuard.budgetTotal(1L)).thenReturn(-1);
        ActorEvent e = newEvent(1L, "world", 4, "npc:1", null, null, "location");
        service.onEvent(e.toView());
        service.awaitIdle(2000);
        assertEquals(1, triggeredCtxs.size());
    }

    @Test
    void onStimulus_physiologicalUrgeFlowsToTrigger() {
        // Physiological danger-zone interrupt: PHYSIOLOGICAL_URGE runs the standard stimulus pipeline, covering
        // cooldown, budget, interrupt and asynchronous triggering, and the decision context carries the
        // physiological_urge tag
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(eq(1L), eq(0)))
                .thenReturn(List.of(newChar(1L, "甲", "王都酒馆", 10L)));
        when(budgetGuard.budgetTotal(1L)).thenReturn(-1);
        service.onStimulus(1L, "npc:1", StimulusType.PHYSIOLOGICAL_URGE,
                "饿得发慌了，必须马上找东西吃", 3600L);
        service.awaitIdle(2000);
        assertEquals(1, triggeredCtxs.size());
        DecisionContext ctx = triggeredCtxs.get(0);
        assertEquals("physiological_urge", ctx.stimulusType(), "刺激类型编码稳定");
        assertEquals("饿得发慌了，必须马上找东西吃", ctx.stimulusText(), "刺激文本完整进上下文");
        assertTrue(ctx.reason().contains("physiological_urge"));
    }

    @Test
    void onStimulus_crowdRefIgnored() {
        // G1a: the type is no longer encoded in the reference prefix, so npc:12 only counts as a common-type
        // character to be ignored after actor_profile.type=common is looked up
        ActorCharacter common = new ActorCharacter();
        common.setId(12L);
        common.setProjectId(1L);
        common.setType("common");
        when(characterRepository.findById(12L)).thenReturn(java.util.Optional.of(common));
        service.onStimulus(1L, "npc:12", StimulusType.WORLD_EVENT, "刺激", 100L);
        service.awaitIdle(500);
        assertTrue(triggeredCtxs.isEmpty(), "普通型角色不触发即时决策（走分层概率化）");
    }

    @Test
    void onStimulus_disabledSkipsAll() {
        props.setEnabled(false);
        service.onStimulus(1L, "npc:1", StimulusType.WORLD_EVENT, "刺激", 100L);
        service.awaitIdle(500);
        assertTrue(triggeredCtxs.isEmpty());
        verify(agentRuntime, never()).trigger(any(), any(), any());
    }

    // ==================== Urgency escalation (stimulus 1) ====================

    @Test
    void onStateUrgencyRise_riseTriggersRiseOnly() {
        service.onStateUrgencyRise(1L, "npc:1", 0, 2, 3600L);
        service.awaitIdle(2000);
        assertEquals(1, triggeredCtxs.size());
        DecisionContext ctx = triggeredCtxs.get(0);
        assertEquals("state_urgency", ctx.stimulusType());
        assertTrue(ctx.stimulusText().contains("强烈"), "刺激文本含级别描述");
        assertEquals(3600L, ctx.gameSecond());

        triggeredCtxs.clear();
        service.onStateUrgencyRise(1L, "npc:1", 2, 1, 7200L);
        service.onStateUrgencyRise(1L, "npc:1", 2, 2, 10800L);
        service.awaitIdle(1000);
        assertTrue(triggeredCtxs.isEmpty(), "降档/持平不触发（行为连续性）");
    }

    // ==================== Another character approaching (positional stimulus 3) ====================

    @Test
    void onNpcApproach_triggersOthersAtSameLocation() {
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(eq(1L), eq(0)))
                .thenReturn(List.of(newChar(1L, "甲", "王都酒馆", null),
                        newChar(2L, "乙", "王都酒馆", null),
                        newChar(3L, "丙", "城东市场", null)));
        service.onNpcApproach(1L, "npc:1", "王都酒馆", 5000L);
        service.awaitIdle(2000);
        assertEquals(1, triggeredCtxs.size(), "同地点其他角色（乙）触发，移动者（甲）与异地点（丙）不触发");
        DecisionContext ctx = triggeredCtxs.get(0);
        assertEquals("npc_approach", ctx.stimulusType());
        assertTrue(ctx.stimulusText().contains("甲来到了王都酒馆"));
        assertEquals(5000L, ctx.gameSecond());
        verify(agentRuntime).trigger(eq(AgentTrigger.STIMULUS), eq("npc:2"), any());
    }

    @Test
    void onNpcApproach_noOthersAtLocationNoTrigger() {
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(eq(1L), eq(0)))
                .thenReturn(List.of(newChar(1L, "甲", "王都酒馆", null)));
        service.onNpcApproach(1L, "npc:1", "王都酒馆", 5000L);
        service.awaitIdle(500);
        assertTrue(triggeredCtxs.isEmpty(), "无其他在场角色 → 不触发");
    }

    // ==================== Supplemental static event-to-target resolution ====================

    @Test
    void resolveEventTargets_emptyEventOrNullCharsSafe() {
        assertTrue(RealTimeDecisionService.resolveEventTargets(null, List.of()).isEmpty());
        assertTrue(RealTimeDecisionService.resolveEventTargets(newEvent(1L, "world", 4, null, null, null, null).toView(), null).isEmpty());
    }

    @Test
    void urgencyLevelText_clamps() {
        assertEquals("正常", RealTimeDecisionService.urgencyLevelText(0));
        assertEquals("强烈", RealTimeDecisionService.urgencyLevelText(2));
        assertEquals("健康告急", RealTimeDecisionService.urgencyLevelText(3));
        assertEquals("健康告急", RealTimeDecisionService.urgencyLevelText(99), "越界钳制到最高档");
    }

    // ==================== interrupt-and-resume wiring (interrupt records + interruptedPlanId backfill) ====================

    @Test
    void onStimulus_setsInterruptedPlanIdFromInterruptService() {
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(eq(1L), eq(0)))
                .thenReturn(List.of(newChar(1L, "甲", "王都酒馆", 10L)));
        // The interrupt service returns an interrupted plan id, which is backfilled into the reserved field
        // DecisionContext.interruptedPlanId
        when(interruptRecoveryService.interrupt(eq(1L), eq("npc:1"), eq(36000L))).thenReturn(42L);
        ActorEvent e = newEvent(1L, "world", 4, "npc:1", 10L, "王都酒馆", "location");
        e.setGameHour(10L);
        service.onEvent(e.toView());
        service.awaitIdle(2000);
        assertEquals(1, triggeredCtxs.size());
        assertEquals(Long.valueOf(42L), triggeredCtxs.get(0).interruptedPlanId(), "被打断计划 ID 回填 ctx");
        verify(interruptRecoveryService).interrupt(eq(1L), eq("npc:1"), eq(36000L));
    }

    @Test
    void onStimulus_interruptFailureIsolated() {
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(eq(1L), eq(0)))
                .thenReturn(List.of(newChar(1L, "甲", "王都酒馆", 10L)));        // interrupt recording fails, so isolation continues and the immediate decision still fires with interruptedPlanId null
        when(interruptRecoveryService.interrupt(any(), any(), any()))
                .thenThrow(new RuntimeException("打断记录失败"));
        service.onStimulus(1L, "npc:1", StimulusType.WORLD_EVENT, "集市异动", 36000L);
        service.awaitIdle(2000);
        assertEquals(1, triggeredCtxs.size(), "打断失败不阻断即时决策");
        assertNull(triggeredCtxs.get(0).interruptedPlanId());
        verify(agentRuntime).trigger(eq(AgentTrigger.STIMULUS), eq("npc:1"), any());
    }

    @Test
    void onStimulus_interruptServiceNotWiredCtxNull() throws Exception {
        // The interrupt service is not wired and the field stays null: the immediate decision proceeds as usual and
        // interruptedPlanId remains null, matching the behaviour
        java.lang.reflect.Field f = RealTimeDecisionService.class.getDeclaredField("interruptRecoveryService");
        f.setAccessible(true);
        f.set(service, null);
        service.onStimulus(1L, "npc:1", StimulusType.WORLD_EVENT, "集市异动", 36000L);
        service.awaitIdle(2000);
        assertEquals(1, triggeredCtxs.size());
        assertNull(triggeredCtxs.get(0).interruptedPlanId());
    }

    // ==================== smoke-test fix: automatic retry against re-entrancy (concurrent multi-character stimuli) ====================

    @Test
    void triggerWithRetry_retriesWhenReentrantThenSucceeds() {
        props.setStimulusRetryMaxAttempts(3);
        props.setStimulusRetryWaitMs(5);
        // The first attempt is reentrant because another decision holds the slot, the second one succeeds
        Mockito.when(agentRuntime.trigger(any(), any(), any()))
                .thenReturn(AgentResult.reentrant(AgentTrigger.STIMULUS, "npc:1"))
                .thenReturn(AgentResult.success(AgentTrigger.STIMULUS, "npc:1", null, List.of(), "ok"));
        DecisionContext ctx = DecisionContext.builder().projectId(1L).build();
        AgentResult result = service.triggerWithRetry(1L, "npc:1", ctx);
        assertTrue(result.success(), "重试后成功");
        Mockito.verify(agentRuntime, Mockito.times(2)).trigger(any(), any(), any());
    }

    @Test
    void triggerWithRetry_retryExhaustedReturnsLastReentrant() {
        props.setStimulusRetryMaxAttempts(2);
        props.setStimulusRetryWaitMs(2);
        // Always reentrant: the retries run out and the last reentrant result is returned without throwing
        Mockito.when(agentRuntime.trigger(any(), any(), any()))
                .thenReturn(AgentResult.reentrant(AgentTrigger.STIMULUS, "npc:1"));
        AgentResult result = service.triggerWithRetry(1L, "npc:1",
                DecisionContext.builder().projectId(1L).build());
        assertTrue(result.reentrant());
        // One initial attempt plus two retries makes three in total
        Mockito.verify(agentRuntime, Mockito.times(3)).trigger(any(), any(), any());
    }

    @Test
    void triggerWithRetry_zeroAttemptsNoRetry() {
        props.setStimulusRetryMaxAttempts(0);
        Mockito.when(agentRuntime.trigger(any(), any(), any()))
                .thenReturn(AgentResult.reentrant(AgentTrigger.STIMULUS, "npc:1"));
        AgentResult result = service.triggerWithRetry(1L, "npc:1",
                DecisionContext.builder().projectId(1L).build());
        assertTrue(result.reentrant());
        Mockito.verify(agentRuntime, Mockito.times(1)).trigger(any(), any(), any());
    }

    // ==================== personality injection and social differentiation (pre-interrupt probe + personality situation) ====================

    @Test
    void onStimulus_p0ProbeFalseSkipsInterruptAndTrigger() {
        // A routine P0 stimulus without importance: the probe decides not to interrupt, so no interrupt is recorded
        // and no immediate decision fires, which produces the lifelike effect of the character ignoring it
        when(interruptRecoveryService.probeInterrupt(eq(1L), eq("npc:1"), eq(36000L),
                eq("集市异动"), any())).thenReturn(Boolean.FALSE);
        service.onStimulus(1L, "npc:1", StimulusType.WORLD_EVENT, "集市异动", 36000L);
        service.awaitIdle(2000);
        assertTrue(triggeredCtxs.isEmpty(), "探针 FALSE：不触发即时决策");
        verify(interruptRecoveryService, never()).interrupt(any(), any(), any());
        verify(agentRuntime, never()).trigger(any(), any(), any());
    }

    @Test
    void onStimulus_p0ProbeTrueProceedsToInterruptAndTrigger() {
        when(interruptRecoveryService.probeInterrupt(eq(1L), eq("npc:1"), eq(36000L),
                eq("集市异动"), any())).thenReturn(Boolean.TRUE);
        when(interruptRecoveryService.interrupt(eq(1L), eq("npc:1"), eq(36000L))).thenReturn(42L);
        service.onStimulus(1L, "npc:1", StimulusType.WORLD_EVENT, "集市异动", 36000L);
        service.awaitIdle(2000);
        assertEquals(1, triggeredCtxs.size(), "探针 TRUE：继续打断+触发");
        assertEquals(Long.valueOf(42L), triggeredCtxs.get(0).interruptedPlanId());
    }

    @Test
    void onStimulus_p0ProbeUnavailableFallsBackToInterrupt() {
        // The probe AI is unavailable and returns null, so the default interrupt applies as the fallback, following
        // the decision to keep the behaviour because safety comes first
        when(interruptRecoveryService.probeInterrupt(any(), any(), any(), any(), any())).thenReturn(null);
        service.onStimulus(1L, "npc:1", StimulusType.WORLD_EVENT, "集市异动", 36000L);
        service.awaitIdle(2000);
        assertEquals(1, triggeredCtxs.size(), "探针 null → 兜底默认打断继续");
        verify(interruptRecoveryService).interrupt(eq(1L), eq("npc:1"), eq(36000L));
    }

    @Test
    void onEvent_importanceAboveForceThresholdSkipsProbe() {
        // A major P2 event with importance 4 or above skips the probe and always interrupts, safety first per the
        // shared P2 framework
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(eq(1L), eq(0)))
                .thenReturn(List.of(newChar(1L, "甲", "王都酒馆", 10L)));
        ActorEvent e = newEvent(1L, "world", 4, "npc:1", 10L, "王都酒馆", "location");
        e.setGameHour(10L);
        service.onEvent(e.toView());
        service.awaitIdle(2000);
        verify(interruptRecoveryService, never()).probeInterrupt(any(), any(), any(), any(), any());
        assertEquals(1, triggeredCtxs.size());
        verify(interruptRecoveryService).interrupt(eq(1L), eq("npc:1"), eq(36000L));
    }

    @Test
    void onEvent_importance3GoesProbePath() {
        // P0 and P1 events at importance 3 go through the probe, whose null result falls back to the default interrupt
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(eq(1L), eq(0)))
                .thenReturn(List.of(newChar(1L, "甲", "王都酒馆", 10L)));
        ActorEvent e = newEvent(1L, "world", 3, "npc:1", 10L, "王都酒馆", "location");
        e.setGameHour(10L);
        service.onEvent(e.toView());
        service.awaitIdle(2000);
        verify(interruptRecoveryService).probeInterrupt(eq(1L), eq("npc:1"), eq(36000L), any(), any());
        assertEquals(1, triggeredCtxs.size());
    }

    @Test
    void onStimulus_personalitySegmentInjectedIntoSituation() {
        when(interruptRecoveryService.probeInterrupt(any(), any(), any(), any(), any())).thenReturn(null);
        when(personalityInjectionService.buildPersonalitySegment(eq(1L), eq("npc:1"), eq(36000L), any()))
                .thenReturn("我是甲，稳重隐忍；与乙：好友【好感80/信任75/信任】");
        service.onStimulus(1L, "npc:1", StimulusType.WORLD_EVENT, "集市异动", 36000L);
        service.awaitIdle(2000);
        assertEquals(1, triggeredCtxs.size());
        String situation = triggeredCtxs.get(0).situation();
        assertTrue(situation.contains("【Character profile】"), "个性段进情境");
        assertTrue(situation.contains("我是甲，稳重隐忍"), "个性段内容");
        assertTrue(situation.contains("【Stimulus】"), "刺激段");
        assertTrue(situation.contains("集市异动"));
        assertTrue(situation.contains("【Decision request】"), "决策要求指令");
        // The raw stimulus text field is independent and unaffected by personality injection
        assertEquals("集市异动", triggeredCtxs.get(0).stimulusText());
    }

    @Test
    void onStimulus_personalityEmptyKeepsM2Situation() {
        when(personalityInjectionService.buildPersonalitySegment(any(), any(), any(), any())).thenReturn("");
        service.onStimulus(1L, "npc:1", StimulusType.WORLD_EVENT, "集市异动", 36000L);
        service.awaitIdle(2000);
        assertEquals(1, triggeredCtxs.size());
        assertEquals("集市异动", triggeredCtxs.get(0).situation(), "个性段为空 → 情境=纯刺激（M2 行为）");
    }

    @Test
    void onStimulus_personalityServiceNotWiredFallsBack() throws Exception {
        // The personality service is not wired and the field stays null, so the situation falls back to the plain
        // stimulus, matching the behaviour
        java.lang.reflect.Field f = RealTimeDecisionService.class.getDeclaredField("personalityInjectionService");
        f.setAccessible(true);
        f.set(service, null);
        service.onStimulus(1L, "npc:1", StimulusType.WORLD_EVENT, "集市异动", 36000L);
        service.awaitIdle(2000);
        assertEquals(1, triggeredCtxs.size());
        assertEquals("集市异动", triggeredCtxs.get(0).situation());
    }

    @Test
    void onEvent_relatedNamesResolvedForSocialDifferentiation() {
        // The event's character involved is special:4 (Wen Xu), so the related character of the personality block is
        // Wen Xu: social differentiation injects the relationships of related characters first
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(eq(1L), eq(0)))
                .thenReturn(List.of(newChar(1L, "甲", "王都酒馆", 10L), newChar(4L, "温叙", "医馆", 12L)));
        ActorEvent e = newEvent(1L, "world", 3, "npc:4", 12L, "医馆", "location");
        e.setGameHour(10L);
        service.onEvent(e.toView());
        service.awaitIdle(2000);
        verify(personalityInjectionService).buildPersonalitySegment(eq(1L), eq("npc:4"), eq(36000L),
                org.mockito.ArgumentMatchers.argThat(names -> names != null && names.contains("温叙")));
        assertEquals(1, triggeredCtxs.size(), "当事人温叙触发（非 global 不扩散）");
    }

    @Test
    void onEvent_probeDisabledSkipsProbeButStillTriggers() {
        props.setInterruptProbeEnabled(false);
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(eq(1L), eq(0)))
                .thenReturn(List.of(newChar(1L, "甲", "王都酒馆", 10L)));
        ActorEvent e = newEvent(1L, "world", 3, "npc:1", 10L, "王都酒馆", "location");
        e.setGameHour(10L);
        service.onEvent(e.toView());
        service.awaitIdle(2000);
        verify(interruptRecoveryService, never()).probeInterrupt(any(), any(), any(), any(), any());
        assertEquals(1, triggeredCtxs.size(), "探针开关关：直接走 M2 打断+触发");
    }

    // ==================== real-time decision activation gate (off by default, no trigger while inactive) ====================

    @Test
    void onEvent_inactiveProjectSkipsAllTrigger() {
        // Activation gate: the project is inactive, its default state, so even a qualifying importance does not trigger
        when(activationService.isActive(eq(1L))).thenReturn(false);
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(eq(1L), eq(0)))
                .thenReturn(List.of(newChar(1L, "甲", "王都酒馆", 10L)));
        ActorEvent e = newEvent(1L, "world", 5, "npc:1", 10L, "王都酒馆", "location");
        e.setTitle("重大异动");
        service.onEvent(e.toView());
        service.awaitIdle(1000);
        assertTrue(triggeredCtxs.isEmpty(), "未激活项目：刺激不触发即时决策");
        verify(agentRuntime, never()).trigger(any(), any(), any());
    }

    @Test
    void onEvent_activeProjectTriggersNormally() {
        // Activation gate: the project is active, so triggering proceeds normally, matching the existing semantics
        when(activationService.isActive(eq(1L))).thenReturn(true);
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(eq(1L), eq(0)))
                .thenReturn(List.of(newChar(1L, "甲", "王都酒馆", 10L)));
        ActorEvent e = newEvent(1L, "world", 3, "npc:1", 10L, "王都酒馆", "location");
        e.setTitle("集市异动");
        service.onEvent(e.toView());
        service.awaitIdle(2000);
        assertEquals(1, triggeredCtxs.size(), "已激活项目：正常触发");
    }

    @Test
    void onNpcApproach_inactiveProjectSkips() {
        when(activationService.isActive(eq(1L))).thenReturn(false);
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(eq(1L), eq(0)))
                .thenReturn(List.of(newChar(1L, "甲", "王都酒馆", 10L), newChar(2L, "乙", "王都酒馆", 10L)));
        service.onNpcApproach(1L, "npc:1", "王都酒馆", 1000L);
        service.awaitIdle(1000);
        assertTrue(triggeredCtxs.isEmpty(), "未激活项目：靠近刺激不触发");
    }

    @Test
    void onStateUrgencyRise_inactiveProjectSkips() {
        when(activationService.isActive(eq(1L))).thenReturn(false);
        when(npcStatePort.innerStateOf(eq(1L), eq("npc:1"))).thenReturn(null);
        service.onStateUrgencyRise(1L, "npc:1", 0, 2, 1000L);
        service.awaitIdle(1000);
        assertTrue(triggeredCtxs.isEmpty(), "未激活项目：urgency 升档刺激不触发");
    }

    // ==================== chain reaction (onChainReaction) + alone-section injection ====================

    @Test
    void onChainReaction_triggersFullStimulusWithRelatedNames() {
        // A chain reaction: ChainReactionService calls in and the CHAIN_REACTION stimulus enters the full immediate
        // decision pipeline; a routine non-urgent stimulus carries importance=null and therefore goes through the
        // probe, with the related character set to the actor name so social differentiation can inject the relationship
        when(interruptRecoveryService.probeInterrupt(any(), any(), any(), any(), any())).thenReturn(null);
        when(personalityInjectionService.buildPersonalitySegment(any(), any(), any(), any())).thenReturn("我是乙");
        service.onChainReaction(1L, "npc:2", "你看到甲在村口：召集村民清点粮仓", 36000L,
                java.util.List.of("甲"));
        service.awaitIdle(2000);
        assertEquals(1, triggeredCtxs.size());
        DecisionContext ctx = triggeredCtxs.get(0);
        assertEquals("chain_reaction", ctx.stimulusType(), "链式反应刺激类型编码");
        assertTrue(ctx.stimulusText().contains("你看到甲在村口"));
        assertTrue(ctx.situation().contains("我是乙"), "个性段进情境");
        // The related character, the actor name here, is passed into the personality block assembly, which is the
        // data basis for social differentiation
        verify(personalityInjectionService).buildPersonalitySegment(eq(1L), eq("npc:2"), eq(36000L),
                org.mockito.ArgumentMatchers.argThat(names -> names != null && names.contains("甲")));
        verify(agentRuntime).trigger(eq(AgentTrigger.STIMULUS), eq("npc:2"), any());
    }

    @Test
    void onChainReaction_inactiveProjectSkips() {
        when(activationService.isActive(eq(1L))).thenReturn(false);
        service.onChainReaction(1L, "npc:2", "你看到甲在村口：召集村民", 36000L, java.util.List.of("甲"));
        service.awaitIdle(1000);
        assertTrue(triggeredCtxs.isEmpty(), "未激活项目：链式反应不触发");
    }

    @Test
    void onStimulus_solitudeSegmentAppendedWhenAlone() throws Exception {
        // aloneness (user decision Q10): the aloneness check passes, so an aloneness section is appended to the
        // situation and the AI decides the solitary behaviour
        SolitudeService solitudeService = Mockito.mock(SolitudeService.class);
        when(solitudeService.solitudeSegment(eq(1L), eq("npc:1")))
                .thenReturn("【Alone】此刻四周没有旁人，只有你独自一人");
        java.lang.reflect.Field f = RealTimeDecisionService.class.getDeclaredField("solitudeService");
        f.setAccessible(true);
        f.set(service, solitudeService);
        when(personalityInjectionService.buildPersonalitySegment(any(), any(), any(), any())).thenReturn("");
        service.onStimulus(1L, "npc:1", StimulusType.WORLD_EVENT, "集市异动", 36000L);
        service.awaitIdle(2000);
        assertEquals(1, triggeredCtxs.size());
        assertTrue(triggeredCtxs.get(0).situation().contains("【Alone】"),
                "独处时情境含【Alone】段");
        assertTrue(triggeredCtxs.get(0).situation().contains("集市异动"), "刺激原文仍保留");
    }

    @Test
    void onStimulus_solitudeSegmentSkippedWhenNotAlone() throws Exception {
        // Not alone, the service returns an empty string, so the situation carries no aloneness section and the
        // behaviour matches
        SolitudeService solitudeService = Mockito.mock(SolitudeService.class);
        when(solitudeService.solitudeSegment(any(), any())).thenReturn("");
        java.lang.reflect.Field f = RealTimeDecisionService.class.getDeclaredField("solitudeService");
        f.setAccessible(true);
        f.set(service, solitudeService);
        when(personalityInjectionService.buildPersonalitySegment(any(), any(), any(), any())).thenReturn("");
        service.onStimulus(1L, "npc:1", StimulusType.WORLD_EVENT, "集市异动", 36000L);
        service.awaitIdle(2000);
        assertEquals(1, triggeredCtxs.size());
        assertEquals("集市异动", triggeredCtxs.get(0).situation(), "非独处 → 纯刺激情境");
    }

    @Test
    void onStimulus_environmentUsesDedicatedLongerCooldown() {
        // environment stimulus guard rail: ENVIRONMENT has its own cooldown key and duration, 30 game minutes 
        // default against 10 for ordinary stimuli, so 600 seconds (10 minutes) later the environment stimulus is still
        // inside its 30-minute cooldown and is intercepted while an ordinary stimulus is already past its own cooldown
        props.setEnvironmentCooldownGameMinutes(30);
        props.setCooldownGameMinutes(10);
        service.onStimulus(1L, "npc:1", StimulusType.ENVIRONMENT, "天气变化：晴 → 暴雨", 1000L);
        service.awaitIdle(2000);
        // 600 seconds later sits exactly on the ordinary cooldown boundary: the environment stimulus is still
        // intercepted because its 30-minute window has not elapsed
        service.onStimulus(1L, "npc:1", StimulusType.ENVIRONMENT, "天气变化：暴雨 → 雾", 1600L);
        service.awaitIdle(2000);
        assertEquals(1, triggeredCtxs.size(), "ENVIRONMENT 独立冷却 30 分钟内第二次被拦截");
        // An ordinary stimulus uses its own key and is unaffected by the environment cooldown
        service.onStimulus(1L, "npc:1", StimulusType.WORLD_EVENT, "集市异动", 1600L);
        service.awaitIdle(2000);
        assertEquals(2, triggeredCtxs.size(), "普通刺激独立冷却键不被环境冷却挤占");
        // Triggers again once the environment cooldown expires, 30 minutes or 1800 seconds later
        service.onStimulus(1L, "npc:1", StimulusType.ENVIRONMENT, "天气变化：雾 → 晴", 1000L + 1800L);
        service.awaitIdle(2000);
        assertEquals(3, triggeredCtxs.size(), "环境冷却过后允许再次触发");
    }

    // ====================.5 micro-layer wiring: AI intensity tiers in real-time decisions ====================

    /** Builds a tier gate over a mocked engine row and injects it into the service. */
    private AiIntensityGate gateOf(String level) throws Exception {
        com.holzyn.actor.shared.port.world.WorldEngineConfigPort config =
                Mockito.mock(com.holzyn.actor.shared.port.world.WorldEngineConfigPort.class);
        when(config.intensityOf(1L)).thenReturn(level);
        AiIntensityGate gate = new AiIntensityGate(config);
        java.lang.reflect.Field f = RealTimeDecisionService.class.getDeclaredField("aiIntensityGate");
        f.setAccessible(true);
        f.set(service, gate);
        return gate;
    }

    /**
     * The programmatic tier skips the pre-interrupt AI probe and makes no AI call at all, letting P0 and P1 use the
     * default interrupt, while the immediate decision still fires and is handled by the programmatic AgentRuntime
     * decision.
     */
    @Test
    void onEvent_programmaticSkipsProbeButStillTriggers() throws Exception {
        gateOf("programmatic");
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(eq(1L), eq(0)))
                .thenReturn(List.of(newChar(1L, "甲", "王都酒馆", 10L)));
        ActorEvent e = newEvent(1L, "world", 3, "npc:1", 10L, "王都酒馆", "location");
        e.setTitle("集市异动");

        service.onEvent(e.toView());
        service.awaitIdle(2000);

        verify(interruptRecoveryService, never()).probeInterrupt(any(), any(), any(), any(), any());
        assertEquals(1, triggeredCtxs.size(), "programmatic 档跳过探针但仍触发即时决策（程序化兜底）");
    }

    /** The full tier, the standard one, still runs the pre-interrupt AI probe for P0 and P1 as a regression check. */
    @Test
    void onEvent_fullStillProbes() throws Exception {
        gateOf("full");
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(eq(1L), eq(0)))
                .thenReturn(List.of(newChar(1L, "甲", "王都酒馆", 10L)));
        ActorEvent e = newEvent(1L, "world", 3, "npc:1", 10L, "王都酒馆", "location");
        e.setTitle("集市异动");

        service.onEvent(e.toView());
        service.awaitIdle(2000);

        verify(interruptRecoveryService, Mockito.times(1))
                .probeInterrupt(any(), any(), any(), any(), any());
        assertEquals(1, triggeredCtxs.size());
    }

    /** The light tier passes only the first half of the shared engine window, halving the budget: the second half is skipped while the first half passes. */
    @Test
    void onNpcApproach_lightOnlyUsesFirstHalfOfSharedWindow() throws Exception {
        gateOf("light");
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(eq(1L), eq(0)))
                .thenReturn(List.of(newChar(1L, "甲", "王都酒馆", null),
                        newChar(2L, "乙", "王都酒馆", null)));
        // A window total of 10 with 4 remaining, at most ceil(10 x 0.5) = 5, is skipped by the light tier
        when(budgetGuard.budgetTotal(1L)).thenReturn(10);
        when(budgetGuard.remaining(1L)).thenReturn(4);
        service.onNpcApproach(1L, "npc:1", "王都酒馆", 5000L);
        service.awaitIdle(1000);
        assertTrue(triggeredCtxs.isEmpty(), "light 档共享窗口后半（剩余≤一半）跳过即时决策");
        // With 6 remaining, above that threshold, the light tier passes
        when(budgetGuard.remaining(1L)).thenReturn(6);
        service.onNpcApproach(1L, "npc:1", "王都酒馆", 6000L);
        service.awaitIdle(2000);
        assertEquals(1, triggeredCtxs.size(), "light 档共享窗口前半放行即时决策");
    }

    /** The max tier passes even when the budget window is spent, since every AI call must run with no budget limit. */
    @Test
    void onNpcApproach_maxPassesBudgetPreCheck() throws Exception {
        gateOf("max");
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(eq(1L), eq(0)))
                .thenReturn(List.of(newChar(1L, "甲", "王都酒馆", null),
                        newChar(2L, "乙", "王都酒馆", null)));
        when(budgetGuard.budgetTotal(1L)).thenReturn(10);
        when(budgetGuard.remaining(1L)).thenReturn(0);

        service.onNpcApproach(1L, "npc:1", "王都酒馆", 5000L);
        service.awaitIdle(2000);

        assertEquals(1, triggeredCtxs.size(), "max 档预算耗尽仍放行即时决策（全 AI 必调）");
    }

    /** The programmatic tier also passes when the budget window is spent, because a programmatic decision consumes no budget. */
    @Test
    void onNpcApproach_programmaticPassesBudgetPreCheck() throws Exception {
        gateOf("programmatic");
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(eq(1L), eq(0)))
                .thenReturn(List.of(newChar(1L, "甲", "王都酒馆", null),
                        newChar(2L, "乙", "王都酒馆", null)));
        when(budgetGuard.budgetTotal(1L)).thenReturn(10);
        when(budgetGuard.remaining(1L)).thenReturn(0);

        service.onNpcApproach(1L, "npc:1", "王都酒馆", 5000L);
        service.awaitIdle(2000);

        assertEquals(1, triggeredCtxs.size(), "programmatic 档预算耗尽仍放行（决策零 AI 不耗预算）");
    }
}
