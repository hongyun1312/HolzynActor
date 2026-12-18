package com.holzyn.actor.domain.npc.state.service;

import com.holzyn.actor.domain.growth.persona.PersonaPhysioViews;
import com.holzyn.actor.shared.util.PhysioProfile;
import com.holzyn.actor.domain.npc.state.config.NpcStateProperties;
import com.holzyn.actor.domain.npc.state.entity.ActorNpcState;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import com.holzyn.actor.domain.npc.state.service.NpcStateService;

/**
 * Unit tests for PhysioProfile (O6 track G1a: linking the persona physiological baseline with the NPC state module).
 *
 * The purpose is to lock in verifiable evidence that the physiological baseline does not live independently of the
 * state module:
 *
 * 1. Conversion correctness, where persona dimension 3 (metabolism, meal cycle, sleep need, chronotype, pain
 *    tolerance, cold tolerance, heat tolerance) becomes per individual effective coefficients.
 * 2. Individual sleep phase, where early birds, intermediate types and night owls each get their own night window
 *    instead of one global window.
 * 3. Linkage in effect, where a fast and a slow metabolism NPC decay different hunger values over the same stretch of
 *    time, which proves the persona numbers really drive the state module rather than sitting in text as decoration.
 * 4. No blocking, where a dirty JSON payload or a missing field falls back to the default coefficients so the state
 *    module never stalls.
 *
 * Module: domain/npc/state/service (tests).
 */
class PhysioProfileTest {

    /** Turns the persona dimension 3 JSON into effective coefficients through the production path: PersonaPhysioViews parses it and PhysioProfile converts it. */
    private static PhysioProfile fromPhysioJson(String json) {
        return PhysioProfile.from(PersonaPhysioViews.ofJson(json));
    }

    /** Builds a persona dimension 3 JSON payload whose field names are snake_case, matching persona_schema_v2. */
    private static String physioJson(String metabolism, double mealCycle, double sleepNeed,
                                     String chronotype, int pain, int cold, int heat) {
        return "{"
                + "\"chronotype\":\"" + chronotype + "\","
                + "\"sleep_need_hours\":" + sleepNeed + ","
                + "\"meal_cycle_hours\":" + mealCycle + ","
                + "\"metabolism\":\"" + metabolism + "\","
                + "\"pain_tolerance\":" + pain + ","
                + "\"cold_tolerance\":" + cold + ","
                + "\"heat_tolerance\":" + heat
                + "}";
    }

    /** Default coefficients are all 1.0 with a 22-6 sleep window, which equals the state module global default and leaves NPCs without a dossier unchanged. */
    @Test
    void defaultsAreNeutral() {
        PhysioProfile d = PhysioProfile.defaults();
        assertEquals(1.0, d.hungerScale(), 1e-9);
        assertEquals(1.0, d.thirstScale(), 1e-9);
        assertEquals(1.0, d.energyScale(), 1e-9);
        assertEquals(1.0, d.bowelScale(), 1e-9);
        assertEquals(8.0, d.sleepNeedHours(), 1e-9);
        assertEquals(22, d.sleepStartHour());
        assertEquals(6, d.sleepEndHour());
        assertEquals(1.0, d.painFactor(), 1e-9);
    }

    /** Missing or dirty data never blocks: a null JSON, an invalid JSON and a missing field all fall back to the default coefficients. */
    @Test
    void dirtyJsonFallsBackToDefaults() {
        assertEquals(1.0, fromPhysioJson(null).hungerScale(), 1e-9);
        assertEquals(1.0, fromPhysioJson("").hungerScale(), 1e-9);
        assertEquals(1.0, fromPhysioJson("{不是合法 JSON").hungerScale(), 1e-9);
        assertEquals(1.0, fromPhysioJson("{}").hungerScale(), 1e-9);
        assertEquals(1.0, PhysioProfile.fromCoefJson("垃圾").hungerScale(), 1e-9);
    }

    /** Conversion: a slow metabolism slows hunger and thirst, while a fast one speeds everything up. */
    @Test
    void metabolismScalesDecay() {
        PhysioProfile slow = fromPhysioJson(physioJson("slow", 8, 8, "intermediate", 5, 5, 5));
        PhysioProfile normal = fromPhysioJson(physioJson("normal", 8, 8, "intermediate", 5, 5, 5));
        PhysioProfile fast = fromPhysioJson(physioJson("fast", 8, 8, "intermediate", 5, 5, 5));
        assertEquals(0.85, slow.hungerScale(), 1e-9);
        assertEquals(1.00, normal.hungerScale(), 1e-9);
        assertEquals(1.18, fast.hungerScale(), 1e-9);
        assertTrue(slow.thirstScale() < normal.thirstScale(), "代谢慢 → 口渴更慢");
        assertTrue(fast.thirstScale() > normal.thirstScale(), "代谢快 → 口渴更快");
    }

    /** Conversion: a shorter meal cycle makes hunger build faster, measured against the eight game hour baseline. */
    @Test
    void mealCycleScalesHunger() {
        PhysioProfile every6 = fromPhysioJson(physioJson("normal", 6, 8, "intermediate", 5, 5, 5));
        PhysioProfile every12 = fromPhysioJson(physioJson("normal", 12, 8, "intermediate", 5, 5, 5));
        // 8/6 is about 1.33 and 8/12 about 0.67
        assertEquals(1.33, every6.hungerScale(), 0.01);
        assertEquals(0.67, every12.hungerScale(), 0.01);
        assertTrue(every6.hungerScale() > every12.hungerScale(), "吃得勤的人饿得快");
    }

    /** Conversion: a shorter sleep need drains energy more slowly, measured against the eight hour baseline. */
    @Test
    void sleepNeedScalesEnergy() {
        PhysioProfile lightSleeper = fromPhysioJson(physioJson("normal", 8, 6.0, "intermediate", 5, 5, 5));
        PhysioProfile heavySleeper = fromPhysioJson(physioJson("normal", 8, 9.0, "intermediate", 5, 5, 5));
        assertEquals(0.75, lightSleeper.energyScale(), 0.01);
        assertEquals(1.13, heavySleeper.energyScale(), 0.01);
    }

    /** Individual sleep phase: early bird, intermediate type and night owl each get a different window. */
    @Test
    void chronotypeShiftsSleepWindow() {
        PhysioProfile early = fromPhysioJson(physioJson("normal", 8, 8, "early_bird", 5, 5, 5));
        PhysioProfile mid = fromPhysioJson(physioJson("normal", 8, 8, "intermediate", 5, 5, 5));
        PhysioProfile owl = fromPhysioJson(physioJson("normal", 8, 8, "night_owl", 5, 5, 5));
        assertEquals(21, early.sleepStartHour());
        assertEquals(22, mid.sleepStartHour());
        assertEquals(24, owl.sleepStartHour());
        assertEquals(8, owl.sleepEndHour());

        // At 21:00 the early bird is already asleep while the intermediate type and the night owl are still awake
        assertTrue(early.isSleepWindow(21));
        assertFalse(mid.isSleepWindow(21));
        assertFalse(owl.isSleepWindow(21));
        // At 03:00 all three are asleep
        assertTrue(early.isSleepWindow(3));
        assertTrue(mid.isSleepWindow(3));
        assertTrue(owl.isSleepWindow(3));
        // At 10:00 all three are awake
        assertFalse(early.isSleepWindow(10));
        assertFalse(owl.isSleepWindow(10));
    }

    /** Conversion: tolerance thresholds become coefficients, so high pain tolerance slows health erosion and low cold tolerance amplifies cold sensitivity. */
    @Test
    void toleranceScalesFactors() {
        PhysioProfile hardy = fromPhysioJson(physioJson("normal", 8, 8, "intermediate", 8, 8, 8));
        PhysioProfile frail = fromPhysioJson(physioJson("normal", 8, 8, "intermediate", 2, 2, 2));
        assertEquals(0.7, hardy.painFactor(), 1e-9);
        assertEquals(1.3, frail.painFactor(), 1e-9);
        assertEquals(0.7, hardy.coldSens(), 1e-9);
        assertEquals(1.3, frail.coldSens(), 1e-9);
        assertTrue(frail.painFactor() > hardy.painFactor(), "耐受低 → 健康侵蚀更快");
    }

    /** The coefficient JSON survives a round trip unchanged, both as stored and as read back. */
    @Test
    void coefJsonRoundTrip() {
        PhysioProfile p = fromPhysioJson(
                physioJson("slow", 8.5, 6.5, "early_bird", 7, 3, 5)).withEndurance(4);
        String json = p.toJson();
        assertNotNull(json);
        assertTrue(json.contains("hungerScale"));
        PhysioProfile back = PhysioProfile.fromCoefJson(json);
        assertEquals(p.hungerScale(), back.hungerScale(), 1e-9);
        assertEquals(p.sleepNeedHours(), back.sleepNeedHours(), 1e-9);
        assertEquals(p.sleepStartHour(), back.sleepStartHour());
        assertEquals(p.coldSens(), back.coldSens(), 1e-9);
        assertEquals(p.recoverScale(), back.recoverScale(), 1e-9);
        assertEquals(p.chronotype(), back.chronotype());
    }

    /**
     * Linkage check, and the main reason this test class exists: over the same stretch of time and under the same
     * global configuration, two NPCs that differ only in their physiological coefficients must decay differently,
     * which proves the persona dimension 3 numbers really drive the NPC state module instead of being decorative data
     * that lives apart from it.
     */
    @Test
    void applyDecayUsesPerNpcPhysioProfile() {
        NpcStateProperties props = new NpcStateProperties();
        long from = 12 * 3600L;      // 12:00 on the current day, in daylight, when all three are awake
        long to = from + 10 * 3600L; // advance ten game hours

        ActorNpcState slow = new ActorNpcState();
        slow.setNpcType("common");
        slow.setHunger(70);
        slow.setEnergy(80);
        slow.setPhysioCoefJson(fromPhysioJson(
                physioJson("slow", 8, 8, "intermediate", 5, 5, 5)).toJson());

        ActorNpcState fast = new ActorNpcState();
        fast.setNpcType("common");
        fast.setHunger(70);
        fast.setEnergy(80);
        fast.setPhysioCoefJson(fromPhysioJson(
                physioJson("fast", 6, 8, "intermediate", 5, 5, 5)).toJson());

        NpcStateService.applyDecay(slow, from, to, props);
        NpcStateService.applyDecay(fast, from, to, props);

        assertTrue(fast.getHunger() < slow.getHunger(),
                "代谢快 + 吃得勤的 NPC 应更饿：fast=" + fast.getHunger() + " slow=" + slow.getHunger());

        // An NPC without coefficients equals the global default, whose values are all 1.0
        ActorNpcState plain = new ActorNpcState();
        plain.setNpcType("common");
        plain.setHunger(70);
        plain.setEnergy(80);
        NpcStateService.applyDecay(plain, from, to, props);
        assertTrue(plain.getHunger() > fast.getHunger() && plain.getHunger() < slow.getHunger(),
                "默认系数应落在 slow 与 fast 之间：plain=" + plain.getHunger());
    }

    /**
     * The second linkage check: an individual sleep phase sends two NPCs down different branches at the same instant,
     * so one recovers energy while the other keeps spending it.
     */
    @Test
    void applyDecayHonoursIndividualSleepWindow() {
        NpcStateProperties props = new NpcStateProperties();
        // From 21:00 to 23:00 the early bird (21-5) should be in sleep recovery, the intermediate type (22-6) enters after 22:00, and the night owl (24-8) is still awake
        long from = 21 * 3600L;
        long to = 23 * 3600L;

        ActorNpcState early = stateWith("early_bird", 40);
        ActorNpcState owl = stateWith("night_owl", 40);
        NpcStateService.applyDecay(early, from, to, props);
        NpcStateService.applyDecay(owl, from, to, props);

        assertTrue(early.getEnergy() > 40, "早鸟在 21-23 点应在睡眠恢复精力，实际 " + early.getEnergy());
        assertTrue(owl.getEnergy() < 40, "夜猫子在 21-23 点仍清醒，精力应继续下降，实际 " + owl.getEnergy());
    }

    /** Builds a state row with the given chronotype and starting energy. */
    private static ActorNpcState stateWith(String chronotype, int energy) {
        ActorNpcState st = new ActorNpcState();
        st.setNpcType("common");
        st.setHunger(70);
        st.setEnergy(energy);
        st.setPhysioCoefJson(fromPhysioJson(
                physioJson("normal", 8, 8, chronotype, 5, 5, 5)).toJson());
        return st;
    }
}