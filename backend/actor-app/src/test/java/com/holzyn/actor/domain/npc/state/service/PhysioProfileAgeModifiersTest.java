package com.holzyn.actor.domain.npc.state.service;

import com.holzyn.actor.domain.growth.persona.PersonaPhysioViews;
import com.holzyn.actor.shared.util.PhysioProfile;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

/**
 * Unit tests for age and capability modifier stacking (O6 track G2, pure logic).
 *
 * Verifies that withAgeModifiers multiplies each item from the baseline idempotently, clamps multipliers to the
 * existing ranges, returns a missing key or an empty map unchanged, and leaves the default tier untouched.
 */
class PhysioProfileAgeModifiersTest {

    private static final PhysioProfile BASE = PhysioProfile.defaults();

    @Test
    @DisplayName("老年修正：恢复/精力下降，感官敏感上升，数值落钳制区间")
    void elderModifiersApplied() {
        // Typical modifiers for the advanced old age tier, where capacity sits near 0.25
        Map<String, Double> mods = new LinkedHashMap<>();
        mods.put("recoverScale", 0.55);
        mods.put("energyScale", 0.70);
        mods.put("hungerScale", 0.85);
        mods.put("coldSens", 1.35);
        mods.put("heatSens", 1.25);
        mods.put("painFactor", 1.20);
        PhysioProfile aged = BASE.withAgeModifiers(mods);
        assertEquals(0.55, aged.recoverScale(), 1e-9);
        assertEquals(0.70, aged.energyScale(), 1e-9);
        assertEquals(0.85, aged.hungerScale(), 1e-9);
        assertEquals(1.35, aged.coldSens(), 1e-9);
        assertEquals(1.25, aged.heatSens(), 1e-9);
        assertEquals(1.20, aged.painFactor(), 1e-9);
        // Fields without a modifier keep the baseline
        assertEquals(1.0, aged.thirstScale(), 1e-9);
        assertEquals(1.0, aged.bowelScale(), 1e-9);
        assertEquals(8.0, aged.sleepNeedHours(), 1e-9);
        assertEquals("intermediate", aged.chronotype());
    }

    @Test
    @DisplayName("钳制：修正倍率极端值时系数不越界（衰减系统数值稳定）")
    void clampsOnExtremes() {
        Map<String, Double> mods = Map.of(
                "recoverScale", 5.0,
                "energyScale", 0.05,
                "coldSens", 9.0,
                "painFactor", 9.0);
        PhysioProfile aged = BASE.withAgeModifiers(mods);
        assertEquals(1.3, aged.recoverScale(), 1e-9);
        assertEquals(0.6, aged.energyScale(), 1e-9);
        assertEquals(1.6, aged.coldSens(), 1e-9);
        assertEquals(1.5, aged.painFactor(), 1e-9);
    }

    @Test
    @DisplayName("空表/null 原样返回（幂等入口不产生漂移）")
    void noModsNoChange() {
        assertSame(BASE, BASE.withAgeModifiers(null));
        assertSame(BASE, BASE.withAgeModifiers(Map.of()));
    }

    @Test
    @DisplayName("键缺失按 1.0 处理（只修正在表的项）")
    void missingKeysUntouched() {
        PhysioProfile aged = BASE.withAgeModifiers(Map.of("recoverScale", 0.5));
        assertEquals(0.5, aged.recoverScale(), 1e-9);
        assertEquals(1.0, aged.energyScale(), 1e-9);
        assertEquals(1.0, aged.hungerScale(), 1e-9);
    }

    @Test
    @DisplayName("③ 维解析 + 年龄修正 → toJson 往返（日级重算链路）")
    void refreshChainRoundTrip() {
        // Baseline: a fast metabolism sets the energyScale baseline to (7/8) x 1.08 = 0.945, because seven hours of sleep means less sleep and therefore slower drain
        String physioJson = "{\"chronotype\":\"early_bird\",\"sleep_need_hours\":7,\"metabolism\":\"fast\"}";
        PhysioProfile base = PhysioProfile.from(PersonaPhysioViews.ofJson(physioJson));
        PhysioProfile aged = base.withAgeModifiers(Map.of("recoverScale", 0.6, "energyScale", 0.8));
        String json = aged.toJson();
        PhysioProfile restored = PhysioProfile.fromCoefJson(json);
        assertEquals(0.6, restored.recoverScale(), 1e-9);
        // Idempotent stacking: 0.945 x 0.8 = 0.756 from the baseline, rounded to 0.76 on serialization
        assertEquals(0.76, restored.energyScale(), 1e-9);
        assertEquals("early_bird", restored.chronotype());
    }
}
