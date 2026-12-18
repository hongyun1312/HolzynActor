package com.holzyn.actor.domain.agent.runtime;

import com.holzyn.actor.domain.agent.event.WorldEventBus;
import com.holzyn.actor.domain.npc.profile.entity.ActorCharacter;
import com.holzyn.actor.domain.npc.profile.repository.ActorCharacterRepository;
import com.holzyn.actor.domain.npc.state.service.NpcStateService;
import com.holzyn.actor.domain.world.entity.ActorEvent;
import com.holzyn.actor.shared.dto.world.WorldFrameSnapshot;
import com.holzyn.actor.shared.port.world.WorldFramePort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for the environmental stimulus service, of the real-time behavioural decision system, in the same package
 * domain/agent/runtime.
 *
 * It verifies the pure frame diff logic, covering weather changes, new areas, temperature changes, added environmental
 * changes, skips when nothing changed, macro events excluded from the diff and the guardrail on the number of entries; the
 * area matching; and the instance chain, where a global weather change drives an immediate decision for every special NPC
 * and an area change drives the NPCs of that area, with frame fingerprints keeping the work idempotent, the daily AI
 * budget guardrail, the special handling of diffusion arrival events and the light AI budget gate of the crowd.
 *
 * The design reference is section 7 of the development path V1.0 for the real-time behavioural decision system, plus
 * user decisions Q2, Q3, Q4 and Q5.
 */
class EnvironmentStimulusServiceTest {

    private RealtimeDecisionProperties props;
    private WorldEventBus worldEventBus;
    private RealTimeDecisionService realTimeDecisionService;
    private ActorCharacterRepository characterRepository;
    private WorldFramePort worldFramePort;
    private BudgetGuard budgetGuard;
    private EnvironmentStimulusService service;

    @BeforeEach
    void setUp() throws Exception {
        props = new RealtimeDecisionProperties();
        worldEventBus = Mockito.mock(WorldEventBus.class);
        realTimeDecisionService = Mockito.mock(RealTimeDecisionService.class);
        characterRepository = Mockito.mock(ActorCharacterRepository.class);
        worldFramePort = Mockito.mock(WorldFramePort.class);
        budgetGuard = Mockito.mock(BudgetGuard.class);
        when(budgetGuard.tryConsume(any())).thenReturn(true);

        // the target characters are read only through CharacterQueryPort, with the real adapter wrapping the mock
        // repository.
        service = new EnvironmentStimulusService(props, worldEventBus, realTimeDecisionService,
                com.holzyn.actor.testsupport.ViewFixtures.queryPort(characterRepository, null),
                worldFramePort, budgetGuard);
        // No special NPCs and no crowd by default, which avoids the mock returning null.
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(any(), any())).thenReturn(List.of());
    }

    // ==================== Pure frame diff logic (static) ====================

    private static WorldFrameSnapshot frame(Map<String, WorldFrameSnapshot.WeatherEntry> weather,
                                                    List<WorldFrameSnapshot.EnvChange> env) {
        return new WorldFrameSnapshot(1L, weather, List.of(),
                List.of(), env, null, new ArrayList<>());
    }

    @Test
    void diffFrames_weatherChangeDetected() {
        Map<String, WorldFrameSnapshot.WeatherEntry> prevW = new LinkedHashMap<>();
        prevW.put("青禾村", new WorldFrameSnapshot.WeatherEntry("晴", 15d, null));
        Map<String, WorldFrameSnapshot.WeatherEntry> currW = new LinkedHashMap<>();
        currW.put("青禾村", new WorldFrameSnapshot.WeatherEntry("暴雨", 15d, null));
        List<EnvironmentStimulusService.EnvChangeEntry> diff =
                EnvironmentStimulusService.diffFrames(frame(prevW, List.of()), frame(currW, List.of()), 5);
        assertEquals(1, diff.size());
        assertEquals("weather:青禾村", diff.get(0).key());
        assertEquals(null, diff.get(0).region(), "天气变化按全局定位（天空级现象，覆盖整个区域）");
        assertTrue(diff.get(0).text().contains("晴"));
        assertTrue(diff.get(0).text().contains("暴雨"));
    }

    @Test
    void diffFrames_weatherUnchangedSkipped() {
        Map<String, WorldFrameSnapshot.WeatherEntry> w = new LinkedHashMap<>();
        w.put("青禾村", new WorldFrameSnapshot.WeatherEntry("晴", 15d, null));
        List<EnvironmentStimulusService.EnvChangeEntry> diff =
                EnvironmentStimulusService.diffFrames(frame(w, List.of()), frame(w, List.of()), 5);
        assertTrue(diff.isEmpty(), "天气未变不触发");
    }

    @Test
    void diffFrames_temperatureChangeDetected() {
        Map<String, WorldFrameSnapshot.WeatherEntry> prevW = new LinkedHashMap<>();
        prevW.put("青禾村", new WorldFrameSnapshot.WeatherEntry("晴", 15d, null));
        Map<String, WorldFrameSnapshot.WeatherEntry> currW = new LinkedHashMap<>();
        currW.put("青禾村", new WorldFrameSnapshot.WeatherEntry("晴", 25d, null));
        List<EnvironmentStimulusService.EnvChangeEntry> diff =
                EnvironmentStimulusService.diffFrames(frame(prevW, List.of()), frame(currW, List.of()), 5);
        assertEquals(1, diff.size(), "温差 ≥5° 视为天气变化");
        assertTrue(diff.get(0).text().contains("25°"));
    }

    @Test
    void diffFrames_newRegionDetected() {
        Map<String, WorldFrameSnapshot.WeatherEntry> prevW = new LinkedHashMap<>();
        prevW.put("青禾村", new WorldFrameSnapshot.WeatherEntry("晴", 15d, null));
        Map<String, WorldFrameSnapshot.WeatherEntry> currW = new LinkedHashMap<>();
        currW.put("青禾村", new WorldFrameSnapshot.WeatherEntry("晴", 15d, null));
        currW.put("后山", new WorldFrameSnapshot.WeatherEntry("雾", null, null));
        List<EnvironmentStimulusService.EnvChangeEntry> diff =
                EnvironmentStimulusService.diffFrames(frame(prevW, List.of()), frame(currW, List.of()), 5);
        assertEquals(1, diff.size(), "新增区域视为变化");
        assertEquals("weather:后山", diff.get(0).key());
    }

    @Test
    void diffFrames_envChangeNewDetected() {
        List<WorldFrameSnapshot.EnvChange> currEnv = List.of(
                new WorldFrameSnapshot.EnvChange("集市", "摊贩匆匆收摊", "人流减少"));
        List<EnvironmentStimulusService.EnvChangeEntry> diff =
                EnvironmentStimulusService.diffFrames(frame(Map.of(), List.of()),
                        frame(Map.of(), currEnv), 5);
        assertEquals(1, diff.size());
        assertTrue(diff.get(0).key().startsWith("env:"));
        assertEquals("集市", diff.get(0).region());
        assertTrue(diff.get(0).text().contains("摊贩匆匆收摊"));
    }

    @Test
    void diffFrames_envChangeExistingSkipped() {
        List<WorldFrameSnapshot.EnvChange> env = List.of(
                new WorldFrameSnapshot.EnvChange("集市", "摊贩匆匆收摊", "人流减少"));
        List<EnvironmentStimulusService.EnvChangeEntry> diff =
                EnvironmentStimulusService.diffFrames(frame(Map.of(), env), frame(Map.of(), env), 5);
        assertTrue(diff.isEmpty(), "已存在的环境变化不重复触发");
    }

    @Test
    void diffFrames_capLimit() {
        Map<String, WorldFrameSnapshot.WeatherEntry> prevW = new LinkedHashMap<>();
        Map<String, WorldFrameSnapshot.WeatherEntry> currW = new LinkedHashMap<>();
        currW.put("甲", new WorldFrameSnapshot.WeatherEntry("雨", null, null));
        currW.put("乙", new WorldFrameSnapshot.WeatherEntry("雨", null, null));
        currW.put("丙", new WorldFrameSnapshot.WeatherEntry("雨", null, null));
        List<EnvironmentStimulusService.EnvChangeEntry> diff =
                EnvironmentStimulusService.diffFrames(frame(prevW, List.of()), frame(currW, List.of()), 2);
        assertEquals(2, diff.size(), "单帧 diff 条数上限护栏②生效");
    }

    @Test
    void diffFrames_macroEventsNotDiffed() {
        // Differences from macro events are not diffed per frame, because the event channel already triggers globally
        // at severity 3 and above, and doing both would trigger twice.
        WorldFrameSnapshot prev = new WorldFrameSnapshot(1L, Map.of(),
                List.of(new WorldFrameSnapshot.MacroEvent("E1", "异动", "集市", 2, "旧摘要", 1L, 3L, List.of("集市"))),
                List.of(), List.of(), null, new ArrayList<>());
        WorldFrameSnapshot curr = new WorldFrameSnapshot(1L, Map.of(),
                List.of(new WorldFrameSnapshot.MacroEvent("E2", "异动", "集市", 4, "新摘要", 1L, 3L, List.of("集市"))),
                List.of(), List.of(), null, new ArrayList<>());
        assertTrue(EnvironmentStimulusService.diffFrames(prev, curr, 5).isEmpty(), "宏观事件差异不做帧 diff");
    }

    @Test
    void matchesRegionVariants() {
        assertTrue(EnvironmentStimulusService.matchesRegion("青禾村·集市", "青禾村"), "地点包含区域");
        assertTrue(EnvironmentStimulusService.matchesRegion("集市", "青禾村·集市"), "区域包含地点");
        assertTrue(EnvironmentStimulusService.matchesRegion("集市", " 集市 "), "归一化相等（trim）");
        assertFalse(EnvironmentStimulusService.matchesRegion("村口牌坊", "后山"), "无关区域不匹配");
        assertFalse(EnvironmentStimulusService.matchesRegion(null, "青禾村"), "空地点不匹配");
        assertFalse(EnvironmentStimulusService.matchesRegion("集市", null), "空区域不匹配");
    }

    // ==================== Instance chain ====================

    private ActorCharacter newChar(Long id, String name, String location) {
        ActorCharacter c = new ActorCharacter();
        c.setId(id);
        c.setName(name);
        c.setLocation(location);
        c.setProjectId(1L);
        c.setDeleted(0);
        return c;
    }

    private static WorldFrameSnapshot weatherFrame(Map<String, WorldFrameSnapshot.WeatherEntry> weather) {
        return new WorldFrameSnapshot(1L, weather, List.of(), List.of(), List.of(), null, new ArrayList<>());
    }

    @Test
    void onFrameChanged_globalWeatherTriggersAllSpecial() {
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(eq(1L), eq(0)))
                .thenReturn(List.of(newChar(1L, "甲", "集市"), newChar(2L, "乙", "村口牌坊")));
        Map<String, WorldFrameSnapshot.WeatherEntry> prevW = new LinkedHashMap<>();
        prevW.put("青禾村", new WorldFrameSnapshot.WeatherEntry("晴", 15d, null));
        Map<String, WorldFrameSnapshot.WeatherEntry> currW = new LinkedHashMap<>();
        currW.put("青禾村", new WorldFrameSnapshot.WeatherEntry("暴雨", 15d, null));
        service.onFrameChanged(1L, weatherFrame(prevW), weatherFrame(currW), 100000L);
        verify(realTimeDecisionService).onStimulus(eq(1L), eq("npc:1"), eq(StimulusType.ENVIRONMENT), anyString(), eq(100000L));
        verify(realTimeDecisionService).onStimulus(eq(1L), eq("npc:2"), eq(StimulusType.ENVIRONMENT), anyString(), eq(100000L));
    }

    @Test
    void onFrameChanged_fingerprintIdempotent() {
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(eq(1L), eq(0)))
                .thenReturn(List.of(newChar(1L, "甲", "集市")));
        Map<String, WorldFrameSnapshot.WeatherEntry> prevW = new LinkedHashMap<>();
        prevW.put("青禾村", new WorldFrameSnapshot.WeatherEntry("晴", 15d, null));
        Map<String, WorldFrameSnapshot.WeatherEntry> currW = new LinkedHashMap<>();
        currW.put("青禾村", new WorldFrameSnapshot.WeatherEntry("暴雨", 15d, null));
        WorldFrameSnapshot prev = weatherFrame(prevW);
        WorldFrameSnapshot curr = weatherFrame(currW);
        service.onFrameChanged(1L, prev, curr, 100000L);
        service.onFrameChanged(1L, prev, curr, 101000L);
        verify(realTimeDecisionService, Mockito.times(1))
                .onStimulus(eq(1L), eq("npc:1"), eq(StimulusType.ENVIRONMENT), anyString(), any());
    }

    @Test
    void onFrameChanged_regionalEnvChangeTriggersRegionOnly() {
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(eq(1L), eq(0)))
                .thenReturn(List.of(newChar(1L, "甲", "集市"), newChar(2L, "乙", "后山")));
        List<WorldFrameSnapshot.EnvChange> currEnv = List.of(
                new WorldFrameSnapshot.EnvChange("集市", "摊贩匆匆收摊", "人流减少"));
        WorldFrameSnapshot curr = new WorldFrameSnapshot(1L, Map.of(), List.of(),
                List.of(), currEnv, null, new ArrayList<>());
        service.onFrameChanged(1L, weatherFrame(Map.of()), curr, 100000L);
        verify(realTimeDecisionService).onStimulus(eq(1L), eq("npc:1"), eq(StimulusType.ENVIRONMENT), anyString(), eq(100000L));
        verify(realTimeDecisionService, never())
                .onStimulus(eq(1L), eq("npc:2"), eq(StimulusType.ENVIRONMENT), anyString(), any());
    }

    @Test
    void onFrameChanged_dailyBudgetExhaustedSkips() {
        props.setEnvironmentDailyMax(1);
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(eq(1L), eq(0)))
                .thenReturn(List.of(newChar(1L, "甲", "集市")));
        Map<String, WorldFrameSnapshot.WeatherEntry> prevW = new LinkedHashMap<>();
        prevW.put("青禾村", new WorldFrameSnapshot.WeatherEntry("晴", 15d, null));
        Map<String, WorldFrameSnapshot.WeatherEntry> currW = new LinkedHashMap<>();
        currW.put("青禾村", new WorldFrameSnapshot.WeatherEntry("暴雨", 15d, null));
        WorldFrameSnapshot prev = weatherFrame(prevW);
        WorldFrameSnapshot curr = weatherFrame(currW);
        service.onFrameChanged(1L, prev, curr, 100000L); // Consumes one unit of the daily budget, so it triggers.
        // The second call carries a new fingerprint, with the weather turning foggy, but the daily budget is exhausted,
        // so it is skipped.
        Map<String, WorldFrameSnapshot.WeatherEntry> currW2 = new LinkedHashMap<>();
        currW2.put("青禾村", new WorldFrameSnapshot.WeatherEntry("雾", 15d, null));
        service.onFrameChanged(1L, curr, weatherFrame(currW2), 106000L);
        verify(realTimeDecisionService, Mockito.times(1))
                .onStimulus(eq(1L), eq("npc:1"), eq(StimulusType.ENVIRONMENT), anyString(), any());
    }

    @Test
    void onFrameChanged_disabledSkips() {
        props.setEnvironmentEnabled(false);
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(eq(1L), eq(0)))
                .thenReturn(List.of(newChar(1L, "甲", "集市")));
        Map<String, WorldFrameSnapshot.WeatherEntry> prevW = new LinkedHashMap<>();
        prevW.put("青禾村", new WorldFrameSnapshot.WeatherEntry("晴", 15d, null));
        Map<String, WorldFrameSnapshot.WeatherEntry> currW = new LinkedHashMap<>();
        currW.put("青禾村", new WorldFrameSnapshot.WeatherEntry("暴雨", 15d, null));
        service.onFrameChanged(1L, weatherFrame(prevW), weatherFrame(currW), 100000L);
        verify(realTimeDecisionService, never()).onStimulus(any(), any(), any(), anyString(), any());
    }

    @Test
    void onEvent_diffusionArrivalTriggersRegionNpc() {
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(eq(1L), eq(0)))
                .thenReturn(List.of(newChar(1L, "甲", "集市"), newChar(2L, "乙", "后山")));
        ActorEvent e = new ActorEvent();
        e.setProjectId(1L);
        e.setKind("world_frame");
        e.setSourceKey("diffusion:1:5:99:集市");
        e.setLocationName("集市");
        e.setTitle("后山灵脉异动传闻");
        e.setGameHour(100L);
        service.onEvent(e.toView());
        verify(realTimeDecisionService).onStimulus(eq(1L), eq("npc:1"), eq(StimulusType.ENVIRONMENT), anyString(), eq(360000L));
        verify(realTimeDecisionService, never())
                .onStimulus(eq(1L), eq("npc:2"), eq(StimulusType.ENVIRONMENT), anyString(), any());
    }

    @Test
    void onEvent_nonDiffusionIgnored() {
        ActorEvent e = new ActorEvent();
        e.setProjectId(1L);
        e.setKind("world_frame");
        e.setSourceKey("frame:1:5:E-5-001");
        e.setLocationName("集市");
        service.onEvent(e.toView());
        verify(realTimeDecisionService, never()).onStimulus(any(), any(), any(), anyString(), any());
    }

    @Test
    void onFrameChanged_crowdReactionBudgetGated() throws Exception {
        // Wires the light AI dependency of the crowd, per user decision Q4: special characters in full and the crowd
        // through a light AI behind a budget gate.
        NpcStateService npcStateService = Mockito.mock(NpcStateService.class);
        java.lang.reflect.Field f = EnvironmentStimulusService.class.getDeclaredField("npcStateService");
        f.setAccessible(true);
        // the field type changed from NpcStateService to the CrowdDrivePort contract, with a provider adapter
        // wrapping it.
        f.set(service, com.holzyn.actor.testsupport.ViewFixtures.crowdDrivePort(npcStateService, characterRepository));
        // The crowd gate decides by reference: only the ordinary NPC 39 may take the light crowd AI, since the npc-side
        // gate always answers false for a special character.
        when(npcStateService.isCrowdAiEligible(any(), eq("npc:39"))).thenReturn(true);
        // made this asynchronous: the crowd decision runs on a virtual thread, so a latch waits for it to land before
        // the assertions.
        java.util.concurrent.CountDownLatch decided = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.atomic.AtomicReference<String> decideThread =
                new java.util.concurrent.atomic.AtomicReference<>();
        when(npcStateService.decideCrowdAction(any(), any(), any(), anyString())).thenAnswer(inv -> {
            decideThread.set(Thread.currentThread().getName());
            decided.countDown();
            return new com.holzyn.actor.domain.npc.state.service.CrowdDecisionParse.CrowdAction(
                    "收摊避雨", "custom", "屋檐下", "环境反应");
        });
        // Fix of waiting only for decide and not for apply meant that, under the load of the full suite, the
        // virtual thread was scheduled away after countDown and verify(applyCrowdAction) found nothing, which is an
        // asynchronous race rather than something the comment normalisation introduced. A second latch now waits for apply
        // before the assertions run.
        java.util.concurrent.CountDownLatch applied = new java.util.concurrent.CountDownLatch(1);
        doAnswer(inv -> {
            applied.countDown();
            return null;
        }).when(npcStateService).applyCrowdAction(any(), any(), any(), anyLong());
        ActorCharacter n = new ActorCharacter();
        n.setId(39L);
        n.setProjectId(1L);
        n.setName("铁匠");
        n.setLocation("集市");
        n.setType("common");
        // the adapter fetches the entity by characterId and projectId and hands it to the npc-side drive.
        when(characterRepository.findByIdAndProjectId(eq(39L), eq(1L))).thenReturn(java.util.Optional.of(n));
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(eq(1L), eq(0)))
                .thenReturn(List.of(newChar(1L, "甲", "集市"), n));
        Map<String, WorldFrameSnapshot.WeatherEntry> prevW = new LinkedHashMap<>();
        prevW.put("青禾村", new WorldFrameSnapshot.WeatherEntry("晴", 15d, null));
        Map<String, WorldFrameSnapshot.WeatherEntry> currW = new LinkedHashMap<>();
        currW.put("青禾村", new WorldFrameSnapshot.WeatherEntry("暴雨", 15d, null));
        service.onFrameChanged(1L, weatherFrame(prevW), weatherFrame(currW), 100000L);
        assertTrue(decided.await(5, java.util.concurrent.TimeUnit.SECONDS),
                "人群反应应在异步执行器内完成（R1 引擎线程不跑同步 AI）");
        assertTrue(applied.await(5, java.util.concurrent.TimeUnit.SECONDS),
                "人群反应 apply 也应在异步执行器内完成（避免 decide/apply 间竞态）");
        // The key assertion: the budget is deducted on the calling thread, which keeps the accounting semantics of the
        // tick window, while the decision runs on another thread so the engine never blocks.
        verify(budgetGuard).tryConsume(1L);
        assertFalse("main".equals(decideThread.get()) || decideThread.get() == null,
                "人群决策不得在调用线程（引擎线程）同步执行，实际线程=" + decideThread.get());
        verify(npcStateService).decideCrowdAction(eq(1L), eq(n), eq(100000L), anyString());
        verify(npcStateService).applyCrowdAction(eq(1L), eq(n), any(), eq(100000L));
    }
}
