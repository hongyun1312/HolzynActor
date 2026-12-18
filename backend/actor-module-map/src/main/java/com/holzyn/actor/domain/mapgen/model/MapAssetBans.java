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

package com.holzyn.actor.domain.mapgen.model;

import com.holzyn.actor.shared.util.WorldProfile;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The one place that says what a map may not contain, and what a world of a given age may not contain.
 *
 * The same banned words used to be written down twice - once as {@link MapProfile#DEFAULT_FORBIDDEN}
 * for the prompt and once as a private constant inside the asset policy for the gate - so the two
 * could drift and only the gate would notice. The category whitelist had the same problem: six
 * entries in one place and seven in another, and the missing one was silently rejecting every
 * natural feature the model proposed.
 *
 * The split between the two tiers is the part that carries the era fix. Weapons, prisons, gambling
 * and places of worship are a genre judgement and apply in every age. Electricity, telephones, cars,
 * factories and high-rises are facts about an age: banning them unconditionally is exactly how a
 * modern seaside town ended up drawn as a fishing village. Those groups are therefore keyed to the
 * world's {@link WorldProfile} level and only applied when the world does not have them.
 *
 * Module: map (pure policy data)
 */
public final class MapAssetBans {

    /** Group and default-entry name for weapons and armoury trades. */
    public static final String WEAPONS = "武器铺";

    /** Group and default-entry name for places of confinement. */
    public static final String PRISON = "监牢";

    /** Group and default-entry name for gambling houses. */
    public static final String GAMBLING = "赌坊";

    /** Group and default-entry name for places of worship. */
    public static final String WORSHIP = "神殿";

    /** Group name for utility infrastructure that only a modern world has. */
    public static final String MODERN_FACILITIES = "现代设施";

    /** Group name for buildings taller than a world of that age could raise. */
    public static final String SKYLINE = "摩天楼";

    /**
     * Group name for trades and outbuildings that a world with mains power has retired.
     *
     * The mirror image of {@link #MODERN_FACILITIES}: that group protects a pre-modern world from
     * electricity, this one protects a modern one from the forge, the dye house and the threshing
     * floor. Without it the model happily proposes a blacksmith for a cyberpunk alley, because
     * "a workshop" is a category the gate accepts in every age.
     */
    public static final String PREMODERN_TRADES = "旧式作坊";

    /**
     * Group name for assets that only exist where the land meets salt water.
     *
     * Every world used to be generated from the island kit, so an inland city still grew a harbour,
     * a fish shed and a lighthouse - facilities that have no place to stand. The gate learns whether
     * the landform has a coast from the world's own genre and drops this group when it has none.
     */
    public static final String SEA_TRADES = "海港设施";


    /**
     * Bans that hold in every age.
     *
     * Synonymous with {@link #DEFAULT_NAMES} by construction: the prompt asks the model to avoid
     * these, and the gate expands each name through its synonym group. A name missing here would be
     * matchable only literally, which is how three shrines still grew in a world that listed temples.
     */
    public static final Map<String, List<String>> UNIVERSAL = universalBans();

    /** Utility infrastructure gated on {@link WorldProfile#hasIndustry}. */
    public static final Map<String, List<String>> MODERN_UTILITY = utilityBans();

    /** High-rise buildings gated on {@link WorldProfile#hasModernUtilities}. */
    public static final Map<String, List<String>> HIGH_RISE = skylineBans();

    /** Trades and outbuildings gated on {@link WorldProfile#hasModernUtilities}. */
    public static final Map<String, List<String>> PREMODERN = premodernBans();

    /** Sea-dependent assets, dropped for landforms without a coast. */
    public static final Map<String, List<String>> INLAND = inlandBans();

    /** The era-agnostic part of the ban list, and the value of {@link MapProfile#DEFAULT_FORBIDDEN}. */
    public static final List<String> DEFAULT_NAMES = List.of(WEAPONS, PRISON, GAMBLING, WORSHIP);

    /**
     * Asset categories accepted by the asset gate, the prompt and the map profile.
     *
     * Seven entries, including natural features: woods and ponds are placed as assets, and a
     * whitelist that forgot them dropped every one of them without an error.
     */
    public static final List<String> CATEGORIES =
            List.of("民居", "商铺", "工坊", "公共", "生产", "水工", "自然");

    private MapAssetBans() {
    }

    /**
     * Category words the model uses when it answers in English, mapped to the canonical token.
     *
     * The prompt is written in English and asks for a {@code category}; the stored value and the
     * whitelist are Chinese because that is what the built-in library and the renderer use. Without
     * this bridge, an English answer failed the whitelist, every type was discarded, and the whole
     * map fell back to the built-in pre-industrial library - which is exactly how a modern seaside
     * town came out as a fishing village no matter what the world declared.
     */
    private static final Map<String, String> ENGLISH_CATEGORIES = Map.ofEntries(
            Map.entry("dwelling", "民居"), Map.entry("house", "民居"), Map.entry("residential", "民居"),
            Map.entry("shop", "商铺"), Map.entry("commerce", "商铺"), Map.entry("retail", "商铺"),
            Map.entry("workshop", "工坊"), Map.entry("craft", "工坊"),
            Map.entry("public", "公共"), Map.entry("civic", "公共"), Map.entry("community", "公共"),
            Map.entry("production", "生产"), Map.entry("industry", "生产"), Map.entry("agriculture", "生产"),
            Map.entry("waterworks", "水工"), Map.entry("water", "水工"), Map.entry("marine", "水工"),
            Map.entry("nature", "自然"), Map.entry("natural", "自然"), Map.entry("green", "自然"));

    /**
     * Canonicalises an asset category token.
     *
     * Accepts the canonical Chinese token, an English label from the prompt, or a close synonym.
     * Returns an empty string for anything unrecognised, so the caller can reject it and log it
     * instead of silently defaulting to housing.
     */
    public static String canonicalCategory(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String trimmed = raw.trim();
        for (String canonical : CATEGORIES) {
            if (canonical.equals(trimmed)) {
                return canonical;
            }
        }
        return ENGLISH_CATEGORIES.getOrDefault(trimmed.toLowerCase(Locale.ROOT), "");
    }

    /**
     * The ban list a world of this era starts from.
     *
     * Universal groups plus whatever the declared age rules out, so a pre-modern world is told not
     * to propose mains power, and a modern world is not told to avoid it.
     */
    public static List<String> defaultsFor(String eraLevel) {
        return defaultsFor(eraLevel, true);
    }

    /**
     * The ban list a world of this era and landform starts from.
     *
     * @param eraLevel declared tech level, may be blank
     * @param coastal  whether the landform has salt water to build on
     */
    public static List<String> defaultsFor(String eraLevel, boolean coastal) {
        List<String> names = new ArrayList<>(DEFAULT_NAMES);
        if (!WorldProfile.hasIndustry(eraLevel)) {
            names.add(MODERN_FACILITIES);
        }
        if (!WorldProfile.hasModernUtilities(eraLevel)) {
            names.add(SKYLINE);
        }
        if (WorldProfile.hasModernUtilities(eraLevel)) {
            names.add(PREMODERN_TRADES);
        }
        if (!coastal) {
            names.add(SEA_TRADES);
        }
        return List.copyOf(names);
    }

    /**
     * Whether a text hits a ban that the declared era does not lift.
     *
     * Matching is case-insensitive over the whole text; the group name itself counts as a hit, so a
     * restriction is never weaker than its own name suggests.
     */
    public static String hit(String text, String eraLevel) {
        return hit(text, eraLevel, true);
    }

    /**
     * Whether a text hits a ban the era, and the landform, do not lift.
     *
     * @param text     name, description and category of the proposed asset
     * @param eraLevel declared tech level, may be blank
     * @param coastal  whether the landform has salt water; false drops the sea-dependent group
     */
    public static String hit(String text, String eraLevel, boolean coastal) {
        if (text == null || text.isBlank()) {
            return null;
        }
        String lower = text.toLowerCase(Locale.ROOT);
        String universal = match(lower, UNIVERSAL);
        if (universal != null) {
            return universal;
        }
        if (!WorldProfile.hasIndustry(eraLevel)) {
            String facility = match(lower, MODERN_UTILITY);
            if (facility != null) {
                return facility;
            }
        }
        if (!coastal) {
            String sea = match(lower, INLAND);
            if (sea != null) {
                return sea;
            }
        }
        if (!WorldProfile.hasModernUtilities(eraLevel)) {
            return match(lower, HIGH_RISE);
        }
        return match(lower, PREMODERN);
    }

    /** Synonym group of a ban name, empty when the name has none. */
    public static List<String> synonymsOf(String banName) {
        if (banName == null) {
            return List.of();
        }
        List<String> direct = UNIVERSAL.get(banName);
        if (direct != null) {
            return direct;
        }
        direct = MODERN_UTILITY.get(banName);
        if (direct != null) {
            return direct;
        }
        direct = PREMODERN.get(banName);
        if (direct != null) {
            return direct;
        }
        direct = INLAND.get(banName);
        if (direct != null) {
            return direct;
        }
        return HIGH_RISE.getOrDefault(banName, List.of());
    }

    /** Matches one ban map against a lower-cased text. */
    private static String match(String lowerText, Map<String, List<String>> groups) {
        for (Map.Entry<String, List<String>> group : groups.entrySet()) {
            String hit = matchGroup(lowerText, group);
            if (hit != null) {
                return hit;
            }
        }
        return null;
    }

    /** Returns the group name, plus the synonym that hit when it was not the group name itself. */
    private static String matchGroup(String lowerText, Map.Entry<String, List<String>> group) {
        if (lowerText.contains(group.getKey().toLowerCase(Locale.ROOT))) {
            return group.getKey();
        }
        for (String synonym : group.getValue()) {
            if (lowerText.contains(synonym.toLowerCase(Locale.ROOT))) {
                return group.getKey() + "/" + synonym;
            }
        }
        return null;
    }

    /** Builds the era-agnostic groups; synonyms stay generic Chinese words with no place names. */
    private static Map<String, List<String>> universalBans() {
        Map<String, List<String>> groups = new LinkedHashMap<>();
        groups.put(WEAPONS, List.of("武器", "兵器", "军械", "刀剑", "弓弩", "火器", "弹药"));
        groups.put(PRISON, List.of("监牢", "牢房", "牢狱", "监狱", "拘留", "刑房", "囚室"));
        groups.put(GAMBLING, List.of("赌坊", "赌场", "博彩", "骰", "牌局", "押注", "彩票"));
        groups.put(WORSHIP, List.of("神殿", "寺庙", "寺院", "庙", "祠", "宫殿", "道观", "教堂", "神社",
                "祭坛", "神龛", "塔庙", "香火"));
        // Insertion order is preserved on purpose: matching returns the first group that hits, and an
        // unordered map would make the logged group name vary between runs.
        return java.util.Collections.unmodifiableMap(groups);
    }

    /** Builds the utility group; these are facts of a mains-powered world. */
    private static Map<String, List<String>> utilityBans() {
        Map<String, List<String>> groups = new LinkedHashMap<>();
        groups.put(MODERN_FACILITIES, List.of("电力", "电灯", "自来", "消防栓", "路灯", "电话", "汽车",
                "火车站", "加油站", "工厂", "水泥", "玻璃幕墙"));
        return java.util.Collections.unmodifiableMap(groups);
    }

    /** Builds the skyline group; these are facts of a world that builds upwards. */
    private static Map<String, List<String>> skylineBans() {
        Map<String, List<String>> groups = new LinkedHashMap<>();
        groups.put(SKYLINE, List.of("摩天", "大厦", "写字楼", "高层公寓", "电梯楼"));
        return java.util.Collections.unmodifiableMap(groups);
    }

    /** Builds the pre-modern trade group; mains power and motors retire these trades. */
    private static Map<String, List<String>> premodernBans() {
        Map<String, List<String>> groups = new LinkedHashMap<>();
        groups.put(PREMODERN_TRADES, List.of("柴房", "灶房", "厢房", "井房", "更房", "晒场", "打谷场",
                "猪圈", "马厩", "牛棚", "磨坊", "油坊", "染坊", "铁匠铺", "打铁", "私塾"));
        return java.util.Collections.unmodifiableMap(groups);
    }

    /**
     * Builds the sea-dependent group; a landlocked landform has nowhere to put these.
     *
     * A plain wharf is deliberately absent: an inland river city still has cargo docks, and banning
     * the word would strip a city that names one in its own premise. Only the salt-water trades go.
     */
    private static Map<String, List<String>> inlandBans() {
        Map<String, List<String>> groups = new LinkedHashMap<>();
        groups.put(SEA_TRADES, List.of("海港", "港口", "渔港", "渔具", "渔船", "晒网", "海带",
                "渔家", "灯塔", "船坞", "盐场", "海边", "滩涂", "海堤", "防波堤", "渔村", "海神"));
        return java.util.Collections.unmodifiableMap(groups);
    }
}
