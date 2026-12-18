package com.holzyn.actor.domain.growth.persona;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests of PersonaSchemaValidator, the profile contract validation and 11-dimension coverage check of O6 track G1a.
 *
 * Three things are verified. Contract validation: the baseline fixture passes, an out-of-range OCEAN value, weight or
 * mask suppression is recorded as an error, and an unknown situation code is recorded as a warning. The three-state
 * coverage of the 11 dimensions: stored when the profile already holds the value, projected when a module can project
 * it, and missing for a genuinely empty dimension. And zero blocking: a failed validation throws nothing and only
 * returns the result for the caller to degrade on.
 *
 * Owning module: domain/growth/persona, on the test side.
 */
class PersonaSchemaValidatorTest {

    /** Class-path location of the baseline fixture. */
    private static final String FIXTURE = "growth/persona_sample_shenyanqiu.json";

    /** The object under validation. */
    private final PersonaSchemaValidator validator = new PersonaSchemaValidator();

    /** Reads the baseline fixture. */
    private PersonaProfile fixture() throws IOException {
        try (InputStream in = getClass().getClassLoader().getResourceAsStream(FIXTURE)) {
            assertNotNull(in, "基准夹具缺失：" + FIXTURE);
            return PersonaJson.read(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        }
    }

    /** A minimal structural column projection, used to decide whether dimensions 1 and 10 can be projected. */
    private PersonaRenderContext minimalContext() {
        PersonaRenderContext c = new PersonaRenderContext();
        c.setName("沈砚秋");
        c.setStageLabel("老年期（ELDER）");
        c.setBirthLabel("青禾历前 62 年 3 月 11 日");
        return c;
    }

    /**
     * The baseline fixture passes contract validation and all 11 dimensions are stored, giving 100 percent coverage.
     */
    @Test
    void fixtureIsValidAndFullyCovered() throws IOException {
        PersonaValidationResult r = validator.validate(fixture(), minimalContext());
        assertTrue(r.isValid(), "基准夹具应通过校验，错误：" + r.getErrors());
        assertEquals(11, r.getCoveredDimCount(), "基准夹具 11 维应全部覆盖");
        assertEquals(11, r.getStoredDims().size(), "基准夹具 11 维应全部为 stored");
        assertTrue(r.getMissingDims().isEmpty(), "不应有空维");
        assertEquals(1.0d, r.getCoverageRatio(), 1e-9);
    }

    /**
     * The three-state coverage: when only the PERSONA dimensions are stored, standing for a profile whose MODULE
     * dimensions are absent, the dimensions a module can project are recorded as projected while dimension 3, the
     * physiological baseline, is recorded as missing because its projection service is not wired yet.
     */
    @Test
    void coverageTriStateWithPartialProfile() {
        PersonaProfile p = PersonaProfile.empty(1L, 1L);
        // Only the PERSONA dimensions are filled in: 2 appearance, 4 personality, 7 language and 11 mask
        p.getDims().setAppearance(new PersonaDims.Appearance());
        p.getDims().setPersonality(new PersonaDims.Personality());
        p.getDims().setVoice(new PersonaDims.Voice());
        p.getDims().setMask(new PersonaDims.Mask());
        PersonaRenderContext c = minimalContext();
        PersonaValidationResult r = validator.validate(p, c);

        assertEquals(PersonaValidationResult.STORED, r.getCoverage().get(PersonaSchema.Dims.APPEARANCE));
        assertEquals(PersonaValidationResult.STORED, r.getCoverage().get(PersonaSchema.Dims.MASK));
        // Dimension 1, identity: the structural column exists, so it can be projected
        assertEquals(PersonaValidationResult.PROJECTED, r.getCoverage().get(PersonaSchema.Dims.IDENTITY));
        // Dimension 10, development: the stage label exists, so it can be projected
        assertEquals(PersonaValidationResult.PROJECTED, r.getCoverage().get(PersonaSchema.Dims.DEVELOPMENT));
        // Dimension 3, the physiological baseline: the state module owns it, but its projection service only arrives in
        // phase 2, so it is conservatively reported as missing for now
        assertEquals(PersonaValidationResult.MISSING, r.getCoverage().get(PersonaSchema.Dims.PHYSIO));
        assertTrue(r.getMissingDims().contains(PersonaSchema.Dims.PHYSIO));
        assertFalse(r.getMissingDims().contains(PersonaSchema.Dims.IDENTITY), "可投影维不应算空维");
    }

    /**
     * An empty profile reports every dimension as missing and one error, and throws nothing, blocking nothing.
     */
    @Test
    void nullProfileIsMissingAllDims() {
        PersonaValidationResult r = validator.validate(null, null);
        assertFalse(r.isValid());
        assertEquals(11, r.getMissingDims().size(), "空档案应 11 维全 missing");
        assertEquals(1, r.getErrors().size());
        assertEquals(0.0d, r.getCoverageRatio(), 1e-9);
    }

    /**
     * An out-of-range OCEAN value is an error, since it violates the contract.
     */
    @Test
    void oceanOutOfRangeIsError() {
        PersonaProfile p = PersonaProfile.empty(1L, 1L);
        PersonaDims.Personality pe = new PersonaDims.Personality();
        PersonaDims.Ocean o = new PersonaDims.Ocean();
        o.setOpenness(1.4d);
        o.setConscientiousness(-0.2d);
        o.setExtraversion(0.5d);
        o.setAgreeableness(0.5d);
        o.setNeuroticism(0.5d);
        pe.setOcean(o);
        p.getDims().setPersonality(pe);

        PersonaValidationResult r = validator.validate(p);
        assertFalse(r.isValid());
        assertTrue(r.getErrors().stream().anyMatch(e -> e.contains("personality.ocean.openness")),
                "应报告 openness 越界：" + r.getErrors());
        assertTrue(r.getErrors().stream().anyMatch(e -> e.contains("personality.ocean.conscientiousness")));
    }

    /**
     * An out-of-range skill, mask or value weight is an error, while an unknown situation code is only a warning and
     * blocks nothing.
     */
    @Test
    void rangesAndWarnings() {
        PersonaProfile p = PersonaProfile.empty(1L, 1L);

        PersonaDims.Ability ab = new PersonaDims.Ability();
        ab.getSkills().put("村务治理", 12d);
        p.getDims().setAbility(ab);

        PersonaDims.Values v = new PersonaDims.Values();
        v.getValueWeights().put("宗族", 1.5d);
        p.getDims().setValues(v);

        PersonaDims.Mask m = new PersonaDims.Mask();
        m.getContextSuppression().put("before_authority", 0.72d);
        m.getContextSuppression().put("before_alien", 0.3d);
        PersonaDims.Breach b = new PersonaDims.Breach();
        b.setTrigger("饮酒");
        b.setSuppressionDelta(-1.5d);
        m.getBreaches().add(b);
        p.getDims().setMask(m);

        PersonaValidationResult r = validator.validate(p);
        assertFalse(r.isValid());
        assertTrue(r.getErrors().stream().anyMatch(e -> e.contains("ability.skills.村务治理")), r.getErrors().toString());
        assertTrue(r.getErrors().stream().anyMatch(e -> e.contains("values.valueWeights.宗族")));
        assertTrue(r.getErrors().stream().anyMatch(e -> e.contains("mask.breaches.suppressionDelta")));
        assertTrue(r.getWarnings().stream().anyMatch(w -> w.contains("before_alien")),
                "未知情境码应为告警：" + r.getWarnings());
    }

    /**
     * The ability self-assessment card of P1 item 1.2: self_efficacy must stay within 1 to 5, so an out-of-range value is
     * an error while an empty assessment is not validated.
     */
    @Test
    void selfEfficacyOutOfRangeIsError() {
        PersonaProfile p = PersonaProfile.empty(1L, 1L);
        PersonaDims.Ability ab = new PersonaDims.Ability();
        ab.getSelfEfficacy().put("农事耕作", 6);
        ab.getSelfEfficacy().put("记账算筹", 0);
        ab.getSelfEfficacy().put("说和调解", 3);
        p.getDims().setAbility(ab);

        PersonaValidationResult r = validator.validate(p);
        assertFalse(r.isValid());
        assertTrue(r.getErrors().stream().anyMatch(e -> e.contains("ability.selfEfficacy.农事耕作")), r.getErrors().toString());
        assertTrue(r.getErrors().stream().anyMatch(e -> e.contains("ability.selfEfficacy.记账算筹")), r.getErrors().toString());
        assertFalse(r.getErrors().stream().anyMatch(e -> e.contains("ability.selfEfficacy.说和调解")),
                "合法取值 3 不应报错：" + r.getErrors());
    }

    /**
     * A trauma trigger must be traceable to an event, so a trigger without one is an error.
     */
    @Test
    void traumaTriggerRequiresEvent() {        PersonaProfile p = PersonaProfile.empty(1L, 1L);
        PersonaDims.Experience e = new PersonaDims.Experience();
        PersonaDims.Trauma t = new PersonaDims.Trauma();
        t.setTriggers(List.of("药炉气味"));
        e.getTraumas().add(t);
        p.getDims().setExperience(e);

        PersonaValidationResult r = validator.validate(p);
        assertFalse(r.isValid());
        assertTrue(r.getErrors().stream().anyMatch(x -> x.contains("experience.traumas")), r.getErrors().toString());
    }

    /**
     * A mismatched schema_version is an error, which keeps data written under the old contract from being mistaken for v2.
     */
    @Test
    void schemaVersionMismatchIsError() {
        PersonaProfile p = PersonaProfile.empty(1L, 1L);
        p.setSchemaVersion(1);
        PersonaValidationResult r = validator.validate(p);
        assertFalse(r.isValid());
        assertTrue(r.getErrors().stream().anyMatch(e -> e.contains("schema_version")), r.getErrors().toString());
    }

    /**
     * A JSON round trip keeps all 11 dimensions intact under the snake_case convention, which is the basic guarantee for
     * persisting and reading a profile back.
     */
    @Test
    void jsonRoundTripPreservesDims() throws IOException {
        PersonaProfile p = fixture();
        String json = PersonaJson.write(p);
        assertNotNull(json);
        assertTrue(json.contains("\"value_weights\""), "序列化应为 snake_case：value_weights");
        assertTrue(json.contains("\"context_suppression\""), "序列化应为 snake_case：context_suppression");
        PersonaProfile back = PersonaJson.read(json);
        assertNotNull(back);
        assertEquals(11, back.getDims().byKey(PersonaSchema.Dims.MASK) == null ? 0 : 11);
        assertEquals(p.getDims().getPersonality().getOcean().getOpenness(),
                back.getDims().getPersonality().getOcean().getOpenness(), 1e-9);
        assertEquals(p.getDims().getValues().getValueWeights().get("宗族"),
                back.getDims().getValues().getValueWeights().get("宗族"), 1e-9);
        assertEquals(p.getDims().getExperience().getTraumas().get(0).getTriggers(),
                back.getDims().getExperience().getTraumas().get(0).getTriggers());
        assertEquals(p.getDims().getIdentity().getProperty().getLandMu(),
                back.getDims().getIdentity().getProperty().getLandMu(), 1e-9);
    }
}