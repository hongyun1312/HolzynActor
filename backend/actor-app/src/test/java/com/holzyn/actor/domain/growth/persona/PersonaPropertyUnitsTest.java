/*
 * Copyright (c) 2026 HONGYUN
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package com.holzyn.actor.domain.growth.persona;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pins the era-neutral shape of the property block.
 *
 * The block used to carry its units in the key names (land_mu, grain_shi, money_guan), so every world
 * was forced to describe wealth in mu, shi and guan - a modern town included. The numbers and their
 * units are now separate fields, which keeps one schema usable by every age.
 *
 * The load-bearing risk is the round trip: the profile POJO ignores unknown keys, so a field that is
 * not declared on it is silently dropped on the next write. These cases fail if that happens again.
 */
class PersonaPropertyUnitsTest {

    private static final String MODERN = """
            {"schema_version":2,"dims":{"identity":{"aliases":[],"identity_title":"head nurse",\
            "social_class":"salaried","livelihood":"runs the community clinic's day shift",\
            "property":{"house":"an eighty-square-metre flat above the clinic","land":0,"land_unit":"sqm",\
            "stores":15,"stores_unit":"kg","cash":4200,"cash_unit":"yuan",\
            "heirlooms":["her mother's stethoscope"],"notes":"a mortgage with eleven years left"},\
            "reputation":{"local":0.7},"status_tags":["clinic staff"]}}}
            """;

    @Test
    @DisplayName("带单位的新字段能读进档案，写出时键名保持 snake_case")
    void unitFieldsSurviveRoundTrip() {
        PersonaProfile p = PersonaJson.read(MODERN);
        PersonaDims.Property prop = p.getDims().getIdentity().getProperty();
        assertNotNull(prop);
        assertEquals(4200.0, prop.getCash(), 1e-9);
        assertEquals("yuan", prop.getCashUnit());
        assertEquals("kg", prop.getStoresUnit());
        assertEquals("sqm", prop.getLandUnit(), "现代世界的田产单位不该被写成亩");

        String written = PersonaJson.write(p);
        assertTrue(written.contains("\"cash_unit\""), "写出必须保留 cash_unit：" + written);
        assertTrue(written.contains("\"stores_unit\""));
        assertTrue(written.contains("\"land_unit\""));
        assertFalse(written.contains("money_guan"), "新档案不该再写旧档字段");
    }

    @Test
    @DisplayName("旧档三字段仍可读回，不因新字段出现而丢数据")
    void legacyFieldsStillRead() {
        String legacy = """
                {"schema_version":2,"dims":{"identity":{"property":{"house":"three rooms",\
                "land_mu":12,"grain_shi":8,"money_guan":30,"heirlooms":[],"notes":""}}}}
                """;
        PersonaDims.Property prop = PersonaJson.read(legacy).getDims().getIdentity().getProperty();
        assertEquals(12.0, prop.getLandMu(), 1e-9);
        assertEquals(8.0, prop.getGrainShi(), 1e-9);
        assertEquals(30.0, prop.getMoneyGuan(), 1e-9);
    }

    @Test
    @DisplayName("校验器接受带单位的新字段，负数仍被拒")
    void validatorAcceptsUnitsAndRejectsNegativeAmounts() {
        PersonaSchemaValidator validator = new PersonaSchemaValidator();
        PersonaValidationResult ok = validator.validate(PersonaJson.read(MODERN));
        assertTrue(ok.getErrors().isEmpty(), "现代世界档案不该报错：" + ok.getErrors());

        PersonaProfile broken = PersonaJson.read(MODERN);
        broken.getDims().getIdentity().getProperty().setCash(-1.0);
        PersonaValidationResult bad = validator.validate(broken);
        assertTrue(bad.getErrors().stream().anyMatch(e -> e.contains("cash")),
                "负数现金必须被拒：" + bad.getErrors());
    }

    @Test
    @DisplayName("现代世界的旧单位被换算：亩→平方米、石→千克，现金只换单位词")
    void modernEraConvertsPremodernUnits() {
        PersonaDims.Property prop = new PersonaDims.Property();
        prop.setLand(1.0);
        prop.setLandUnit("亩");
        prop.setStores(2.0);
        prop.setStoresUnit("石");
        prop.setCash(30.0);
        prop.setCashUnit("贯");

        PersonaUnits.normalise(prop, "modern");

        assertEquals(666.7, prop.getLand(), 0.05, "一亩应换算为 666.67 平方米");
        assertEquals("sqm", prop.getLandUnit());
        assertEquals(120.0, prop.getStores(), 1e-9, "两石应换算为 120 千克");
        assertEquals("kg", prop.getStoresUnit());
        assertEquals("元", prop.getCashUnit());
        assertEquals(30.0, prop.getCash(), 1e-9, "货币不做汇率换算，只换单位词");
    }

    @Test
    @DisplayName("前现代世界保留自己的单位，不被归一化")
    void premodernEraKeepsItsUnits() {
        PersonaDims.Property prop = new PersonaDims.Property();
        prop.setLand(3.0);
        prop.setLandUnit("亩");
        prop.setStores(4.0);
        prop.setStoresUnit("石");
        prop.setCash(12.0);
        prop.setCashUnit("贯");

        PersonaUnits.normalise(prop, "premodern");

        assertEquals(3.0, prop.getLand(), 1e-9);
        assertEquals("亩", prop.getLandUnit());
        assertEquals("石", prop.getStoresUnit());
        assertEquals("贯", prop.getCashUnit());
    }

    @Test
    @DisplayName("已经是公制的字段原样保留")
    void metricUnitsAreNotTouched() {
        PersonaDims.Property prop = new PersonaDims.Property();
        prop.setLand(120.0);
        prop.setLandUnit("sqm");
        prop.setStores(15.0);
        prop.setStoresUnit("kg");
        prop.setCash(4200.0);
        prop.setCashUnit("yuan");

        PersonaUnits.normalise(prop, "modern");

        assertEquals(120.0, prop.getLand(), 1e-9);
        assertEquals("sqm", prop.getLandUnit());
        assertEquals(15.0, prop.getStores(), 1e-9);
        assertEquals("yuan", prop.getCashUnit());
    }

    @Test
    @DisplayName("旧档三字段在归一化时被折算进带单位字段并清空")
    void legacyFieldsAreFoldedWhenNormalising() {
        PersonaDims.Property prop = new PersonaDims.Property();
        prop.setLandMu(12.0);
        prop.setGrainShi(8.0);
        prop.setMoneyGuan(30.0);

        PersonaUnits.normalise(prop, "modern");

        assertEquals(8000.0, prop.getLand(), 0.5);
        assertEquals("sqm", prop.getLandUnit());
        assertEquals(480.0, prop.getStores(), 1e-9);
        assertEquals("kg", prop.getStoresUnit());
        assertEquals("元", prop.getCashUnit());
        assertEquals(null, prop.getLandMu(), "旧字段折算后必须清空，否则下次写入又回到亩");
    }
}
