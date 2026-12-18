package com.holzyn.actor.domain.npc.state.service;

import com.holzyn.actor.domain.npc.profile.entity.ActorCharacter;
import com.holzyn.actor.domain.npc.state.config.NpcStateProperties;
import com.holzyn.actor.domain.npc.state.entity.ActorNpcState;
import com.holzyn.actor.domain.npc.state.repository.ActorNpcStateRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import com.holzyn.actor.domain.npc.state.service.NpcActivityStateService;
import com.holzyn.actor.domain.npc.state.service.NpcStateService;

/**
 * Unit tests for the NPC state service (state module, domain/npc/state/service, same package).
 *
 * Verifies lazy initialization (row defaults, idempotency, invalid arguments), programmatic decay (all columns for
 * special NPCs, night sleep recovery, the lighter crowd set, boundary clamping, lazy compensation), action recovery
 * mapping (eating, sleeping, toilet and so on), urgency levels and their text, health linkage (erosion and recovery),
 * mood derivation, and the crowd schedule hook that restores energy on rest.
 *
 * Design reference: the NPC state module main development plan V1.0, section 6 (programmatic update model) and
 * section 12.
 */
class NpcStateServiceTest {

    private ActorNpcStateRepository stateRepository;
    private NpcActivityStateService npcActivityStateService;
    private NpcStateProperties props;
    private NpcStateService service;

    /** In-memory stand-in for the state row repository: a saved row can be read back, mimicking real database semantics. */
    private final List<ActorNpcState> stateStore = new ArrayList<>();

    @BeforeEach
    void setUp() throws Exception {
        stateRepository = Mockito.mock(ActorNpcStateRepository.class);
        props = new NpcStateProperties();
        // Repository stand-in: findByProjectIdAndNpcRef reads the in-memory store, while save appends or overwrites and returns the entity
        when(stateRepository.findByProjectIdAndNpcRef(any(), any())).thenAnswer(inv -> {
            Long pid = inv.getArgument(0);
            String ref = inv.getArgument(1);
            return stateStore.stream()
                    .filter(s -> pid.equals(s.getProjectId()) && ref.equals(s.getNpcRef()))
                    .findFirst();
        });
        when(stateRepository.findByProjectIdAndDeletedOrderByIdAsc(any(), any()))
                .thenAnswer(inv -> stateStore);
        when(stateRepository.save(any(ActorNpcState.class))).thenAnswer(inv -> {
            ActorNpcState s = inv.getArgument(0);
            if (s.getId() == null) {
                s.setId((long) (stateStore.size() + 1));
                stateStore.add(s);
            }
            return s;
        });
        com.holzyn.actor.domain.npc.profile.repository.ActorCharacterRepository charRepo =
                Mockito.mock(com.holzyn.actor.domain.npc.profile.repository.ActorCharacterRepository.class);
        com.holzyn.actor.domain.npc.profile.repository.ActorCharacterRepository npcRepo =
                Mockito.mock(com.holzyn.actor.domain.npc.profile.repository.ActorCharacterRepository.class);
        // Used by the lazy row creation walk inside advance and syncProjectStates: default to an empty list so that a mock default of null cannot cause an NPE
        when(charRepo.findByProjectIdAndDeletedOrderByIdAsc(any(), any())).thenReturn(java.util.List.of());
        when(npcRepo.findByProjectIdOrderByIdAsc(any())).thenReturn(java.util.List.of());
        service = new NpcStateService(stateRepository, charRepo, npcRepo, props, randomSource());
        // G1a: the activity runtime state moved from actor_profile to actor_state, so inject an accessor mock whose empty map means everyone is idle
        npcActivityStateService = Mockito.mock(NpcActivityStateService.class);
        java.lang.reflect.Field fState = NpcStateService.class.getDeclaredField("npcActivityStateService");
        fState.setAccessible(true);
        fState.set(service, npcActivityStateService);
        com.holzyn.actor.testsupport.PortStubs.fill(service);
    }

    /**
 * Deterministic random source stub.
     *
     * It only cares that the service can obtain a random stream from the container, not what that stream contains:
     * every derivation returns the same fixed-seed Random. Tests that assert on random behaviour itself always pass
     * their own new Random(seed), because those guard "given this stream, expect this result" and have nothing to do
     * with this stub.
     */
    private static com.holzyn.actor.shared.kernel.DeterministicRandom randomSource() {
        com.holzyn.actor.shared.kernel.DeterministicRandom rnd =
                Mockito.mock(com.holzyn.actor.shared.kernel.DeterministicRandom.class);
        Mockito.when(rnd.randomOf(Mockito.anyString(), Mockito.anyString(), Mockito.anyLong(),
                Mockito.anyString())).thenReturn(new java.util.Random(7L));
        Mockito.when(rnd.randomOf(Mockito.anyLong())).thenReturn(new java.util.Random(7L));
        return rnd;
    }

    private ActorNpcState newState(Long projectId, String npcType, String npcRef, long gameSecond) {
        ActorNpcState s = new ActorNpcState();
        s.setId((long) (stateStore.size() + 1));
        s.setProjectId(projectId);
        s.setNpcType(npcType);
        s.setNpcRef(npcRef);
        s.setGameSecond(gameSecond);
        return s;
    }

    // ==================== Lazy initialization ====================

    @Test
    void ensureState_createsRowWithDefaults() {
        ActorNpcState st = service.ensureState(10L, "special", "npc:5", 3600L);
        assertNotNull(st);
        assertEquals(10L, st.getProjectId());
        assertEquals("special", st.getNpcType());
        assertEquals("npc:5", st.getNpcRef());
        assertEquals(3600L, st.getGameSecond());
        // Defaults from section 5 of the main development plan
        assertEquals(70, st.getHunger());
        assertEquals(70, st.getThirst());
        assertEquals(80, st.getEnergy());
        assertEquals(50, st.getBladder());
        assertEquals(100, st.getHealth());
        assertEquals(90, st.getHygiene());
        assertEquals(60, st.getSocial());
        assertEquals(60, st.getFun());
        assertEquals(80, st.getComfort());
        assertEquals(0.10d, st.getEmotionPleasure());
        assertEquals("calm", st.getDominantEmotion());
        assertEquals(0, st.getUrgencyLevel());
        assertEquals(1, stateStore.size());
    }

    @Test
    void ensureState_isIdempotent() {
        service.ensureState(10L, "special", "npc:5", 3600L);
        ActorNpcState again = service.ensureState(10L, "special", "npc:5", 7200L);
        assertNotNull(again);
        assertEquals(1, stateStore.size(), "重复调用不应重复建行");
        assertEquals(3600L, again.getGameSecond(), "已存在行不应被覆盖游戏时刻");
    }

    @Test
    void ensureState_nullParamsReturnsNull() {
        assertNull(service.ensureState(null, "special", "npc:5", 1L));
        assertNull(service.ensureState(1L, "special", "  ", 1L));
    }

    // ==================== Programmatic decay (pure static) ====================

    @Test
    void applyDecay_specialDaytimeDecaysAllColumns() {
        ActorNpcState st = newState(10L, "special", "npc:5", 0);
        // From 10:00 in daylight (fromSecond = 10*3600) to 12:00, a span of two game hours
        NpcStateService.applyDecay(st, 10L * 3600, 12L * 3600, props);
        // hunger 70-2.4=67.6 rounds to 68, thirst 70-4=66, energy 80-2=78, bladder 50-3=47
        assertEquals(68, st.getHunger());
        assertEquals(66, st.getThirst());
        assertEquals(78, st.getEnergy());
        assertEquals(47, st.getBladder());
        // hygiene 90-0.6=89.4 rounds to 89, social 60-0.8=59.2 rounds to 59, fun 60-1=59
        assertEquals(89, st.getHygiene());
        assertEquals(59, st.getSocial());
        assertEquals(59, st.getFun());
        // comfort does not decay on its own over time
        assertEquals(80, st.getComfort());
    }

    @Test
    void applyDecay_nightRestoresEnergyAndBladderFrozen() {
        ActorNpcState st = newState(10L, "special", "npc:5", 0);
        st.setBladder(70);
        // From 23:00 at night (fromSecond = 23*3600) to 01:00, two game hours inside the sleep window, so energy recovers and bladder does not drop
        NpcStateService.applyDecay(st, 23L * 3600, 25L * 3600, props);
        assertEquals(100, st.getEnergy(), "夜间精力恢复（80+20 封顶 100）");
        assertEquals(70, st.getBladder(), "睡眠时段膀胱不下降");
        assertNotNull(st.getLastSleepGameSecond());
        assertEquals(25L * 3600, st.getLastSleepGameSecond());
    }

    @Test
    void applyDecay_crowdDecaysThirstAndHygieneButNotAllColumns() {
        ActorNpcState st = newState(10L, "common", "npc:8", 0);
        NpcStateService.applyDecay(st, 10L * 3600, 13L * 3600, props);
        // The lighter crowd set: hunger, thirst, hygiene and energy decay while the other columns keep their defaults
        assertEquals(66, st.getHunger());   // 70-1.2*3=66.4 rounds to 66
        assertEquals(77, st.getEnergy());   // 80-3=77
        // D31: thirst and hygiene have to actually move; the old implementation froze both columns at 100 and 90, so a
        // common character who can talk never got thirsty or dirty all day long
        assertTrue(st.getThirst() < 70, "人群口渴必须衰减，实际=" + st.getThirst());
        assertTrue(st.getHygiene() < 90, "人群清洁必须衰减，实际=" + st.getHygiene());
        assertEquals(60, st.getSocial(), "人群社交不衰减");
        assertEquals(100, st.getHealth(), "人群健康不衰减");
        assertEquals(50, st.getBladder(), "人群膀胱不参与（没有如厕动作，算下去只会掉到 0）");
    }

    /**
     * Meals on their own: residents outside the decision chain recover one meal worth of hunger inside a meal window.
     *
     * Regression context: the crowd only runs programmatic routines (rest, walk, stop, talk, with no eating) and the
     * player avatar never enters the decision chain at all, while hunger decays for every character by the hour. In a
     * live run ten residents and one avatar stalled at hunger 0, which the panel showed as a hunger of 0 that never
     * moved.
     */
    @Test
    void applyDecay_crowdEatsAtMealHourWhenHungry() {
        ActorNpcState st = newState(10L, "common", "npc:8", 0);
        st.setHunger(30);
        // Advance one hour from 12:00, inside the 11-14 midday meal window
        NpcStateService.applyDecay(st, 12L * 3600, 13L * 3600, props);
        assertTrue(st.getHunger() >= 65, "窗口内应补回一餐（30 - 1.2 + 40）: " + st.getHunger());
        assertEquals(13L * 3600, st.getLastEatGameSecond(), "要记下最近进食时刻");
    }

    /** Nothing is restored outside a window, because otherwise a character never gets hungry without eating, which is even less convincing than dropping to 0. */
    @Test
    void applyDecay_crowdDoesNotEatOutsideMealHour() {
        ActorNpcState st = newState(10L, "common", "npc:8", 0);
        st.setHunger(30);
        // 15:00, which falls in none of the 6-9, 11-14 and 17-20 windows
        NpcStateService.applyDecay(st, 15L * 3600, 16L * 3600, props);
        assertTrue(st.getHunger() < 30, "窗口外只衰减不补给: " + st.getHunger());
        assertNull(st.getLastEatGameSecond());
    }

    /**
     * Special characters get the same meal fallback: they mostly earn their meals through the decision chain, but
 * someone has to step in once they miss several in a row. In a long live run a special character
     * went 35 game hours without eating while the panel still showed a hunger of 41, which reads to the player as a
     * person who does not eat and does not get hungry.
     */
    @Test
    void applyDecay_specialGetsMealFallbackAtMealHour() {
        ActorNpcState st = newState(10L, "special", "npc:5", 0);
        st.setHunger(30);
        NpcStateService.applyDecay(st, 12L * 3600, 13L * 3600, props);
        assertTrue(st.getHunger() > 30, "特殊角色到饭点也要有人管饭: " + st.getHunger());
    }

    /** The player avatar, whose maintainBody flag is true, stays outside the decision chain and has its meals handled by the world as well. */
    @Test
    void applyDecay_playerAvatarGetsMealMaintenance() {
        ActorNpcState st = newState(10L, "special", "npc:25", 0);
        st.setHunger(5);
        NpcStateService.applyDecay(st, 18L * 3600, 19L * 3600, props, true);
        assertTrue(st.getHunger() >= 40, "化身的饭也要有人管: " + st.getHunger());
    }

    /**
     * The D31 follow-up: the avatar's toilet and washing are handled by the world too, and must not fall all the way
     * to 0.
     *
 * Observed: the avatar stays outside the decision chain and nobody sends it to the toilet or to
     * wash, so bladder and hygiene only dropped, eventually reached 0, and health erosion then drove health to 0.
     * Looking after a body on its behalf always included these two needs.
     */
    @Test
    void applyDecay_playerAvatarKeepsSanitationOffZero() {
        ActorNpcState st = newState(10L, "special", "npc:12", 8L * 3600);
        st.setBladder(10);
        st.setHygiene(15);
        NpcStateService.applyDecay(st, 8L * 3600, 9L * 3600, props, true);
        assertTrue(st.getBladder() >= 25, "化身如厕由世界代劳，不该掉到 0: " + st.getBladder());
        assertTrue(st.getHygiene() >= 30, "化身洗漱由世界代劳，不该掉到 0: " + st.getHygiene());
    }

    /**
     * D40: avatar health is no longer pinned at 0 by erosion and now recovers at the base rate.
     *
 * At close the avatar sat at health 0, because its four needs stayed below the recovery threshold
     * for a long time and erosion only pushed down. An avatar outside the decision chain cannot pull those needs back
     * above 70 on its own, so once health fell it could never rise again.
     */
    @Test
    void applyDecay_playerAvatarHealthNeverStuckAtZero() {
        ActorNpcState st = newState(10L, "special", "npc:12", 8L * 3600);
        st.setHunger(10);
        st.setThirst(10);
        st.setEnergy(10);
        st.setBladder(10);
        st.setHealth(5);
        NpcStateService.applyDecay(st, 8L * 3600, 18L * 3600, props, true);
        assertTrue(st.getHealth() > 5, "化身健康应按基础恢复率回升，实际=" + st.getHealth());
    }

    @Test
    void applyDecay_clampsAtZero() {        ActorNpcState st = newState(10L, "special", "npc:5", 0);
        st.setHunger(5);
        st.setThirst(3);
        // This case only checks that decay never goes negative, so the meal and drink fallbacks are off; otherwise the
        // fallback would pull thirst from 3 back into the thirties and the test would no longer measure decay itself.
        // The fallback behaviour is covered separately by applyDecay_autoDrinkKeepsThirstOffZero.
        props.getPhysio().setAutoMeal(false);
        // A hundred game hours of daylight drive every need far down, to the lower bound of 0
        NpcStateService.applyDecay(st, 12L * 3600, 112L * 3600, props);
        assertEquals(0, st.getHunger());
        assertEquals(0, st.getThirst());
        assertTrue(st.getEnergy() >= 0 && st.getEnergy() <= 100);
    }

    /**
     * A clock jump must not be back-filled in full: the first frame after world start treated hundreds of thousands of
     * game hours as elapsed time, so six core characters opened at health=0 and 144 of 152 actions over two live days were
     * the same "collapse and lie down" fallback. Catch-up is clamped to a few game hours.
     */
    @Test
    void applyDecay_hugeCatchUpClampedToMaxHours() {
        ActorNpcState st = newState(10L, "special", "npc:5", 0);
        // Jump from 0 straight to the world start (~377713 days): without the clamp hunger, thirst and health all reach 0
        NpcStateService.applyDecay(st, 0L, 32_634_259_500L, props);
        assertTrue(st.getHealth() >= 95, "时钟跳变不得把健康打到 0，实际=" + st.getHealth());
        assertTrue(st.getHunger() >= 40, "时钟跳变不得把饥饿打到 0，实际=" + st.getHunger());
        assertTrue(st.getThirst() >= 40, "时钟跳变不得把口渴打到 0，实际=" + st.getThirst());
    }

    /**
     * Health recovery is no longer gated on the bladder: its full value is 50 and the toilet threshold is 55, so the old
     * >= 70 condition could never hold.
     */
    @Test
    void applyDecay_healthRecoversEvenWhenBladderLow() {
        ActorNpcState st = newState(10L, "special", "npc:5", 0);
        st.setHealth(50);
        st.setHunger(85);
        st.setThirst(85);
        st.setEnergy(85);
        st.setBladder(35);
        NpcStateService.applyDecay(st, 10L * 3600, 14L * 3600, props);
        assertTrue(st.getHealth() > 50, "三需达标时健康应回升（膀胱不参与判定），实际=" + st.getHealth());
    }

    /** Thirst fallback: someone hands over water before the meter bottoms out, because otherwise the panel shows a character dying of thirst and still not drinking; a live run had a special character's thirst reach 0. */
    @Test
    void applyDecay_autoDrinkKeepsThirstOffZero() {
        ActorNpcState st = newState(10L, "special", "npc:5", 0);
        st.setThirst(2);
        NpcStateService.applyDecay(st, 3L * 3600, 3L * 3600 + 60, props);
        assertTrue(st.getThirst() > 2, "快见底时应当有人递水: " + st.getThirst());
    }

    @Test
    void applyDecay_taperSlowsInLowRegion() {
        props.getDecay().setTaper(true);
        ActorNpcState st = newState(10L, "special", "npc:5", 0);
        st.setHunger(15); // below the taper threshold of 20
        NpcStateService.applyDecay(st, 10L * 3600, 12L * 3600, props);
        // With taper on, decay in the low range runs at 50 percent, so 15-1.2*2*0.5=13.8 rounds to 14, against 15-2.4=12.6 rounding to 13 without taper
        assertEquals(14, st.getHunger());
    }

    // ==================== Lazy compensation (advance) ====================

    /**
 * Locks in a smoke-run fix: when onNpcAction receives no gameSecond, the fallback time base must
     * be the engine position (currentEngineGameHour) rather than the live flowing clock (currentGameHour). At a high
     * rate the flowing clock runs far ahead of the simulated position, because the anchor is old and multiplied by the
     * rate, and that decayed every need to zero, the observed defect where a special row reached hunger and health 0.
     */
    @Test
    void onNpcAction_nullGameSecondFallsBackToEngineHour() throws Exception {
        // In the 141st run the clock reads were consolidated onto SimClock (P07), so the two-path reading where a null
        // second-level position fell back to the hour-level one is gone and the engine position is the only time
        // source. This case stays to prove that compensating decay from the engine position still behaves the same.
        com.holzyn.actor.shared.kernel.SimClock clock =
                Mockito.mock(com.holzyn.actor.shared.kernel.SimClock.class);
        when(clock.gameSecond(10L)).thenReturn(48L * 3600); // engine position of 48 game hours
        when(clock.gameHour(10L)).thenReturn(48L);
        java.lang.reflect.Field f = NpcStateService.class.getDeclaredField("worldClockService");
        f.setAccessible(true);
        f.set(service, clock);

        ActorNpcState st = newState(10L, "special", "npc:5", 47L * 3600);
        st.setHunger(50);
        stateStore.add(st);
        // The action passes no gameSecond, so the engine position of 48h is used rather than a flowing 9999h; one hour of decay takes 50 to 48.8, shown as 49, and eating adds 40 for 89
        service.onNpcAction(10L, "npc:5", "special", "吃饭", "custom", null);
        assertEquals(89, st.getHunger(), "回退引擎位置（48h）补衰减+恢复，而非膨胀流动时钟把需求归零");
        assertEquals(48L * 3600, st.getGameSecond());
    }

    @Test
    void advance_lazyCompensatesToTarget() {
        ActorNpcState st = newState(10L, "special", "npc:5", 10L * 3600);
        stateStore.add(st);
        service.advance(10L, 12L * 3600);
        // Compensate from 10:00 to 12:00, two hours, so hunger 70-2.4=67.6 rounds to 68
        assertEquals(68, st.getHunger());
        assertEquals(12L * 3600, st.getGameSecond(), "衰减后游戏时刻追平");
        assertEquals(1, stateStore.size());
    }

    @Test
    void advance_skipsWhenAlreadyCaughtUp() {
        ActorNpcState st = newState(10L, "special", "npc:5", 12L * 3600);
        stateStore.add(st);
        service.advance(10L, 12L * 3600);
        assertEquals(70, st.getHunger(), "已追平不应重复衰减");
    }

    @Test
    void advance_nullTargetSkips() {
        ActorNpcState st = newState(10L, "special", "npc:5", 0);
        stateStore.add(st);
        service.advance(10L, null);
        assertEquals(70, st.getHunger());
        assertEquals(0L, st.getGameSecond());
    }

    // ==================== Real-time behaviour decision system: urgency escalation detection (stimulus 1, inside the perception tick) ====================

    @Test
    void advance_urgencyRiseTriggersRealtimeDecision() throws Exception {
        com.holzyn.actor.shared.port.agent.AgentRuntimePort rt =
                Mockito.mock(com.holzyn.actor.shared.port.agent.AgentRuntimePort.class);
        setField(service, "realtimeDecisionService", rt);

        ActorNpcState st = newState(10L, "special", "npc:5", 10L * 3600);
        st.setHunger(35); // advance five hours: 35-6=29 falls below the mild threshold of 30, so urgency rises from 0 to 1
        stateStore.add(st);
        service.advance(10L, 15L * 3600);
        Mockito.verify(rt).onUrgencyRise(10L, "npc:5", 0, 1, 15L * 3600);
    }

    @Test
    void advance_urgencyNoRiseDoesNotTrigger() throws Exception {
        com.holzyn.actor.shared.port.agent.AgentRuntimePort rt =
                Mockito.mock(com.holzyn.actor.shared.port.agent.AgentRuntimePort.class);
        setField(service, "realtimeDecisionService", rt);

        ActorNpcState st = newState(10L, "special", "npc:5", 10L * 3600);
        st.setHunger(70); // advance two hours: 68 stays above the mild threshold of 30, so urgency holds at 0 and nothing fires
        stateStore.add(st);
        service.advance(10L, 12L * 3600);
        Mockito.verify(rt, Mockito.never())
                .onUrgencyRise(org.mockito.ArgumentMatchers.anyLong(), any(),
                        org.mockito.ArgumentMatchers.anyInt(),
                        org.mockito.ArgumentMatchers.anyInt(),
                        org.mockito.ArgumentMatchers.anyLong());
    }

    // ==================== Recovery hooked to actions ====================

    @Test
    void onNpcAction_eatRecoversHungerAfterCompensation() {
        ActorNpcState st = newState(10L, "special", "npc:5", 10L * 3600);
        st.setHunger(30);
        stateStore.add(st);
        // The action lands at 12:00, so two hours of decay apply first (30-2.4=27.6, shown as 28) and eating adds 40 for 68
        service.onNpcAction(10L, "npc:5", "special", "前往酒馆用餐", "custom", 12L * 3600);
        assertEquals(68, st.getHunger());
        assertEquals(12L * 3600, st.getGameSecond());
        assertEquals(12L * 3600, st.getLastEatGameSecond(), "记录最近进食游戏时刻");
    }

    @Test
    void onNpcAction_sleepRestoresEnergyAndHealth() {
        ActorNpcState st = newState(10L, "special", "npc:5", 20L * 3600);
        st.setEnergy(10);
        st.setHealth(80);
        stateStore.add(st);
        service.onNpcAction(10L, "npc:5", "special", "回房就寝休息", "custom", 22L * 3600);
        // Decay from 10:00 to 22:00 takes daytime energy from 10 to 8, then sleep recovery adds 45 for 53. Health
        // erodes while energy is under 20 (80-1=79) and the small sleep recovery adds 5 for 84.
        assertEquals(53, st.getEnergy());
        assertEquals(84, st.getHealth());
        assertNotNull(st.getLastSleepGameSecond());
    }

    @Test
    void applyActionRecovery_toiletAndWash() {
        ActorNpcState st = newState(10L, "special", "npc:5", 0);
        st.setBladder(20);
        st.setHygiene(40);
        NpcStateService.applyActionRecovery(st, "去如厕解手", "custom", 100L, props);
        NpcStateService.applyActionRecovery(st, "沐浴洗漱", "custom", 100L, props);
        assertEquals(75, st.getBladder()); // 20+55
        assertEquals(90, st.getHygiene()); // 40+50
    }

    @Test
    void applyActionRecovery_noMatchKeepsValues() {
        ActorNpcState st = newState(10L, "special", "npc:5", 0);
        st.setHunger(30);
        NpcStateService.applyActionRecovery(st, "前往城东市场采购药材", "custom", null, props);
        assertEquals(30, st.getHunger(), "移动类行动不应恢复需求");
    }

    // ==================== Mood derivation (need weighting feeding the emotion integral) ====================

    @Test
    void deriveMood_specialWeightedAndEnvModifier() {
        ActorNpcState st = newState(10L, "special", "npc:5", 0);
        st.setHunger(100); st.setThirst(100); st.setEnergy(100); st.setBladder(100);
        st.setHealth(100); st.setHygiene(100); st.setSocial(100); st.setFun(100);
        // needs at 100 x 0.7 plus an emotion score of 50, since calm carries P 0.10 with intensity 0, computed as
        // (0.10 x 0 + 1)/2 x 100, scaled by 0.3, which gives 70 + 15 = 85
        assertEquals(85, NpcStateService.deriveMood(st, props));
        st.setEnvModifier(-10);
        assertEquals(75, NpcStateService.deriveMood(st, props), "env_modifier 参与 mood");
    }

    @Test
    void deriveMood_crowdUsesHungerEnergyOnly() {
        ActorNpcState st = newState(10L, "common", "npc:8", 0);
        st.setHunger(50); st.setEnergy(50);
        assertEquals(50, NpcStateService.deriveMood(st, props));
    }

    @Test
    void deriveMood_positiveEmotionRaisesMood() {
        ActorNpcState st = newState(10L, "special", "npc:5", 0);
        st.setHunger(100); st.setThirst(100); st.setEnergy(100); st.setBladder(100);
        st.setHealth(100); st.setHygiene(100); st.setSocial(100); st.setFun(100);
        // Happiness at P 0.8 with intensity 50 scores (0.8 x 0.5 + 1)/2 x 100 = 70, so 100 x 0.7 + 70 x 0.3 = 91
        st.setEmotionPleasure(0.8d);
        st.setEmotionIntensity(50);
        assertEquals(91, NpcStateService.deriveMood(st, props));
    }

    @Test
    void deriveMood_negativeEmotionLowersMood() {
        ActorNpcState st = newState(10L, "special", "npc:5", 0);
        st.setHunger(100); st.setThirst(100); st.setEnergy(100); st.setBladder(100);
        st.setHealth(100); st.setHygiene(100); st.setSocial(100); st.setFun(100);
        // Sadness at P -0.4 with intensity 40 scores (-0.4 x 0.4 + 1)/2 x 100 = 42, so 100 x 0.7 + 42 x 0.3 = 82.6, shown as 83
        st.setEmotionPleasure(-0.4d);
        st.setEmotionIntensity(40);
        assertEquals(83, NpcStateService.deriveMood(st, props));
    }

    // ==================== Urgency levels and their text ====================

    @Test
    void deriveUrgency_levels() {
        // Every need at or above the mild threshold yields level 0
        ActorNpcState ok = newState(10L, "special", "npc:5", 0);
        assertEquals(0, NpcStateService.deriveUrgency(ok, props));
        // Any need below 30 yields level 1, mild
        ActorNpcState mild = newState(10L, "special", "npc:5", 0);
        mild.setHunger(25);
        assertEquals(1, NpcStateService.deriveUrgency(mild, props));
        assertEquals("有些饥饿", mild.getUrgencyText());
        // Any need below 15 yields level 2, strong
        ActorNpcState strong = newState(10L, "special", "npc:5", 0);
        strong.setBladder(10);
        assertEquals(2, NpcStateService.deriveUrgency(strong, props));
        assertEquals("尿意很强，急需如厕", strong.getUrgencyText());
        // Health below 25 yields level 3, a health alert
        ActorNpcState alert = newState(10L, "special", "npc:5", 0);
        alert.setHealth(20);
        assertEquals(3, NpcStateService.deriveUrgency(alert, props));
        assertEquals("身体不适，急需休息或就医", alert.getUrgencyText());
    }

    // ==================== Health linkage ====================

    @Test
    void applyDecay_healthCorrodesWhenNeedsLow() {
        ActorNpcState st = newState(10L, "special", "npc:5", 0);
        st.setHunger(10); st.setThirst(10); st.setEnergy(10); st.setBladder(10);
        st.setHealth(100);
        // Ten hours of daylight with low needs erode health by 0.5*10=5
        NpcStateService.applyDecay(st, 8L * 3600, 18L * 3600, props);
        assertEquals(95, st.getHealth());
    }

    @Test
    void applyDecay_healthRecoversWhenNeedsHigh() {
        ActorNpcState st = newState(10L, "special", "npc:5", 0);
        st.setHunger(90); st.setThirst(90); st.setEnergy(90); st.setBladder(90);
        st.setHealth(80);
        // Ten hours of daylight with every need above the recovery threshold restore health by 0.2*10=2
        NpcStateService.applyDecay(st, 8L * 3600, 18L * 3600, props);
        assertEquals(82, st.getHealth());
    }

    // ==================== Crowd schedule hook ====================

    @Test
    void onCrowdSchedule_restRecoversEnergyAndHealth() {
        ActorNpcState st = newState(10L, "common", "npc:8", 20L * 3600);
        st.setEnergy(30);
        stateStore.add(st);
        ActorCharacter n = new ActorCharacter();
        n.setId(8L);
        n.setType("common");
        // G1a: the activity runtime state is now read from actor_state through the batch map of NpcActivityStateService, because the main entity has no state column any more
        when(npcActivityStateService.activityStateByRef(10L)).thenReturn(java.util.Map.of("npc:8", "rest"));
        service.onCrowdSchedule(10L, 22L * 3600, List.of(n));
        // Decay from 20:00 to 22:00 takes daytime energy from 30 to 28, then rest recovery adds 45 for 73
        assertEquals(73, st.getEnergy());
        assertEquals(100, st.getHealth(), "健康恢复封顶 100");
        assertEquals(22L * 3600, st.getGameSecond());
    }

    @Test
    void onCrowdSchedule_skipsRestRecoveryForActionRecoveredNpc() {
        // double recovery guard, from a smoke-run fix: a tier-driven rest action has already been
        // restored as sleep by onNpcAction, so the schedule hook skips rest recovery for NPCs in the already recovered
        // set and only runs decay, emotion and derived recomputation
        ActorNpcState st = newState(10L, "common", "npc:8", 20L * 3600);
        st.setEnergy(30);
        stateStore.add(st);
        ActorCharacter n = new ActorCharacter();
        n.setId(8L);
        n.setType("common");
        when(npcActivityStateService.activityStateByRef(10L)).thenReturn(java.util.Map.of("npc:8", "rest"));
        service.onCrowdSchedule(10L, 22L * 3600, List.of(n), java.util.Set.of(8L));
        // Decay from 20:00 to 22:00 takes daytime energy from 30 to 28 and rest recovery is skipped, so it stays 28 without the 45
        assertEquals(28, st.getEnergy());
        assertEquals(22L * 3600, st.getGameSecond());
    }

    @Test
    void onCrowdSchedule_restRecoveryStillAppliesForNonDrivenNpc() {
        // The four-argument overload with an empty set is the pure programmatic path, where rest still recovers energy from the schedule just as the three-argument version does
        ActorNpcState st = newState(10L, "common", "npc:9", 20L * 3600);
        st.setEnergy(30);
        stateStore.add(st);
        ActorCharacter n = new ActorCharacter();
        n.setId(9L);
        n.setType("common");
        when(npcActivityStateService.activityStateByRef(10L)).thenReturn(java.util.Map.of("npc:9", "rest"));
        service.onCrowdSchedule(10L, 22L * 3600, List.of(n), java.util.Set.of());
        assertEquals(73, st.getEnergy());
    }

    // ==================== emotion model: programmatic rules, decay, anchors, appraisal ====================

    /** Builds the seven anchor list used to pick the nearest anchor for the dominant emotion, with values taken from section 7.1 of the main development plan. */
    private List<com.holzyn.actor.domain.npc.state.entity.ActorEmotionAnchor> anchors() {
        List<com.holzyn.actor.domain.npc.state.entity.ActorEmotionAnchor> list = new ArrayList<>();
        list.add(anchor("calm", 0.10, -0.10, 0.00));
        list.add(anchor("happy", 0.80, 0.50, 0.45));
        list.add(anchor("angry", -0.50, 0.60, 0.25));
        list.add(anchor("sad", -0.40, -0.20, -0.50));
        list.add(anchor("fearful", -0.64, 0.60, -0.43));
        list.add(anchor("surprised", 0.30, 0.70, -0.20));
        list.add(anchor("disgusted", -0.60, 0.35, 0.10));
        return list;
    }

    private com.holzyn.actor.domain.npc.state.entity.ActorEmotionAnchor anchor(String code, double p, double a, double d) {
        com.holzyn.actor.domain.npc.state.entity.ActorEmotionAnchor an =
                new com.holzyn.actor.domain.npc.state.entity.ActorEmotionAnchor();
        an.setCode(code);
        an.setPleasure(p);
        an.setArousal(a);
        an.setDominance(d);
        return an;
    }

    // ---- Programmatic emotion rules ----

    @Test
    void applyProceduralEmotion_hungerLowPushesPupDownA() {
        ActorNpcState st = newState(10L, "special", "npc:5", 0);
        st.setHunger(15);
        NpcStateService.applyProceduralEmotion(st, props, false, false);
        assertEquals(0.00d, st.getEmotionPleasure(), 0.001); // 0.10-0.10
        assertEquals(0.00d, st.getEmotionArousal(), 0.001);  // -0.10+0.10
    }

    @Test
    void applyProceduralEmotion_bladderLowPushesDownD() {
        ActorNpcState st = newState(10L, "special", "npc:5", 0);
        st.setBladder(10);
        NpcStateService.applyProceduralEmotion(st, props, false, false);
        assertEquals(-0.10d, st.getEmotionDominance(), 0.001); // 0.00-0.10
    }

    @Test
    void applyProceduralEmotion_socialLowAndNightAndAction() {
        ActorNpcState st = newState(10L, "special", "npc:5", 0);
        st.setSocial(10);
        NpcStateService.applyProceduralEmotion(st, props, true, true);
        // P: 0.10 - 0.05 from low social standing + 0.05 from action satisfaction = 0.10; A: -0.10 - 0.05 at night = -0.15
        assertEquals(0.10d, st.getEmotionPleasure(), 0.001);
        assertEquals(-0.15d, st.getEmotionArousal(), 0.001);
    }

    @Test
    void applyProceduralEmotion_clampsAtBounds() {
        ActorNpcState st = newState(10L, "special", "npc:5", 0);
        st.setEmotionPleasure(0.95d);
        st.setHunger(10); // P -0.10
        st.setThirst(10); // P -0.10
        st.setSocial(10); // P -0.05
        NpcStateService.applyProceduralEmotion(st, props, false, false);
        assertEquals(0.70d, st.getEmotionPleasure(), 0.001); // 0.95-0.25
    }

    // ---- Emotion decay ----

    @Test
    void applyEmotionDecay_movesTowardCalmHalfLife() {
        ActorNpcState st = newState(10L, "special", "npc:5", 0);
        st.setEmotionPleasure(0.80d); // happiness on the pleasure axis
        st.setEmotionArousal(0.50d);
        st.setEmotionDominance(0.45d);
        // With a six hour half life, two hours decay by 1-0.5^(2/6) = 1-0.7937 = 0.2063
        NpcStateService.applyEmotionDecay(st, 0, 2L * 3600, props);
        double expectedP = 0.10 + (0.80 - 0.10) * (1 - 0.2063);
        assertEquals(expectedP, st.getEmotionPleasure(), 0.05);
        assertTrue(st.getEmotionPleasure() < 0.80 && st.getEmotionPleasure() > 0.10, "向平静衰减但未到平静");
    }

    @Test
    void applyEmotionDecay_atCalmNoChange() {
        ActorNpcState st = newState(10L, "special", "npc:5", 0);
        NpcStateService.applyEmotionDecay(st, 0, 100L * 3600, props);
        assertEquals(0.10d, st.getEmotionPleasure(), 0.001);
        assertEquals(-0.10d, st.getEmotionArousal(), 0.001);
        assertEquals(0.00d, st.getEmotionDominance(), 0.001);
    }

    @Test
    void applyEmotionDecay_moodSynergySlowsNegativeDecay() {
        // Low mood with a negative pleasure value means a negative emotion fades more slowly, with the decay amount halved
        ActorNpcState st = newState(10L, "special", "npc:5", 0);
        st.setMood(30); // below the synergy threshold of 50
        st.setEmotionPleasure(-0.60d);
        NpcStateService.applyEmotionDecay(st, 0, 6L * 3600, props);
        // With a six hour half life and no synergy, one half life leaves P at 0.10 + (-0.60-0.10)*0.5 = -0.25. With a
        // synergy factor of 0.5 the fraction becomes 0.5*0.5=0.25, so P ends at 0.10 + (-0.60-0.10)*0.75 = -0.425,
        // which is a slower fade.
        assertEquals(-0.425d, st.getEmotionPleasure(), 0.01);
    }

    // ---- Dominant emotion and intensity ----

    @Test
    void deriveDominantEmotion_nearestAnchor() {
        ActorNpcState st = newState(10L, "special", "npc:5", 0);
        st.setEmotionPleasure(0.85d); st.setEmotionArousal(0.55d); st.setEmotionDominance(0.40d);
        assertEquals("happy", NpcStateService.deriveDominantEmotion(st, anchors()));
    }

    @Test
    void deriveDominantEmotion_emptyAnchorsFallsBackCalm() {
        ActorNpcState st = newState(10L, "special", "npc:5", 0);
        st.setEmotionPleasure(0.85d);
        assertEquals("calm", NpcStateService.deriveDominantEmotion(st, List.of()));
        assertEquals("calm", NpcStateService.deriveDominantEmotion(st, null));
    }

    @Test
    void deriveEmotionIntensity_normalizesMagnitude() {
        ActorNpcState st = newState(10L, "special", "npc:5", 0);
        st.setEmotionPleasure(1.0d); st.setEmotionArousal(1.0d); st.setEmotionDominance(1.0d);
        assertEquals(100, NpcStateService.deriveEmotionIntensity(st));
        st.setEmotionPleasure(0.0d); st.setEmotionArousal(0.0d); st.setEmotionDominance(0.0d);
        assertEquals(0, NpcStateService.deriveEmotionIntensity(st));
    }

    @Test
    void refreshEmotionDerived_recomputesDominantWhenNotExplicit() {
        ActorNpcState st = newState(10L, "special", "npc:5", 0);
        st.setEmotionPleasure(0.85d); st.setEmotionArousal(0.55d); st.setEmotionDominance(0.40d);
        NpcStateService.refreshEmotionDerived(st, props, anchors());
        assertEquals("happy", st.getDominantEmotion());
        assertTrue(st.getEmotionIntensity() > 0);
        assertEquals(0, st.getEmotionLabelExplicit());
    }

    @Test
    void refreshEmotionDerived_keepsExplicitLabel() {
        ActorNpcState st = newState(10L, "special", "npc:5", 0);
        st.setDominantEmotion("angry");
        st.setEmotionLabelExplicit(1);
        st.setEmotionPleasure(0.85d); st.setEmotionArousal(0.55d); st.setEmotionDominance(0.40d);
        NpcStateService.refreshEmotionDerived(st, props, anchors());
        assertEquals("angry", st.getDominantEmotion(), "显式标签在 PAD 变化时保持");
        assertTrue(st.getEmotionIntensity() > 0, "强度仍重算");
    }

    // ---- Applying an AI appraisal ----

    @Test
    void applyEmotionEval_padDeltaAppliedAndClamped() {
        ActorNpcState st = newState(10L, "special", "npc:5", 0);
        var eval = new EmotionEvalParse.EmotionEval("angry", 60,
                0.9d, 0.9d, 0.9d, null, null, null, "被羞辱");
        boolean applied = NpcStateService.applyEmotionEval(st, eval, props, anchors());
        assertTrue(applied);
        // P becomes 0.10+0.9=1.0 after clamping at the upper bound, A becomes -0.10+0.9=0.80 and D becomes 0.00+0.9=0.90
        assertEquals(1.0d, st.getEmotionPleasure(), 0.001);
        assertEquals(0.80d, st.getEmotionArousal(), 0.001);
        assertEquals(0.90d, st.getEmotionDominance(), 0.001);
        assertEquals("angry", st.getDominantEmotion(), "显式标签当次写入生效");
        assertEquals(1, st.getEmotionLabelExplicit());
        assertEquals(60, st.getEmotionIntensity(), "AI 提供的强度当次生效");
    }

    @Test
    void applyEmotionEval_noExplicitLabelUsesNearestAnchor() {
        ActorNpcState st = newState(10L, "special", "npc:5", 0);
        // The state already sits near happiness and the appraisal only nudges it a little with no explicit label, so the dominant emotion falls to the nearest anchor, happy
        st.setEmotionPleasure(0.85d); st.setEmotionArousal(0.55d); st.setEmotionDominance(0.40d);
        var eval = new EmotionEvalParse.EmotionEval("", null, 0.02d, null, null, null, null, null, "微调");
        boolean applied = NpcStateService.applyEmotionEval(st, eval, props, anchors());
        assertTrue(applied);
        assertEquals("happy", st.getDominantEmotion(), "无显式标签 → 最近锚点");
        assertEquals(0, st.getEmotionLabelExplicit());
    }

    @Test
    void applyEmotionEval_occDisabledIgnoresOccDims() {
        ActorNpcState st = newState(10L, "special", "npc:5", 0);
        props.getEmotion().setOccEnabled(false);
        var eval = new EmotionEvalParse.EmotionEval("", null, null, null, null,
                -0.8d, 0.0d, 0.0d, "仅 OCC 维度");
        // With OCC off the OCC fields are ignored and the emotion field is empty, so nothing is applicable and the call returns false
        boolean applied = NpcStateService.applyEmotionEval(st, eval, props, anchors());
        assertFalse(applied);
        assertEquals(0.10d, st.getEmotionPleasure(), 0.001, "OCC 字段被忽略");
    }

    @Test
    void applyEmotionEval_occEnabledMapsRules() {
        ActorNpcState st = newState(10L, "special", "npc:5", 0);
        props.getEmotion().setOccEnabled(true);
        // Desirability at +0.8 adds 0.8 x 0.5 = +0.4 to pleasure. Praiseworthiness at +0.6 adds 0.6 x 0.3 = +0.18 to
        // dominance and 0.6 x 0.3 x 0.3 = +0.054 to pleasure, while appeal at +0.5 adds +0.25 to each.
        var eval = new EmotionEvalParse.EmotionEval("", null, null, null, null,
                0.8d, 0.6d, 0.5d, "OCC 评价");
        boolean applied = NpcStateService.applyEmotionEval(st, eval, props, anchors());
        assertTrue(applied);
        assertEquals(0.10 + 0.4 + 0.054 + 0.25, st.getEmotionPleasure(), 0.001);
        assertEquals(0.00 + 0.18 + 0.25, st.getEmotionDominance(), 0.001);
    }

    @Test
    void applyEmotionEval_nullEvalReturnsFalse() {
        ActorNpcState st = newState(10L, "special", "npc:5", 0);
        assertFalse(NpcStateService.applyEmotionEval(st, null, props, anchors()));
    }

    // ==================== current state injection segment (section 8.1) ====================

    @Test
    void renderStateSegment_specialFullSegment() {
        ActorNpcState st = newState(10L, "special", "npc:5", 0);
        st.setHunger(68); st.setThirst(45); st.setEnergy(30); st.setBladder(82);
        st.setMood(62); st.setDominantEmotion("happy"); st.setEmotionIntensity(58);
        st.setUrgencyText("有些饥饿"); st.setUrgencyLevel(1); st.setHealth(100);
        String text = NpcStateService.renderStateSegment(st, props, 300);
        assertTrue(text.startsWith("【Current state】"));
        assertTrue(text.contains("饥饿 68/100"));
        assertTrue(text.contains("口渴 45/100"));
        assertTrue(text.contains("精力 30/100"));
        assertTrue(text.contains("膀胱 82/100"));
        assertTrue(text.contains("心情：62/100"));
        assertTrue(text.contains("happy"));
        assertTrue(text.contains("强度 58"));
        assertTrue(text.contains("紧急：有些饥饿"));
        assertTrue(text.contains("健康：100/100"));
    }

    @Test
    void renderStateSegment_crowdLightSegment() {
        ActorNpcState st = newState(10L, "common", "npc:12", 0);
        st.setHunger(20); st.setEnergy(90);
        String text = NpcStateService.renderStateSegment(st, props, 300);
        assertTrue(text.startsWith("【Current state】"));
        assertTrue(text.contains("饥饿 20/100"));
        assertTrue(text.contains("精力 90/100"));
        assertFalse(text.contains("口渴"));
        assertFalse(text.contains("膀胱"));
        assertFalse(text.contains("健康"));
    }

    @Test
    void renderStateSegment_budgetHardTruncates() {
        ActorNpcState st = newState(10L, "special", "npc:5", 0);
        st.setHunger(68); st.setThirst(45); st.setEnergy(30); st.setBladder(82);
        st.setMood(62); st.setDominantEmotion("happy"); st.setEmotionIntensity(58);
        st.setUrgencyText(""); st.setUrgencyLevel(0); st.setHealth(100);
        // A budget of 1 gives maxChars 4: the health line is dropped first, then the derived description, and a hard truncation finally keeps the segment inside the budget
        String text = NpcStateService.renderStateSegment(st, props, 1);
        assertTrue(text.length() <= 4);
    }

    @Test
    void needDescriptor_bands() {
        assertEquals("饱腹", NpcStateService.needDescriptor("饥饿", 90));
        assertEquals("尚可", NpcStateService.needDescriptor("饥饿", 60));
        assertEquals("欠佳", NpcStateService.needDescriptor("口渴", 40));
        assertEquals("比较疲惫", NpcStateService.needDescriptor("精力", 40));
        assertEquals("有点饿", NpcStateService.needDescriptor("饥饿", 20));
        assertEquals("非常口渴", NpcStateService.needDescriptor("口渴", 10));
        assertEquals("尿意很强", NpcStateService.needDescriptor("膀胱", 5));
        assertEquals("健康", NpcStateService.needDescriptor("健康", 95));
    }

    @Test
    void stateSegment_instanceReturnsRenderedText() {
        String text = service.stateSegment(10L, "npc:5", 3600L);
        assertTrue(text.startsWith("【Current state】"));
        assertTrue(text.contains("饥饿 70/100"), "默认值渲染");
        assertTrue(stateStore.stream().anyMatch(s -> "npc:5".equals(s.getNpcRef())), "注入前惰性建行");
    }

    @Test
    void isCrowdAiEligible_sandboxRepoAbsentAllows() {
        // sandboxStateRepository is absent, so the check lets the NPC through, since small projects use AI decisions by default
        assertTrue(service.isCrowdAiEligible(10L, "npc:12"));
        props.setEnabled(false);
        assertFalse(service.isCrowdAiEligible(10L, "npc:12"), "总开关关 → 不触发驱动");
    }

    // ==================== probabilistic selection and object scoring (section 8.2) ====================

    @Test
    void probabilisticAction_emptyCandidatesReturnsNull() {
        ActorNpcState st = newState(10L, "common", "npc:12", 0);
        st.setHunger(90); st.setEnergy(95); // above the threshold of 60, so there are no candidates
        assertNull(NpcStateService.probabilisticAction(st, List.of(), props, new java.util.Random(1)));
    }

    @Test
    void probabilisticAction_hungrySelectsEatWithLocation() {
        ActorNpcState st = newState(10L, "common", "npc:12", 0);
        st.setHunger(10); st.setEnergy(80); // hunger 10 lifts the handling probability to about 0.9, from 10 percent to 90 percent
        var act = NpcStateService.probabilisticAction(st, List.of("王都酒馆", "城东市场"), props, new java.util.Random(1));
        assertNotNull(act);
        assertEquals("eat", act.actionType());
        assertNotNull(act.target(), "存在匹配对象地点 → 评分选中");
        assertTrue(act.actionText().contains("用餐") || act.actionText().contains("觅食"));
    }

    @Test
    void probabilisticAction_urgencyForcesMostUrgent() {
        ActorNpcState st = newState(10L, "common", "npc:12", 0);
        st.setHunger(10); st.setEnergy(80);
        st.setUrgencyLevel(2); st.setUrgencyText("非常饥饿，急需进食");
        var act = NpcStateService.probabilisticAction(st, List.of(), props, new java.util.Random(1));
        assertNotNull(act);
        assertEquals("eat", act.actionType(), "urgency 强制最紧急需求（打断 daily_plan）");
    }

    @Test
    void probabilisticAction_healthAlertForcesTreat() {
        ActorNpcState st = newState(10L, "special", "npc:5", 0);
        st.setHealth(15); st.setHunger(70); st.setThirst(70); st.setEnergy(80); st.setBladder(50);
        st.setUrgencyLevel(3);
        var act = NpcStateService.probabilisticAction(st, List.of("城中药铺"), props, new java.util.Random(1));
        assertNotNull(act);
        assertEquals("treat", act.actionType(), "健康告急 → 强制就医倾向");
        assertEquals("城中药铺", act.target());
    }

    // ==================== Physiological need coupling (danger first plus meal windows) ====================

    @Test
    void probabilisticAction_dangerZoneForcesEatOutsideMealWindow() {
        ActorNpcState st = newState(10L, "common", "npc:12", 0);
        st.setHunger(15); st.setEnergy(80); // below the danger threshold of 20
        // 22:00, outside any meal window, because the danger zone ignores meal windows and someone starving does not wait for mealtime
        var act = NpcStateService.probabilisticAction(st, List.of("王都酒馆"), props,
                new java.util.Random(1), 22);
        assertNotNull(act);
        assertEquals("eat", act.actionType(), "危险区强制进食（0 概率化，无论时段）");
        assertEquals("王都酒馆", act.target());
    }

    @Test
    void probabilisticAction_dangerZoneBladderForcesToilet() {
        ActorNpcState st = newState(10L, "common", "npc:12", 0);
        st.setHunger(70); st.setEnergy(80); st.setBladder(10); // < danger-bladder 15
        var act = NpcStateService.probabilisticAction(st, List.of("村口茅房"), props,
                new java.util.Random(1), 22);
        assertNotNull(act);
        assertEquals("toilet", act.actionType(), "膀胱危险区强制如厕");
        assertEquals("村口茅房", act.target());
    }

    @Test
    void probabilisticAction_mealWindowGatesLowHungerCandidate() {
        ActorNpcState st = newState(10L, "common", "npc:12", 0);
        st.setHunger(40); st.setEnergy(95); // a low value below the probabilistic threshold of 60, but not yet in the danger zone
        // At 22:00 outside any meal window the eating candidate is gated out, no other candidate remains and the call returns null
        assertNull(NpcStateService.probabilisticAction(st, List.of("王都酒馆"), props,
                new java.util.Random(1), 22), "非餐点低值饥饿不注入进食候选");
        // Inside the meal window at 12:00 the eating candidate is offered normally
        var act = NpcStateService.probabilisticAction(st, List.of("王都酒馆"), props,
                new java.util.Random(1), 12);
        assertNotNull(act);
        assertEquals("eat", act.actionType(), "餐点内低值饥饿正常注入");
    }

    @Test
    void probabilisticAction_4ParamDelegatesNoWindowGate() {
        // The four-argument overload used by existing callers and tests passes a null hourOfDay, so eating is not gated by a window
        ActorNpcState st = newState(10L, "common", "npc:12", 0);
        st.setHunger(40); st.setEnergy(95);
        var act = NpcStateService.probabilisticAction(st, List.of("王都酒馆"), props, new java.util.Random(1));
        assertNotNull(act);
        assertEquals("eat", act.actionType(), "4 参重载时刻未知 → 进食候选照常");
    }

    @Test
    void probabilisticAction_dangerZonePrecedesHealthAlertOrder() {
        // Danger zone and health alert together: the health alert still wins for a special NPC, because seeing a doctor comes before eating when a life is at stake
        ActorNpcState st = newState(10L, "special", "npc:5", 0);
        st.setHealth(15); st.setHunger(10); st.setEnergy(80);
        var act = NpcStateService.probabilisticAction(st, List.of("城中药铺", "王都酒馆"), props,
                new java.util.Random(1), 22);
        assertNotNull(act);
        assertEquals("treat", act.actionType(), "健康告急强制优先于生理危险区（保命先）");
    }

    // ==================== Real-time interruption from the physiological danger zone (advance perception tick hook) ====================

    @Test
    void advance_physioDangerTriggersPhysiologicalUrgeInterrupt() throws Exception {
        com.holzyn.actor.shared.port.agent.AgentRuntimePort rtds =
                Mockito.mock(com.holzyn.actor.shared.port.agent.AgentRuntimePort.class);
        setField(service, "realtimeDecisionService", rtds);

        ActorNpcState st = newState(10L, "special", "npc:5", 0);
        st.setHunger(10); // below the danger threshold of 20
        stateStore.add(st);

        service.advance(10L, 300L);

        Mockito.verify(rtds).onPhysiologicalUrge(org.mockito.ArgumentMatchers.eq(10L),
                org.mockito.ArgumentMatchers.eq("npc:5"),
                org.mockito.ArgumentMatchers.contains("饿得发慌"),
                org.mockito.ArgumentMatchers.eq(300L));
    }

    @Test
    void advance_physioDangerInterruptDisabledSkips() throws Exception {
        com.holzyn.actor.shared.port.agent.AgentRuntimePort rtds =
                Mockito.mock(com.holzyn.actor.shared.port.agent.AgentRuntimePort.class);
        setField(service, "realtimeDecisionService", rtds);
        props.getPhysio().setDangerInterruptEnabled(false); // interruption switch turned off

        ActorNpcState st = newState(10L, "special", "npc:5", 0);
        st.setHunger(10);
        stateStore.add(st);

        service.advance(10L, 300L);

        Mockito.verify(rtds, Mockito.never()).onPhysiologicalUrge(org.mockito.ArgumentMatchers.anyLong(),
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyLong());
    }

    @Test
    void advance_physioHealthyNoInterrupt() throws Exception {
        com.holzyn.actor.shared.port.agent.AgentRuntimePort rtds =
                Mockito.mock(com.holzyn.actor.shared.port.agent.AgentRuntimePort.class);
        setField(service, "realtimeDecisionService", rtds);

        ActorNpcState st = newState(10L, "special", "npc:5", 0);
        st.setHunger(70); st.setThirst(70); st.setBladder(50); st.setHygiene(90); // every need healthy
        stateStore.add(st);

        service.advance(10L, 300L);

        Mockito.verify(rtds, Mockito.never()).onPhysiologicalUrge(org.mockito.ArgumentMatchers.anyLong(),
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyLong());
    }

    @Test
    void pickTarget_matchesKeywords() {
        assertEquals("王都酒馆", NpcStateService.pickTarget(List.of("王都酒馆", "城东市场"), "eat", new java.util.Random(0)));
        assertNull(NpcStateService.pickTarget(List.of("城东市场"), "toilet", new java.util.Random(0)), "无匹配地点 → null");
        assertTrue(NpcStateService.hasMatchingLocation(List.of("镇口水井"), "drink"));
        assertFalse(NpcStateService.hasMatchingLocation(List.of("镇口集市"), "toilet"));
    }

    // ==================== npc:state significant change signature (section 10) ====================

    @Test
    void stateSignature_thresholdBucketDedup() {
        ActorNpcState a = newState(10L, "common", "npc:1", 0);
        a.setHunger(59); a.setMood(70); a.setDominantEmotion("calm"); a.setUrgencyLevel(0);
        ActorNpcState b = newState(10L, "common", "npc:1", 0);
        b.setHunger(51); b.setMood(70); b.setDominantEmotion("calm"); b.setUrgencyLevel(0);
        // 59/10=5 and 51/10=5 land in the same bucket without crossing a threshold, so the signatures match and nothing is broadcast
        assertEquals(NpcStateService.stateSignature(a), NpcStateService.stateSignature(b));
        ActorNpcState c = newState(10L, "common", "npc:1", 0);
        c.setHunger(49); c.setMood(70); c.setDominantEmotion("calm"); c.setUrgencyLevel(0);
        // 49/10=4 falls into the next bucket, so the signatures differ and the change is broadcast
        assertNotEquals(NpcStateService.stateSignature(a), NpcStateService.stateSignature(c));
        ActorNpcState d = newState(10L, "common", "npc:1", 0);
        d.setHunger(59); d.setMood(70); d.setDominantEmotion("happy"); d.setUrgencyLevel(0);
        assertNotEquals(NpcStateService.stateSignature(a), NpcStateService.stateSignature(d), "情绪切换触发广播");
    }

    // ==================== history snapshot sampling gated on the hour boundary (world evolution and game time system) ====================

    /**
     * Game hour boundary crossing check, which gates history snapshot sampling inside advance. The engine calls
     * advance every five game minutes, so a row is only sampled when its decay span crosses an hour boundary, meaning
 * floorDiv(from/3600) differs from floorDiv(to/3600). This keeps the baseline of one sample per game hour and
 * about 168 rows per NPC, roughly seven game days; a configurable sampling granularity arrives.
     */
    @Test
    void crossesHourBoundaryGatesSnapshot() {
        assertFalse(NpcStateService.crossesHourBoundary(0, 300), "5 分钟内不跨小时");
        assertFalse(NpcStateService.crossesHourBoundary(0, 3599), "未到整点不跨");
        assertTrue(NpcStateService.crossesHourBoundary(0, 3600), "0→3600 跨入第 1 小时");
        assertTrue(NpcStateService.crossesHourBoundary(3540, 3660), "跨整点");
        assertFalse(NpcStateService.crossesHourBoundary(3600, 7199), "同小时区间内不跨");
        assertTrue(NpcStateService.crossesHourBoundary(3600, 7200), "整小时区间跨入第 2 小时");
        assertTrue(NpcStateService.crossesHourBoundary(3599, 3600), "整点前一秒→整点跨小时");
        assertFalse(NpcStateService.crossesHourBoundary(3600, 3600), "同秒不跨");
    }

    // ==================== configurable sampling granularity (world evolution and game time system) ====================

    /**
 * Sampling boundary crossing check, which gates history snapshot sampling at the granularity configured 
 * history.sample-minutes. The default of 60 minutes means one sample per hour and matches the
     * crossesHourBoundary semantics, a switch to 5 minutes gives a fine grained demo, and an invalid value of zero or
     * less falls back to 60.
     */
    @Test
    void crossesSampleBoundaryByGranularity() {
        // At the default of 60 minutes the semantics match the hour boundary
        assertFalse(NpcStateService.crossesSampleBoundary(0, 300, 60), "5 分钟内不跨粒度边界");
        assertFalse(NpcStateService.crossesSampleBoundary(0, 3599, 60), "未到整点不跨");
        assertTrue(NpcStateService.crossesSampleBoundary(0, 3600, 60), "0→3600 跨小时");
        assertTrue(NpcStateService.crossesSampleBoundary(3540, 3660, 60), "跨整点");
        // Switched to 5 minutes, the boundary follows the five minute granularity
        assertTrue(NpcStateService.crossesSampleBoundary(0, 300, 5), "0→300 跨 5 分钟边界");
        assertFalse(NpcStateService.crossesSampleBoundary(0, 299, 5), "未到 5 分钟不跨");
        assertTrue(NpcStateService.crossesSampleBoundary(295, 305, 5), "跨 5 分钟整点");
        assertFalse(NpcStateService.crossesSampleBoundary(300, 599, 5), "同 5 分钟区间内不跨");
        assertTrue(NpcStateService.crossesSampleBoundary(300, 600, 5), "跨入下一个 5 分钟区间");
        // An invalid configuration falls back to 60, one sample per hour
        assertFalse(NpcStateService.crossesSampleBoundary(0, 300, 0), "sample<=0 回退 60=每小时");
        assertFalse(NpcStateService.crossesSampleBoundary(0, 300, -1), "负数回退 60=每小时");
        assertTrue(NpcStateService.crossesSampleBoundary(0, 3600, 0), "回退 60 下跨小时才采样");
    }

    /**
 * Automatic scaling of the retention cap (History.effectiveMaxPerNpc). At hourly granularity 168 samples cover
     * about seven game days; switching to five minutes scales the cap from 168 up to 2016, since 7 x 24 x 12 also
     * covers about seven game days. A larger manual max-per-npc still takes precedence, and any granularity other
     * than five minutes keeps the configured value.
     */
    @Test
    void historyEffectiveMaxPerNpcScalesWithGranularity() {
        NpcStateProperties.History h = new NpcStateProperties.History();
        assertEquals(168, h.effectiveMaxPerNpc(), "默认每小时：168≈7 游戏日");
        h.setSampleMinutes(5);
        assertEquals(2016, h.effectiveMaxPerNpc(), "切 5 分钟：自动放大到 2016≈7 游戏日");
        h.setMaxPerNpc(3000);
        assertEquals(3000, h.effectiveMaxPerNpc(), "手动调大 >2016 以手动值为准");
        h.setMaxPerNpc(100);
        assertEquals(2016, h.effectiveMaxPerNpc(), "手动调小 <2016 仍保证至少 7 游戏日覆盖");
        h.setSampleMinutes(10);
        assertEquals(100, h.effectiveMaxPerNpc(), "非 5 分钟档（10 分钟）保持配置值");
        h.setSampleMinutes(0);
        assertEquals(100, h.effectiveMaxPerNpc(), "配置非法回退每小时档，保持配置值");
    }

    // ==================== P0-1 double precision remainder carry over (state cycle fix of the rounding stall found in a 24 hour soak) ====================

    /**
     * D31 guard: a full day of daylight, from 06:00 to 20:00 and fourteen game hours in all, has to move the needs
     * for real.
     *
     * Why this case exists: the D31 site showed energy and thirst pinned at 100 across the board with every emotion
     * calm. Nothing on the panel looked like an error and only reading act.state revealed that every character was
     * full. A silent constant like that never comes from a wrong formula but from the decay chain not being called at
     * all, whether the tick never advanced, advance returned early, or something reset the rows. A single applyDecay
     * unit test cannot catch it, because that one proves a given span decays while this one proves a character should
     * not still be full after a whole day.
     *
     * The thresholds are deliberately loose, five points of thirst, three points of hunger and any drop in energy, so
     * the case only refutes a constant and never pins down tuning values.
     */
    @Test
    void applyDecay_overOneDayActuallyMovesNeeds() {
        ActorNpcState st = newState(10L, "special", "npc:5", 6L * 3600);
        st.setHunger(85);
        st.setThirst(85);
        st.setEnergy(90);
        long from = 6L * 3600;
        for (int i = 1; i <= 14; i++) {
            long to = 6L * 3600 + i * 3600L;
            NpcStateService.applyDecay(st, from, to, props);
            from = to;
        }
        assertTrue(st.getThirst() <= 80, "14 游戏小时必须渴掉 5 点以上，实际=" + st.getThirst());
        assertTrue(st.getHunger() <= 82, "14 游戏小时必须饿掉 3 点以上，实际=" + st.getHunger());
        assertTrue(st.getEnergy() < 90, "白天精力必须下降，实际=" + st.getEnergy());
    }

    /**
     * P0-1 core regression: with the engine ticking in small steady steps of five game minutes (300 game seconds, or
     * 0.083 game hours), needs must keep falling for real. The old Math.round swallowed 0.1 points per tick, so hunger
     * stalled at 66 forever, which a 24 hour soak confirmed. Hunger decays 1.2 per hour, so five hours remove six
     * points and take 70 to 64, with the fractional remainder written back into decay_frac and carried over.
     */
    @Test
    void applyDecay_smallTicksAccumulateWithoutStall() {
        ActorNpcState st = newState(10L, "special", "npc:5", 10L * 3600);
        long base = 10L * 3600;
        for (int i = 0; i < 60; i++) { // 60 x 5 game minutes make five game hours
            NpcStateService.applyDecay(st, base + i * 300L, base + (i + 1) * 300L, props);
        }
        assertEquals(64, st.getHunger(), "5 游戏小时 hunger 70-1.2×5=64（微量衰减持续累积，不再停滞）");
        assertNotNull(st.getDecayFrac(), "小数余额应落库结转");
        assertFalse(st.getDecayFrac().isBlank(), "小数余额 JSON 不应为空");
    }

    /**
     * P0-1 health linkage rides the same remainder carry over: hunger 10 sits below the erosion threshold of 20, so
     * health erodes at 0.5 per hour and five game hours take 100 to 97.5, displayed as 97 or 98. Repeated floating
     * point accumulation drifts within 1e-9 around the .5 boundary and either value is correct, whereas the old
     * rounding lost 0.04 points per tick and stayed at 100 forever. This case locks in real erosion.
     */
    @Test
    void applyDecay_healthCorrosionSmallTicksNotStall() {
        ActorNpcState st = newState(10L, "special", "npc:5", 10L * 3600);
        st.setHunger(10);
        // This case locks in that small decay amounts accumulate into real erosion, which has nothing to do with the
        // meal fallback, so the fallback is off. Otherwise hunger would be topped up at mealtime and health would stop
        // eroding, so the test would no longer measure accumulation precision.
        props.getPhysio().setAutoMeal(false);
        long base = 10L * 3600;
        for (int i = 0; i < 60; i++) {
            NpcStateService.applyDecay(st, base + i * 300L, base + (i + 1) * 300L, props);
        }
        int h = st.getHealth();
        assertTrue(h == 97 || h == 98,
                "5 游戏小时健康侵蚀 100-0.5×5=97.5（97/98 均正确，不得停滞 100），实际=" + h);
    }

    /**
     * P0-1 night energy recovery rides the same remainder carry over: 50 plus 10 per hour across five game hours
     * reaches the cap of 100.
     */
    @Test
    void applyDecay_nightEnergyRestoreAccumulates() {
        ActorNpcState st = newState(10L, "special", "npc:5", 23L * 3600);
        st.setEnergy(50);
        long base = 23L * 3600;
        for (int i = 0; i < 60; i++) {
            NpcStateService.applyDecay(st, base + i * 300L, base + (i + 1) * 300L, props);
        }
        assertEquals(100, st.getEnergy(), "夜间 5 游戏小时精力 50+50=100");
    }

    /**
     * P0-1 balance survives a reload, which is the restart and row reread semantics: copying the displayed values,
     * decay_frac and game_second into a new row and carrying on matches an uninterrupted run exactly, because the
     * fractional balance is persisted with the row and a restart does not lose it.
     */
    @Test
    void applyDecay_balanceSurvivesReload() {
        long base = 10L * 3600;
        // Advance 60 ticks without interruption
        ActorNpcState continuous = newState(10L, "special", "npc:5", base);
        for (int i = 0; i < 60; i++) {
            NpcStateService.applyDecay(continuous, base + i * 300L, base + (i + 1) * 300L, props);
        }
        // After 30 ticks the row is reloaded: a new row copies the displayed values, the balance and the instant, then advances 30 more ticks
        ActorNpcState reloaded = newState(10L, "special", "npc:5", base);
        for (int i = 0; i < 30; i++) {
            NpcStateService.applyDecay(reloaded, base + i * 300L, base + (i + 1) * 300L, props);
        }
        ActorNpcState reloaded2 = new ActorNpcState();
        reloaded2.setNpcType("special");
        reloaded2.setHunger(reloaded.getHunger());
        reloaded2.setThirst(reloaded.getThirst());
        reloaded2.setEnergy(reloaded.getEnergy());
        reloaded2.setBladder(reloaded.getBladder());
        reloaded2.setHygiene(reloaded.getHygiene());
        reloaded2.setSocial(reloaded.getSocial());
        reloaded2.setFun(reloaded.getFun());
        reloaded2.setHealth(reloaded.getHealth());
        reloaded2.setDecayFrac(reloaded.getDecayFrac());
        long mid = base + 30 * 300L;
        for (int i = 0; i < 30; i++) {
            NpcStateService.applyDecay(reloaded2, mid + i * 300L, mid + (i + 1) * 300L, props);
        }
        assertEquals(continuous.getHunger(), reloaded2.getHunger(), "重载后继续推进与不间断推进结果一致");
        assertEquals(continuous.getThirst(), reloaded2.getThirst());
        assertEquals(continuous.getEnergy(), reloaded2.getEnergy());
        assertEquals(continuous.getHealth(), reloaded2.getHealth());
    }

    /**
     * P0-1 clamping clears the balance: hitting the floor of 0 or the ceiling of 100 resets that key to zero, which
     * stops residual drift.
     */
    @Test
    void applyDecay_clampClearsBalanceAtBounds() {
        ActorNpcState st = newState(10L, "special", "npc:5", 10L * 3600);
        st.setHunger(3);
        NpcStateService.applyDecay(st, 10L * 3600, 20L * 3600, props); // 3-12=-9 clamps to 0
        assertEquals(0, st.getHunger());
        assertFalse(st.getDecayFrac() != null && st.getDecayFrac().contains("hunger"),
                "触底钳制后 hunger 余额应清零");
        // Hitting the ceiling: night recovery takes 95 to 105 and clamps to 100, which clears the energy balance
        ActorNpcState st2 = newState(10L, "special", "npc:5", 0);
        st2.setEnergy(95);
        NpcStateService.applyDecay(st2, 23L * 3600, 24L * 3600, props);
        assertEquals(100, st2.getEnergy());
        assertFalse(st2.getDecayFrac() != null && st2.getDecayFrac().contains("energy"),
                "触顶钳制后 energy 余额应清零");
    }

    // ==================== P0-2 protection against flowing clock contamination (state cycle fix of clamping game_second) ====================

    /** Injects a clock mock; since the 141st run every read goes through SimClock, which makes the engine position the only time source. */
    private void injectClockMock(long engineSecond, long engineHour) throws Exception {
        com.holzyn.actor.shared.kernel.SimClock clock =
                Mockito.mock(com.holzyn.actor.shared.kernel.SimClock.class);
        when(clock.gameSecond(10L)).thenReturn(engineSecond);
        when(clock.gameHour(10L)).thenReturn(engineHour);
        java.lang.reflect.Field f = NpcStateService.class.getDeclaredField("worldClockService");
        f.setAccessible(true);
        f.set(service, clock);
    }

    /**
     * P0-2 core regression: onNpcAction receives a moment polluted by the flowing clock, 7552800 or 87 game days as
     * measured in a 24 hour soak, and clamps it to the engine position of 10000. The state row is no longer pushed far
     * ahead of the engine, which used to freeze advance on a permanently skipped row and to drain hunger and health to
     * 0 in one lump-sum compensation, as observed on the character Lu Chenzhou on 9/10.
     */
    @Test
    void onNpcAction_gameSecondBeyondEngineIsClamped() throws Exception {
        injectClockMock(10000L, 2L);
        ActorNpcState st = newState(10L, "special", "npc:5", 9000L);
        st.setHunger(70);
        stateStore.add(st);
        service.onNpcAction(10L, "npc:5", "special", "就着干粮充饥", "custom", 7552800L);
        assertEquals(10000L, st.getGameSecond(), "流动时钟污染时刻必须钳制回引擎位置");
        assertTrue(st.getHunger() >= 60, "仅补 1000 游戏秒衰减+恢复，hunger 不应被一次性衰减归零");
    }

    /**
     * P0-2: stateSegment, which lazily compensates the current state segment for decisions and dialogue, clamps an
     * advanced moment the same way, so the row's game_second never runs ahead of the engine position.
     */
    @Test
    void stateSegment_gameSecondBeyondEngineIsClamped() throws Exception {
        injectClockMock(10000L, 2L);
        ActorNpcState st = newState(10L, "special", "npc:5", 9000L);
        stateStore.add(st);
        service.stateSegment(10L, "npc:5", 7552800L);
        assertEquals(10000L, st.getGameSecond(), "状态段惰性补偿时刻应钳制到引擎位置");
    }

    /**
     * P0-2: the crowd schedule hook and the initial instant of a new row are clamped too, so neither ensureState nor
     * onCrowdSchedule stores a flowing clock value.
     */
    @Test
    void onCrowdSchedule_gameSecondBeyondEngineIsClamped() throws Exception {
        injectClockMock(10000L, 2L);
        com.holzyn.actor.domain.npc.profile.entity.ActorCharacter n =
                new com.holzyn.actor.domain.npc.profile.entity.ActorCharacter();
        n.setId(8L);
        n.setType("common");
        service.onCrowdSchedule(10L, 7552800L, List.of(n));
        ActorNpcState st = stateStore.get(stateStore.size() - 1);
        assertEquals(10000L, st.getGameSecond(), "人群作息挂钩时刻应钳制到引擎位置");
        assertEquals(70, st.getHunger(), "建行即钳制，不做虚假的大段衰减");
    }

    // ==================== P1-1 and P1-2 full expansion of recovery keywords (state cycle fix of) ====================

    /**
     * P1-1 core regression: the texts that used to miss, Lu Chenzhou filling his waterskin with hot water and eating
     * dry rations, searching his ration bag and taking a few swallows of hot water, plus the default crowd action of
     * foraging for food, now all hit the recovery mapping, so hunger and thirst rise correctly.
     */
    @Test
    void applyActionRecovery_expandedEatAndDrinkKeywords() {
        ActorNpcState st = newState(10L, "special", "npc:5", 0);
        st.setHunger(20);
        st.setThirst(20);
        // Dry rations plus hot water restore both hunger and thirst
        assertTrue(NpcStateService.applyActionRecovery(st, "先取水囊装热水，就着干粮充饥", "custom", 100L, props));
        assertEquals(60, st.getHunger(), "干粮/充饥命中 → +40");
        assertEquals(55, st.getThirst(), "热水/灌水命中 → +35");
        // The programmatic default crowd action text, foraging for food
        ActorNpcState crowd = newState(10L, "common", "npc:8", 0);
        crowd.setHunger(30);
        assertTrue(NpcStateService.applyActionRecovery(crowd, "觅食充饥", "eat", 100L, props));
        assertEquals(70, crowd.getHunger());
    }

    /**
     * P1-2 core regression: type=rest now lines up with the recovery mapping, so closing the eyes and breathing slowly
     * to ease discomfort, a rest action that left health at 15 in a 24 hour soak, now restores 45 energy and 5 health.
     */
    @Test
    void applyActionRecovery_restTypeAligns() {
        ActorNpcState st = newState(10L, "special", "npc:5", 0);
        st.setEnergy(20);
        st.setHealth(15);
        assertTrue(NpcStateService.applyActionRecovery(st, "闭目调息以缓解身体不适", "rest", 100L, props));
        assertEquals(65, st.getEnergy(), "rest 关键词命中 → +45");
        assertEquals(20, st.getHealth(), "睡眠附带健康微恢复 → +5");
        assertNotNull(st.getLastSleepGameSecond());
    }

    /**
     * P1-1: the expanded words for all five categories, toilet, wash, chat, play and treat, now match, namely
     * relieving oneself, washing up, chatting with neighbours, listening to opera and having a doctor take the pulse.
     */
    @Test
    void applyActionRecovery_expandedOtherCategories() {
        ActorNpcState st = newState(10L, "special", "npc:5", 0);
        st.setBladder(20); st.setHygiene(40); st.setSocial(20); st.setFun(20); st.setHealth(50);
        assertTrue(NpcStateService.applyActionRecovery(st, "寻处僻静出恭", "custom", 100L, props));
        assertEquals(75, st.getBladder(), "出恭命中 → +55");
        assertTrue(NpcStateService.applyActionRecovery(st, "晨起梳洗", "custom", 100L, props));
        assertEquals(90, st.getHygiene(), "梳洗命中 → +50");
        assertTrue(NpcStateService.applyActionRecovery(st, "与邻人拉家常", "custom", 100L, props));
        assertEquals(45, st.getSocial(), "拉家常命中 → +25");
        assertTrue(NpcStateService.applyActionRecovery(st, "去村口听戏", "custom", 100L, props));
        assertEquals(45, st.getFun(), "听戏命中 → +25");
        assertTrue(NpcStateService.applyActionRecovery(st, "去医馆请郎中诊脉", "custom", 100L, props));
        assertEquals(80, st.getHealth(), "诊脉命中 → +30");
    }

    // ==================== Governance batch 0, card 1: applyCrowdAction normalizes locationId ====================

    /**
     * G-CROWD-LOC-01, the card 1 fix assertion that started out failing: after a crowd move the locationId agrees with
     * the normalized location. The wrong value seen at the time was that applyCrowdAction wrote only location and left
     * locationId alone, so PerceptionService filtered presence by a stale locationId. The guard against a false pass is
     * a target of the market, which forces the move branch so that an empty target cannot slip past it.
     */
    @Test
    void applyCrowdAction_moveWritesNormalizedLocationId() throws Exception {
        // Location normalization goes through LocationQueryPort (P10) while the field keeps the legacy name locationNormalizationService
        com.holzyn.actor.shared.port.world.LocationQueryPort locPort =
                Mockito.mock(com.holzyn.actor.shared.port.world.LocationQueryPort.class);
        when(locPort.locationIdOf(1L, "集市")).thenReturn(21L);
        when(locPort.canonicalLocationName(1L, "集市")).thenReturn("集市");
        java.lang.reflect.Field f = NpcStateService.class.getDeclaredField("locationNormalizationService");
        f.setAccessible(true);
        f.set(service, locPort);

        ActorCharacter npc = new ActorCharacter();
        npc.setId(10L);
        npc.setProjectId(1L);
        npc.setName("张三");
        npc.setType("common");
        npc.setLocation("村口");
        npc.setLocationId(5L);

        service.applyCrowdAction(1L, npc,
                new CrowdDecisionParse.CrowdAction("去集市采购", "move", "集市", "采购"), 1000L);

        assertEquals("集市", npc.getLocation(), "中间态：位置已更新（现状已成立）");
        assertEquals(21L, npc.getLocationId(), "人群移动后 locationId 与地点表归一一致（集市=21）");
    }

    private com.holzyn.actor.domain.world.entity.ActorWorldLocation locEntity(Long id, String name) {
        com.holzyn.actor.domain.world.entity.ActorWorldLocation l =
                new com.holzyn.actor.domain.world.entity.ActorWorldLocation();
        l.setId(id);
        l.setName(name);
        return l;
    }

    // ==================== P2-3 BrainStrategy decision chain for common NPCs ====================

    /** Test character for a common NPC, with type common and ref npc:8. */
    private ActorCharacter commonNpc() {
        ActorCharacter npc = new ActorCharacter();
        npc.setId(8L);
        npc.setProjectId(10L);
        npc.setName("王五");
        npc.setType("common");
        npc.setLocation("村口");
        return npc;
    }

    /**
     * Wires in the real Router, where the common chain runs danger forcing, then stage gating, then fast selection,
     * then probabilistic selection, with the service itself as the strategy delegation target.
     *
 * Since the repository has to be wired in as well: npc only knows AgentBrainPort (P100), and the port
     * implementation looks the entity up in the repository by characterId because it cannot accept an entity without
     * leaking one. So the instance under test must be the one placed in the repository mock rather than a fresh
     * commonNpc() call. Otherwise the ELDER stage gating case receives a copy without a stage, the behaviour silently
     * falls back to probabilistic selection, and the assertion looks like a pass while never reaching the gate.
     */
    private void wireRealRouter(ActorCharacter npc) throws Exception {
        com.holzyn.actor.domain.npc.profile.repository.ActorCharacterRepository repo =
                Mockito.mock(com.holzyn.actor.domain.npc.profile.repository.ActorCharacterRepository.class);
        when(repo.findById(npc.getId())).thenReturn(Optional.of(npc));
        // CrowdDrivePortAdapter reads characters by project and id so that ids cannot leak across worlds, so both queries need stubbing
        when(repo.findByIdAndProjectId(npc.getId(), npc.getProjectId())).thenReturn(Optional.of(npc));
        // the strategy chain now depends on ports, PhysioPort and CrowdDrivePort, so the real adapters are wired back into the service under test
        com.holzyn.actor.shared.port.character.CrowdDrivePort crowdDrive =
                com.holzyn.actor.testsupport.ViewFixtures.crowdDrivePort(service, repo);
        com.holzyn.actor.domain.agent.brain.strategy.PhysioDangerStrategy danger =
                new com.holzyn.actor.domain.agent.brain.strategy.PhysioDangerStrategy();
        org.springframework.test.util.ReflectionTestUtils.setField(danger, "crowdDrivePort", crowdDrive);
        // O6 developmental evolution: the real stage_gating strategy, which does not apply to common NPCs without a stage, so earlier tests behave the same
        com.holzyn.actor.domain.agent.brain.strategy.DevelopmentalGatingStrategy gating =
                com.holzyn.actor.testsupport.PortStubs.fill(new com.holzyn.actor.domain.agent.brain.strategy.DevelopmentalGatingStrategy());
        com.holzyn.actor.shared.port.growth.GrowthRuntimePort growthGate =
                org.mockito.Mockito.mock(com.holzyn.actor.shared.port.growth.GrowthRuntimePort.class);
        org.mockito.Mockito.when(growthGate.growthEnabled()).thenReturn(true);
        org.springframework.test.util.ReflectionTestUtils.setField(gating, "growthProperties", growthGate);
        com.holzyn.actor.domain.agent.brain.strategy.CrowdChoiceStrategy choice =
                new com.holzyn.actor.domain.agent.brain.strategy.CrowdChoiceStrategy();
        org.springframework.test.util.ReflectionTestUtils.setField(choice, "crowdDrivePort", crowdDrive);
        com.holzyn.actor.domain.agent.brain.strategy.ProbabilisticStrategy prob =
                new com.holzyn.actor.domain.agent.brain.strategy.ProbabilisticStrategy();
        org.springframework.test.util.ReflectionTestUtils.setField(prob, "crowdDrivePort", crowdDrive);
        com.holzyn.actor.domain.agent.brain.strategy.BrainStrategyRouter router =
                new com.holzyn.actor.domain.agent.brain.strategy.BrainStrategyRouter(
                        java.util.List.of(danger, gating, choice, prob));

        setField(service, "brainStrategyRouter",
                new com.holzyn.actor.domain.agent.plugin.AgentBrainPortAdapter(
                        provider(router), provider(null),
                        provider(com.holzyn.actor.testsupport.ViewFixtures.queryPort(repo, null))));
    }

    /** ObjectProvider test double that answers only getIfAvailable, the single accessor the adapter uses. */
    @SuppressWarnings("unchecked")
    private static <T> org.springframework.beans.factory.ObjectProvider<T> provider(T instance) {
        org.springframework.beans.factory.ObjectProvider<T> p =
                Mockito.mock(org.springframework.beans.factory.ObjectProvider.class);
        when(p.getIfAvailable()).thenReturn(instance);
        return p;
    }

    /**
     * Danger forcing at the head of the common NPC chain (P2-3): a danger zone hit becomes a programmatic forced action
     * with no AI call, ahead of fast selection and probabilistic selection, which matches the danger-first semantics of
     * special NPCs where any trigger source runs ahead of the fast path.
     */
    @Test
    void decideCrowdAction_routerChainDangerForcesFirst() throws Exception {
        ActorCharacter npc = commonNpc();
        wireRealRouter(npc);
        ActorNpcState st = newState(10L, "common", "npc:8", 0);
        st.setHunger(10);
        stateStore.add(st);

        CrowdDecisionParse.CrowdAction drive = service.decideCrowdAction(10L, npc, 1000L);

        assertNotNull(drive, "危险区普通 NPC 链首强制产出行动");
        assertEquals("eat", drive.actionType());
        assertTrue(drive.action().contains("充饥") || drive.action().contains("用餐"),
                "危险行动文本对齐 onNpcAction 恢复关键词");
        assertEquals("生理需求危险区强制（0 AI）", drive.reason());
    }

    /**
     * Chain of responsibility for common NPCs (P2-3): with no danger hit and a fast selection miss, because no
     * decision model or AI is wired, the probabilistic layer produces a need satisfying action under the Sims model.
     */
    @Test
    void decideCrowdAction_routerChainFallsToProbabilistic() throws Exception {
        ActorCharacter npc = commonNpc();
        wireRealRouter(npc);
        ActorNpcState st = newState(10L, "common", "npc:8", 0);
        st.setHunger(80);
        st.setEnergy(30); // no danger, but low energy offers a probabilistic candidate
        stateStore.add(st);

        CrowdDecisionParse.CrowdAction drive = service.decideCrowdAction(10L, npc, 1000L);

        assertNotNull(drive, "快选择未命中 → 概率化产出");
        assertEquals("概率化需求满足", drive.reason());
        assertEquals("rest", drive.actionType(), "精力低 → 歇息需求满足");
    }

    /** Empty chain for a common NPC (P2-3): danger, fast selection and probabilistic selection all miss, so the call returns null and the caller's routine state machine takes over. */
    @Test
    void decideCrowdAction_routerChainEmptyReturnsNull() throws Exception {
        ActorCharacter npc = commonNpc();
        wireRealRouter(npc);
        ActorNpcState st = newState(10L, "common", "npc:8", 0);
        st.setHunger(80);
        st.setEnergy(80); // everything normal, so there is no need candidate
        stateStore.add(st);

        assertNull(service.decideCrowdAction(10L, npc, 1000L),
                "链空 → null（调用方作息状态机兜底，与 P2-3 前一致）");
    }

    /** Stage gating in the common NPC chain (O6 developmental evolution): an idle ELDER hands over to the stage_gating behaviour. */
    @Test
    void decideCrowdAction_routerChainStageGatingForElder() throws Exception {
        ActorCharacter npc = commonNpc();
        npc.setStage("ELDER");
        wireRealRouter(npc);
        ActorNpcState st = newState(10L, "common", "npc:8", 0);
        st.setHunger(80);
        st.setEnergy(80);
        stateStore.add(st);

        CrowdDecisionParse.CrowdAction drive = service.decideCrowdAction(10L, npc, 1000L);

        assertNotNull(drive, "受限阶段普通 NPC 空闲 → 阶段行为接管（非概率化）");
        assertTrue(drive.reason().contains("发育阶段行为"), "reason 标注发育阶段行为：" + drive.reason());
        assertFalse(drive.action().isBlank(), "行动文本非空");
    }

    /** Stimulus yielding in the common NPC chain (O6 developmental evolution): an ELDER facing an environmental stimulus makes stage_gating yield and the chain continues. */
    @Test
    void decideCrowdAction_routerChainStageGatingYieldsToEnvironment() throws Exception {
        ActorCharacter npc = commonNpc();
        npc.setStage("ELDER");
        wireRealRouter(npc);
        ActorNpcState st = newState(10L, "common", "npc:8", 0);
        st.setHunger(80);
        st.setEnergy(80);
        stateStore.add(st);

        CrowdDecisionParse.CrowdAction drive =
                service.decideCrowdAction(10L, npc, 1000L, "天色骤变，大雨将至");

        // The environmental stimulus makes stage gating yield, and with no decision model or AI wired the chain returns null so the caller's state machine takes over
        assertNull(drive, "环境刺激让路：不产出阶段行为模板，交还既有链");
    }

    /** With no router wired, which is the unit test baseline, the legacy inline pipeline runs and returns null because no decision model or AI is wired. */
    @Test
    void decideCrowdAction_legacyPathWithoutRouter() {
        assertNull(service.decideCrowdAction(10L, commonNpc(), 1000L),
                "legacy 内联管线：决策模型/AI 未装配 → null（调用方回退概率化/状态机）");
    }

    /** dangerDrive, the public delegation point for danger forcing on common NPCs: it forces an action in the danger zone and returns null once the state is normal again. */
    @Test
    void dangerDrive_forcesInDangerZoneOnly() {
        ActorNpcState st = newState(10L, "common", "npc:8", 0);
        st.setHunger(10);
        stateStore.add(st);

        CrowdDecisionParse.CrowdAction drive = service.dangerDrive(10L, commonNpc(), 1000L);
        assertNotNull(drive, "危险区强制产出");
        assertEquals("eat", drive.actionType());

        st.setHunger(80);
        assertNull(service.dangerDrive(10L, commonNpc(), 1000L), "恢复常态 → 无危险 → null");
    }

    /** crowdChoiceDrive, the public delegation point for fast selection on common NPCs: it returns null when no decision model or AI is wired, and the chain continues. */
    @Test
    void crowdChoiceDrive_fallsBackNullWhenUnwired() {
        assertNull(service.crowdChoiceDrive(10L, commonNpc(), 1000L, null),
                "决策模型/AI 未装配 → null（链继续到概率化）");
    }

    // ==================== characterInfoLine context injection (root fix of) ====================

    /** With an injector wired, characterInfoLine prepends the world view and my identity and situation, so the AI appraises from the standpoint of this particular person. */
    @Test
    void characterInfoLine_injectsContextBeforeBaseIdentity() throws Exception {
        com.holzyn.actor.domain.agent.context.AiContextInjector injector =
                Mockito.mock(com.holzyn.actor.domain.agent.context.AiContextInjector.class);
        when(injector.compose(10L, "npc:5"))
                .thenReturn("【World setting】\n青禾村四面环山。\n\n【Who you are】\n姓名：沈砚秋（青禾村村长）");
        setField(service, "aiContextInjector", contextPort(injector));

        ActorCharacter ch = new ActorCharacter();
        ch.setName("沈砚秋");
        ch.setTitle("青禾村村长");
        com.holzyn.actor.domain.npc.profile.repository.ActorCharacterRepository charRepo =
                Mockito.mock(com.holzyn.actor.domain.npc.profile.repository.ActorCharacterRepository.class);
        when(charRepo.findById(5L)).thenReturn(Optional.of(ch));
        setField(service, "characterRepository", charRepo);

        String line = invokeCharacterInfoLine(10L, "special", "npc:5");
        assertTrue(line.startsWith("【World setting】"));
        assertTrue(line.contains("【Who you are】"));
        assertTrue(line.contains("沈砚秋"));
        assertTrue(line.contains("身份：「沈砚秋」（青禾村村长）"));
        assertTrue(line.indexOf("【World setting】") < line.indexOf("身份："),
                "注入段应在简化身份行之前");
    }

    /** Without an injector the simplified identity line is kept, which never blocks and preserves earlier behaviour. */
    @Test
    void characterInfoLine_withEmptyInjector_keepsSimplifiedIdentity() throws Exception {
        setField(service, "aiContextInjector",
                com.holzyn.actor.testsupport.PortStubs.stub(com.holzyn.actor.shared.port.agent.AgentContextPort.class));
        ActorCharacter ch = new ActorCharacter();
        ch.setName("沈砚秋");
        ch.setTitle("青禾村村长");
        com.holzyn.actor.domain.npc.profile.repository.ActorCharacterRepository charRepo =
                Mockito.mock(com.holzyn.actor.domain.npc.profile.repository.ActorCharacterRepository.class);
        when(charRepo.findById(5L)).thenReturn(Optional.of(ch));
        setField(service, "characterRepository", charRepo);

        String line = invokeCharacterInfoLine(10L, "special", "npc:5");
        assertEquals("身份：「沈砚秋」（青禾村村长）", line);
    }

    /** With an injector wired but no character dossier, the injected block is still prepended because the world view remains, and the identity line falls back to a generic label. */
    @Test
    void characterInfoLine_injectsWorldEvenWhenIdentityMissing() throws Exception {
        com.holzyn.actor.domain.agent.context.AiContextInjector injector =
                Mockito.mock(com.holzyn.actor.domain.agent.context.AiContextInjector.class);
        when(injector.compose(10L, "npc:99"))
                .thenReturn("【World setting】\n青禾村四面环山。");
        setField(service, "aiContextInjector", contextPort(injector));
        String line = invokeCharacterInfoLine(10L, "special", "npc:99");
        assertTrue(line.startsWith("【World setting】"));
        assertTrue(line.contains("身份：角色"));
    }

    private String invokeCharacterInfoLine(Long projectId, String npcType, String npcRef) throws Exception {
        java.lang.reflect.Method m = NpcStateService.class.getDeclaredMethod(
                "characterInfoLine", Long.class, String.class, String.class);
        m.setAccessible(true);
        return (String) m.invoke(service, projectId, npcType, npcRef);
    }

    // ==================== Segments 2D and 2E injected into AI emotion appraisal (batch 4 memory and reflection chain, segment 2F alignment) ====================

    /**
     * Batch 4, segment 2F alignment: the AI emotion appraisal request prepends decisionStatePrefix, segment 2D for the
     * current world dynamics and segment 2E for the current state, on top of character_info from segments 1A and 1C, so
     * the AI has this moment's situation to judge the emotion from.
     */
    @Test
    void doEvaluateEmotion_prependsSegment2DAnd2E() throws Exception {
        com.holzyn.actor.domain.agent.context.AiContextInjector injector =
                Mockito.mock(com.holzyn.actor.domain.agent.context.AiContextInjector.class);
        when(injector.compose(10L, "npc:5"))
                .thenReturn("【World setting】\n青禾村四面环山。\n\n【Who you are】\n姓名：沈砚秋（青禾村村长）");
        when(injector.decisionStatePrefix(10L, "npc:5", 3600L))
                .thenReturn("【World now】\n世界历 0001年01月01日 01时00分 · 夏季\n\n"
                        + "【Current state】\n- 需求：饥饿 68/100（略饿）\n- 情绪：担忧（强度 42）");
        setField(service, "aiContextInjector", contextPort(injector));

        ActorCharacter ch = new ActorCharacter();
        ch.setName("沈砚秋");
        ch.setTitle("青禾村村长");
        com.holzyn.actor.domain.npc.profile.repository.ActorCharacterRepository charRepo =
                Mockito.mock(com.holzyn.actor.domain.npc.profile.repository.ActorCharacterRepository.class);
        when(charRepo.findById(5L)).thenReturn(Optional.of(ch));
        setField(service, "characterRepository", charRepo);

        com.holzyn.actor.shared.port.PromptCatalog pts =
                Mockito.mock(com.holzyn.actor.shared.port.PromptCatalog.class);
        com.holzyn.actor.ai.spring.AiSpringChatGateway gateway =
                Mockito.mock(com.holzyn.actor.ai.spring.AiSpringChatGateway.class);
        com.holzyn.actor.shared.port.UsageMeter usage =
                Mockito.mock(com.holzyn.actor.shared.port.UsageMeter.class);
        setField(service, "promptTemplateService", pts);
        setField(service, "aiChatGateway", gateway);
        setField(service, "usageLogService", usage);
        when(pts.render(any(), any(), Mockito.eq("npc_emotion_eval"), any())).thenReturn("情绪评估模板");
        // The AI returns invalid JSON, parsing yields null and the code falls back to programmatic appraisal; the request is still sent, so the injected segments can be captured
        when(gateway.chatCompletion(any(), any(), any(), any()))
                .thenReturn(new com.holzyn.actor.shared.dto.ai.AiChatResult("不是JSON", "test-model", 10, 10, 20, 1L));

        // doEvaluateEmotion is invoked through reflection because the async entry point evaluateEmotion runs on a virtual thread, so the test calls the private method synchronously
        java.lang.reflect.Method m = NpcStateService.class.getDeclaredMethod("doEvaluateEmotion",
                Long.class, String.class, String.class, String.class, String.class, Long.class);
        m.setAccessible(true);
        m.invoke(service, 10L, "npc:5", "special", "行动执行", "前往村口粮铺", 3600L);

        // Capture the actual request: the user message should carry segment 2D for world dynamics and 2E for the current state, ahead of the emotion appraisal template
        org.mockito.ArgumentCaptor<com.holzyn.actor.shared.dto.ai.AiChatRequest> reqCaptor =
                org.mockito.ArgumentCaptor.forClass(com.holzyn.actor.shared.dto.ai.AiChatRequest.class);
        Mockito.verify(gateway).chatCompletion(any(), any(), any(), reqCaptor.capture());
        String user = reqCaptor.getValue().messages().get(1).content();
        assertTrue(user.contains("【World now】"), "应含段2D世界动态: " + user);
        assertTrue(user.contains("【Current state】"), "应含段2E当前状态: " + user);
        assertTrue(user.indexOf("【World now】") < user.indexOf("【Current state】"), "段2D 应在段2E 前");
        assertTrue(user.indexOf("【Current state】") < user.indexOf("情绪评估模板"), "段2D/2E 应在模板前");
    }

    /** Wraps the legacy AiContextInjector as an AgentContextPort, since from npc only knows the port. */
    private static com.holzyn.actor.shared.port.agent.AgentContextPort contextPort(
            com.holzyn.actor.domain.agent.context.AiContextInjector injector) {
        return new com.holzyn.actor.domain.agent.plugin.AgentContextPortAdapter(provider(injector));
    }

    /**
     * Applying needs must re-derive mood instead of storing a caller-supplied value.
     *
     * Two rules used to coexist for the same column: this service derived mood from the gauges
     * plus emotion, while the port adapter wrote whatever the caller passed. The payload no
     * longer carries mood, and this pins the one remaining rule: mood always equals
     * deriveMood(row) after the gauges change.
     */
    @Test
    void applyNeedsRecomputesMoodInsteadOfTrustingCaller() {
        ActorNpcState row = new ActorNpcState();
        row.setId(1L);
        row.setProjectId(1L);
        row.setNpcType("special");
        row.setNpcRef("npc:7");
        row.setHunger(80);
        row.setThirst(80);
        row.setEnergy(80);
        row.setBladder(50);
        row.setHealth(100);
        row.setEmotionPleasure(-0.8);
        row.setEmotionIntensity(90);
        stateStore.add(row);

        // Independent probe: same emotion, gauges already at the values the call will write.
        ActorNpcState probe = new ActorNpcState();
        probe.setNpcType("special");
        probe.setHunger(5);
        probe.setThirst(5);
        probe.setEnergy(5);
        probe.setBladder(5);
        probe.setHealth(5);
        probe.setEmotionPleasure(-0.8);
        probe.setEmotionIntensity(90);
        int expected = NpcStateService.deriveMood(probe, props);

        service.applyNeeds(1L, "npc:7", new com.holzyn.actor.shared.dto.character.NpcNeedDraft(5, 5, 5, 5, 5));

        assertEquals(expected, row.getMood(), "心情必须由需求+情绪重算");
        assertEquals(5, row.getHunger().intValue());
    }

    /** A missing state row means nothing to write; the call must not create one. */
    @Test
    void applyNeedsLeavesUnknownRowsAlone() {
        service.applyNeeds(1L, "npc:404", new com.holzyn.actor.shared.dto.character.NpcNeedDraft(1, 1, 1, 1, 1));
        assertTrue(stateStore.isEmpty());
    }

    private static void setField(Object target, String field, Object value) throws Exception {
        java.lang.reflect.Field f = target.getClass().getDeclaredField(field);
        f.setAccessible(true);
        f.set(target, value);
    }
}
