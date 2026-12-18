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

import com.holzyn.actor.shared.util.WorldProfile;

/**
 * Era-aware cleanup of the property block.
 *
 * A model that has just written a farmstead for one character tends to reuse its unit words for the
 * next one, so a town with mains power still ended up measuring land in mu. The prompt already asks
 * for era-correct units and the model usually complies; this is the deterministic backstop for the
 * replies that do not.
 *
 * Physical units are converted. Currency is only renamed, because no defensible exchange rate exists
 * between a pre-industrial tael and a modern yuan, and a wrong factor would exaggerate wealth far more
 * than a relabelled amount does.
 */
public final class PersonaUnits {

    /** One mu is 666.67 square metres. */
    private static final double SQM_PER_MU = 666.6667;

    /** One acre is 4,046.86 square metres. */
    private static final double SQM_PER_ACRE = 4046.86;

    /** One shi of grain is roughly 60 kilograms. */
    private static final double KG_PER_SHI = 60;

    /** One dou is one tenth of a shi. */
    private static final double KG_PER_DOU = 6;

    /** One jin is 500 grams. */
    private static final double KG_PER_JIN = 0.5;

    private PersonaUnits() {
    }

    /**
     * Converts pre-industrial units when the world has moved past them; other eras are left alone.
     *
     * @param property the property block, may be null
     * @param eraLevel the world's declared tech level, may be blank
     */
    public static void normalise(PersonaDims.Property property, String eraLevel) {
        if (property == null || !WorldProfile.hasModernUtilities(eraLevel)) {
            return;
        }
        mergeLegacy(property);
        double landFactor = landFactorOf(property.getLandUnit());
        if (landFactor > 0 && property.getLand() != null) {
            property.setLand(round(property.getLand() * landFactor));
            property.setLandUnit("sqm");
        }
        double massFactor = massFactorOf(property.getStoresUnit());
        if (massFactor > 0 && property.getStores() != null) {
            property.setStores(round(property.getStores() * massFactor));
            property.setStoresUnit("kg");
        }
        if (isPremodernCurrency(property.getCashUnit())) {
            property.setCashUnit(currencyOf(eraLevel));
        }
    }

    /**
     * Folds the three legacy fields into the unit-carrying ones so a profile written by an older build
     * is normalised by the same path instead of staying in mu while its neighbours are metric.
     */
    private static void mergeLegacy(PersonaDims.Property property) {
        if (property.getLand() == null && property.getLandMu() != null) {
            property.setLand(property.getLandMu());
            property.setLandUnit("亩");
        }
        if (property.getStores() == null && property.getGrainShi() != null) {
            property.setStores(property.getGrainShi());
            property.setStoresUnit("石");
        }
        if (property.getCash() == null && property.getMoneyGuan() != null) {
            property.setCash(property.getMoneyGuan());
            property.setCashUnit("贯");
        }
        property.setLandMu(null);
        property.setGrainShi(null);
        property.setMoneyGuan(null);
    }

    /** Square metres per land unit; 0 when the unit is already metric or unknown. */
    private static double landFactorOf(String unit) {
        String u = unit == null ? "" : unit.trim().toLowerCase(java.util.Locale.ROOT);
        return switch (u) {
            case "亩", "mu", "畝", "市亩" -> SQM_PER_MU;
            case "acre", "acres", "英亩" -> SQM_PER_ACRE;
            default -> 0;
        };
    }

    /** Kilograms per grain unit; 0 when the unit is already metric or unknown. */
    private static double massFactorOf(String unit) {
        String u = unit == null ? "" : unit.trim().toLowerCase(java.util.Locale.ROOT);
        return switch (u) {
            case "石", "shi", "担", "dan", "dàn" -> KG_PER_SHI;
            case "斗", "dou", "dǒu" -> KG_PER_DOU;
            case "斤", "jin", "catty", "市斤" -> KG_PER_JIN;
            default -> 0;
        };
    }

    /** Whether a currency label belongs to a pre-industrial economy. */
    private static boolean isPremodernCurrency(String unit) {
        String u = unit == null ? "" : unit.trim().toLowerCase(java.util.Locale.ROOT);
        return switch (u) {
            case "贯", "guan", "两", "两银", "tael", "taels", "文", "文钱", "铜钱", "银元", "银两" -> true;
            default -> false;
        };
    }

    /** The currency label a world of this era would use instead. */
    private static String currencyOf(String eraLevel) {
        String level = eraLevel == null ? "" : eraLevel.trim().toLowerCase(java.util.Locale.ROOT);
        return WorldProfile.LEVEL_FUTURE.equals(level) ? "信用点" : "元";
    }

    /** One decimal is enough for a quantity that is only ever read as prose. */
    private static double round(double v) {
        return Math.round(v * 10.0) / 10.0;
    }
}
