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

package com.holzyn.actor.shared.util;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Collapses a place description into a single type word.
 *
 * <p>Why it exists: world generation writes {@code key_locations[].terrain} — a landform sentence —
 * straight into {@code actor_world_location.type}. Every consumer that reads by type (map asset
 * semantics, filters, location cards) then sees a sentence instead of a word, and {@code region_desc}
 * degenerates into pasted text.</p>
 *
 * <p>The column holds one word of at most {@value #MAX_LENGTH} characters. The full terrain sentence
 * belongs to the summary and the region description. When nothing can be identified the answer is
 * {@link #FALLBACK}, never the raw sentence: echoing the input back is the same as not normalising.</p>
 *
 * <p>Place name beats terrain: a name states what a place is, terrain only says where it sits. Scoring
 * both in one table made "盐铺街" (a shop street on a riverbank) come out as a river and "河神祠" (a
 * shrine by a river bend) as a river too — a shopping street and a shrine both drawn as water.</p>
 */
public final class LocationTypes {

    /** Longest accepted type word; anything longer is truncated in the UI and carries no meaning. */
    public static final int MAX_LENGTH = 8;

    /** Word used when nothing can be identified. */
    public static final String FALLBACK = "地区";

    /** Word used when nothing can be identified in a Latin-script world. */
    public static final String FALLBACK_EN = "Area";

    /**
     * English keyword to canonical type word.
     *
     * <p>Matched on whole words and never as substrings: "port" inside "support" or "marsh" inside
     * "marshalsea" would otherwise type half the vocabulary of an English world wrong. A world
     * generated in English stores types such as {@code Harbour} or {@code Marsh} instead of the
     * Chinese fallback, because the type is world content and follows the world language.</p>
     *
     * <p>Order is irrelevant here (a word maps to exactly one type), so the list is grouped by what
     * the words name: institutions, trade, defence, water, relief, settlement.</p>
     */
    private static final String[][] EN_KEYWORDS = {
            // worship and institutions
            {"lighthouse", "Lighthouse"}, {"beacon", "Lighthouse"},
            {"temple", "Temple"}, {"shrine", "Temple"}, {"chapel", "Temple"}, {"church", "Temple"},
            {"cathedral", "Temple"}, {"abbey", "Temple"}, {"monastery", "Temple"}, {"priory", "Temple"},
            {"school", "School"}, {"academy", "School"}, {"college", "School"}, {"university", "School"},
            {"library", "School"}, {"scriptorium", "School"},
            {"infirmary", "Infirmary"}, {"hospital", "Infirmary"}, {"clinic", "Infirmary"},
            {"prison", "Prison"}, {"gaol", "Prison"}, {"jail", "Prison"}, {"dungeon", "Prison"},
            {"graveyard", "Graveyard"}, {"cemetery", "Graveyard"}, {"crypt", "Graveyard"},
            {"tomb", "Graveyard"}, {"barrow", "Graveyard"},
            // trade and craft
            {"market", "Market"}, {"bazaar", "Market"}, {"marketplace", "Market"},
            {"inn", "Inn"}, {"tavern", "Inn"}, {"alehouse", "Inn"}, {"hostel", "Inn"},
            {"shop", "Shop"}, {"store", "Shop"}, {"stall", "Shop"}, {"apothecary", "Shop"},
            {"workshop", "Workshop"}, {"mill", "Workshop"}, {"kiln", "Workshop"}, {"forge", "Workshop"},
            {"smithy", "Workshop"}, {"tannery", "Workshop"}, {"brewery", "Workshop"},
            {"warehouse", "Warehouse"}, {"granary", "Warehouse"}, {"storehouse", "Warehouse"},
            {"depot", "Warehouse"}, {"saltworks", "Saltworks"}, {"saltern", "Saltworks"},
            {"mine", "Mine"}, {"quarry", "Mine"}, {"pithead", "Mine"},
            // defence and civic
            {"tower", "Tower"}, {"belfry", "Tower"}, {"spire", "Tower"},
            {"castle", "Fortress"}, {"keep", "Fortress"}, {"fortress", "Fortress"},
            {"citadel", "Fortress"}, {"fort", "Fortress"}, {"bastion", "Fortress"},
            {"palisade", "Fortress"}, {"wall", "Wall"}, {"rampart", "Wall"},
            {"gate", "Gate"}, {"gateway", "Gate"},
            {"bridge", "Bridge"}, {"ford", "Ford"}, {"crossing", "Crossing"},
            {"plaza", "Plaza"}, {"square", "Plaza"}, {"courtyard", "Courtyard"},
            {"quarter", "Quarter"}, {"ward", "Quarter"}, {"district", "Quarter"},
            {"borough", "Quarter"}, {"neighbourhood", "Quarter"}, {"neighborhood", "Quarter"},
            {"camp", "Camp"}, {"encampment", "Camp"}, {"caravan", "Camp"},
            {"manor", "Manor"}, {"estate", "Manor"}, {"villa", "Manor"}, {"palace", "Palace"},
            {"ruin", "Ruins"}, {"ruins", "Ruins"}, {"remains", "Ruins"}, {"wreck", "Ruins"},
            {"road", "Road"}, {"highway", "Road"}, {"lane", "Lane"}, {"track", "Road"},
            {"path", "Path"}, {"walk", "Path"}, {"corridor", "Path"}, {"alley", "Lane"},
            {"street", "Street"}, {"stairs", "Stairs"}, {"stair", "Stairs"},
            // water and land
            {"harbour", "Harbour"}, {"harbor", "Harbour"}, {"wharf", "Harbour"}, {"dock", "Harbour"},
            {"quay", "Harbour"}, {"pier", "Harbour"}, {"port", "Harbour"}, {"landing", "Harbour"},
            {"marsh", "Marsh"}, {"swamp", "Marsh"}, {"bog", "Marsh"}, {"fen", "Marsh"},
            {"mire", "Marsh"}, {"mudflat", "Marsh"}, {"mudflats", "Marsh"}, {"wetland", "Marsh"},
            {"river", "River"}, {"stream", "River"}, {"brook", "River"}, {"creek", "River"},
            {"tributary", "River"}, {"estuary", "Estuary"},
            {"channel", "Channel"}, {"canal", "Channel"}, {"ditch", "Channel"}, {"dyke", "Channel"},
            {"aqueduct", "Channel"}, {"slack", "Channel"},
            {"lake", "Lake"}, {"mere", "Lake"}, {"pond", "Lake"}, {"pool", "Lake"}, {"tarn", "Lake"},
            {"sea", "Sea"}, {"ocean", "Sea"}, {"strait", "Sea"}, {"sound", "Sea"},
            {"bay", "Bay"}, {"cove", "Bay"}, {"inlet", "Bay"}, {"gulf", "Bay"},
            {"island", "Island"}, {"isle", "Island"}, {"atoll", "Island"},
            {"reef", "Reef"}, {"shoal", "Reef"}, {"sandbank", "Reef"},
            {"coast", "Coast"}, {"shore", "Coast"}, {"beach", "Coast"}, {"strand", "Coast"},
            {"headland", "Coast"}, {"promontory", "Coast"}, {"cape", "Coast"},
            {"mountain", "Mountain"}, {"mount", "Mountain"}, {"peak", "Mountain"}, {"ridge", "Mountain"},
            {"crag", "Mountain"}, {"summit", "Mountain"},
            {"hill", "Hill"}, {"knoll", "Hill"}, {"mound", "Hill"},
            {"valley", "Valley"}, {"vale", "Valley"}, {"dale", "Valley"}, {"glen", "Valley"},
            {"gorge", "Valley"}, {"ravine", "Valley"}, {"canyon", "Valley"},
            {"cliff", "Cliff"}, {"escarpment", "Cliff"}, {"bluff", "Cliff"},
            {"plateau", "Plateau"}, {"mesa", "Plateau"}, {"tableland", "Plateau"},
            {"plain", "Plain"}, {"lowland", "Plain"}, {"steppe", "Plain"}, {"prairie", "Plain"},
            {"desert", "Desert"}, {"dune", "Desert"}, {"dunes", "Desert"},
            {"forest", "Forest"}, {"wood", "Forest"}, {"woodland", "Forest"}, {"thicket", "Forest"},
            {"jungle", "Forest"}, {"grove", "Grove"}, {"orchard", "Orchard"}, {"vineyard", "Orchard"},
            {"cave", "Cave"}, {"cavern", "Cave"}, {"grotto", "Cave"}, {"tunnel", "Cave"},
            {"farm", "Farm"}, {"croft", "Farm"}, {"homestead", "Farm"}, {"steading", "Farm"},
            {"pasture", "Pasture"}, {"meadow", "Pasture"}, {"grazing", "Pasture"},
            {"field", "Field"}, {"paddy", "Field"}, {"acre", "Field"},
            {"garden", "Garden"},
            // settlement
            {"city", "City"}, {"capital", "City"},
            {"town", "Town"}, {"village", "Village"}, {"hamlet", "Village"},
            {"settlement", "Village"}, {"outpost", "Outpost"},
    };

    /** Generic words a model emits when it has no category; they never become a stored type. */
    private static final Set<String> EN_GENERIC = Set.of(
            "area", "place", "location", "region", "site", "somewhere", "unknown", "none",
            "terrain", "feature", "other", "misc", "n a");

    /** Words that only appear in English type candidates when the text is a description, not a type. */
    private static final Set<String> EN_STOPWORDS = Set.of(
            "a", "an", "the", "of", "and", "or", "in", "on", "at", "by", "to", "with", "above",
            "below", "near", "from", "into", "over", "under", "between");

    /** Words that carry no information: models emit them when unsure, so they count as unknown. */
    private static final Set<String> GENERIC = Set.of(
            FALLBACK, "地点", "场所", "区域", "地方", "地点类型", "未知");

    /** Sentence punctuation: any of these means the input is a description, not a type word. */
    private static final String SENTENCE_MARKS = "，。；、,.;!?！？";

    /**
     * Particles that only appear in attributive phrases, never inside a type noun.
     *
     * <p>Without this, the suffix rule below would accept "沿河的码头" — the tail is a real type word
     * but the whole string is a description. Kept deliberately tiny: every extra marker risks
     * rejecting a legitimate place type.</p>
     */
    private static final String[] PHRASE_MARKERS = {"的", "不足", "左右", "约莫"};

    /**
     * Built facilities found in the name, matched before any landform word.
     *
     * <p>Map semantics used to see only landforms, so "地铁站" passed as the "河流" the model guessed
     * from its surroundings and "小学" landed as "地区". These are the things a settlement is actually
     * made of, so they are resolved before anything else.</p>
     */
    private static final String[][] FACILITY_KEYWORDS = {
            {"地铁站", "车站"}, {"车站", "车站"}, {"火车站", "车站"}, {"客运站", "车站"},
            {"公交站", "车站"}, {"码头", "码头"}, {"港口", "港口"},
            {"小学", "学府"}, {"中学", "学府"}, {"高中", "学府"}, {"大学", "学府"},
            {"学校", "学府"}, {"学堂", "学府"}, {"学院", "学府"}, {"书院", "学府"},
            {"医院", "医馆"}, {"诊所", "医馆"}, {"卫生所", "医馆"}, {"卫生院", "医馆"},
            {"图书馆", "场馆"}, {"博物馆", "场馆"}, {"展览馆", "场馆"}, {"体育馆", "场馆"},
            {"剧院", "场馆"}, {"影院", "场馆"}, {"纪念馆", "场馆"}, {"文化馆", "场馆"},
            {"广场", "广场"}, {"公园", "园林"},
            {"市场", "集市"}, {"集市", "集市"}, {"菜场", "集市"}, {"商场", "集市"}, {"超市", "集市"},
            {"衙门", "衙署"}, {"政府", "衙署"}, {"公所", "衙署"}, {"派出所", "衙署"},
            {"工厂", "工场"}, {"厂房", "工场"}, {"车间", "工场"},
            {"公寓", "楼宇"}, {"大厦", "楼宇"}, {"写字楼", "楼宇"}, {"小区", "楼宇"},
            {"弄堂", "巷弄"}, {"里弄", "巷弄"}, {"胡同", "巷弄"},
            {"桥", "桥梁"},
    };

    /**
     * Keyword to type, matched in order against both name and description (first hit wins).
     *
     * <p>Order matters: longer words first, otherwise "中央山脉" is caught by "山" and becomes "山地".</p>
     */
    private static final String[][] KEYWORDS = {
            {"港", "港口"}, {"码头", "码头"},
            {"盐田", "盐田"}, {"盐池", "盐田"}, {"盐场", "盐田"},
            {"粮仓", "粮仓"}, {"平原", "平原"}, {"稻田", "平原"}, {"农田", "平原"},
            {"山脉", "山脉"}, {"山脊", "山脉"}, {"火山", "山脉"}, {"山地", "山地"},
            {"村", "村落"}, {"寨", "村落"}, {"屯", "村落"},
            {"王都", "城市"}, {"城镇", "城镇"}, {"城", "城市"},
            {"湖", "湖泊"}, {"河", "河流"}, {"溪", "河流"}, {"江", "河流"},
            {"森林", "林地"}, {"林", "林地"},
            {"矿", "矿点"}, {"塔", "地标"}, {"庙", "地标"}, {"寺", "地标"}, {"祠", "地标"},
            {"关隘", "关隘"}, {"岛", "岛屿"}, {"海湾", "海湾"}, {"海", "海湾"},
            {"集市", "集市"}, {"市场", "集市"}, {"学院", "学府"}, {"学府", "学府"},
            {"遗迹", "遗迹"}, {"废墟", "遗迹"}, {"湿地", "湿地"},
    };

    /**
     * Name-first keywords: judged from the place name before the terrain description.
     *
     * <p>A name declares what a place is; terrain only says where it sits. Running both through one
     * table made "盐铺街" resolve to a river because its terrain mentioned "河滩", and "河神祠" to a
     * river because of "河湾" — five of six locations in one township came out wrong.</p>
     *
     * <p>The table below adds the man-made vocabulary the original one lacked (street, shop, workshop,
     * yard, granary, canal, ford). Order runs from most specific to least: shrines, streets, workshops,
     * granaries, wells, fords, markets, settlements, then natural features.</p>
     */
    private static final String[][] NAME_KEYWORDS = {
            {"祠", "地标"}, {"庙", "地标"}, {"寺", "地标"}, {"塔", "地标"}, {"碑", "地标"},
            {"牌坊", "地标"},
            {"街", "街市"}, {"巷", "街市"},
            {"作坊", "作坊"}, {"磨坊", "作坊"}, {"磨房", "作坊"}, {"坊", "作坊"}, {"窑", "作坊"},
            {"铺", "店铺"}, {"店", "店铺"},
            {"院", "院落"}, {"宅", "院落"},
            {"粮仓", "粮仓"}, {"谷仓", "粮仓"}, {"仓", "粮仓"},
            {"渠", "水渠"}, {"闸", "水渠"}, {"井", "水井"},
            {"码头", "码头"}, {"渡", "渡口"}, {"港", "港口"},
            {"集市", "集市"}, {"市集", "集市"}, {"集", "集市"}, {"市", "集市"},
            {"王都", "城市"}, {"城", "城市"}, {"镇", "城镇"}, {"村", "村落"}, {"寨", "村落"}, {"屯", "村落"},
            {"盐田", "盐田"}, {"盐场", "盐田"}, {"盐池", "盐田"},
            {"山脉", "山脉"}, {"山脊", "山脉"}, {"火山", "山脉"}, {"山", "山地"}, {"岭", "山地"},
            {"峰", "山地"},
            {"湖", "湖泊"}, {"河", "河流"}, {"溪", "河流"}, {"江", "河流"},
            {"林", "林地"}, {"湾", "海湾"}, {"海", "海湾"}, {"岛", "岛屿"},
            {"遗迹", "遗迹"}, {"废墟", "遗迹"}, {"湿地", "湿地"}, {"关隘", "关隘"},
    };

    /**
     * Extra type nouns accepted verbatim, beyond the values of the three tables above.
     *
     * <p>Why an allow-list at all: any short word used to pass through untouched, so descriptions such
     * as "弄堂宽不足两米", "碎石路面", "向北抬升的陡坡" and "商业场所" were stored as types in six of
     * six sampled worlds. A type column that accepts prose has no type. Everything here is a category
     * noun a model may legitimately answer with, grouped by what it names.</p>
     */
    private static final String[] EXTRA_TYPE_WORDS = {
            // settlements, streets, trade
            "渔村", "渔港", "街区", "巷弄", "里弄", "胡同", "弄堂", "居民区", "住宅区",
            "商业区", "工业区", "厂区", "矿区", "农庄", "庄园", "营地", "客栈", "茶馆", "酒馆",
            "酒楼", "饭馆", "药铺", "钱庄", "银号", "当铺", "商行", "铺面", "货栈", "仓栈",
            "仓库", "工坊", "磨坊", "窑场", "盐场", "晒场", "校场", "驿站", "驿馆", "会馆",
            "戏楼", "剧院", "剧场", "广场", "公园", "园林", "花园",
            // institutions, worship, defence
            "祠堂", "寺庙", "教堂", "神社", "道观", "神龛", "圣地", "私塾", "学堂", "书院",
            "药局", "善堂", "墓园", "陵园", "军营", "要塞", "关卡", "城墙", "城门", "瞭望塔",
            "灯塔", "烽燧", "塔楼", "石阵",
            // water, land, relief
            "海岸", "港湾", "船坞", "渡口", "桥梁", "水渠", "水井", "闸口", "池塘", "水库",
            "溪流", "峡谷", "丘陵", "草原", "荒地", "洞穴", "温泉", "滩涂", "农田", "稻田",
            "果园", "牧场", "茶园", "菜地", "河道", "河口", "三角洲", "半岛", "群岛", "礁石",
            "沙丘", "戈壁", "冰川", "沼泽", "山坡", "崖壁",
            "盆地", "高原", "台地", "坡地", "河谷", "山口", "溪谷", "沙漠", "绿洲", "荒原", "洼地",
            // modern and speculative
            "地铁站", "机场", "太空港", "轨道站", "研究所", "实验室", "数据中心", "高架桥",
            "空间站", "星港", "机库", "舰桥", "培养舱", "终端站", "据点", "避难所", "哨卡",
            // fantasy and xianxia
            "洞府", "山门", "丹房", "药园", "灵田", "秘境", "宗门", "殿堂", "洞窟", "瀑布", "深潭",
            "遗迹", "废墟", "地标", "村落", "城镇", "城市", "集市", "港口", "码头", "车站",
            "学府", "医馆", "场馆", "衙署", "工场", "楼宇", "盐田", "粮仓", "平原", "山脉",
            "山地", "湖泊", "河流", "林地", "矿点", "关隘", "岛屿", "海湾", "湿地", "坊市",
    };

    /** Every accepted type word: table values, the extra nouns, and both together. */
    private static final Set<String> TYPE_WORDS = buildTypeWords();

    /**
     * Category nouns that decide the type when they end a place name.
     *
     * <p>Deliberately short and separate from {@link #TYPE_WORDS}: these are the categories the keyword
     * tables cannot reach, so a name ending in one of them would otherwise be typed by a single
     * character of the name ("小山门" as a mountain) or by a stray word in its description
     * ("云雾洞府" as a bay, because the description mentioned 云海). Shop and relief nouns stay out:
     * "陈家药铺" is a shop and "西边那块坡地" is still unidentified, which is what the tables already say.</p>
     */
    private static final String[] NAME_TAIL_WORDS = {
            "洞府", "洞窟", "山门", "宗门", "丹房", "药园", "灵田", "秘境", "殿堂", "坊市",
            "据点", "避难所", "哨卡", "营地", "驿站", "会馆",
            "空间站", "星港", "机库", "舰桥", "培养舱", "终端站",
    };

    private LocationTypes() {
    }

    /**
     * Collects the accepted vocabulary: every value of the three tables plus the extra nouns.
     *
     * @return immutable set of type words
     */
    private static Set<String> buildTypeWords() {
        Set<String> out = new LinkedHashSet<>();
        for (String[][] table : new String[][][]{FACILITY_KEYWORDS, KEYWORDS, NAME_KEYWORDS}) {
            for (String[] pair : table) {
                out.add(pair[1]);
            }
        }
        for (String word : EXTRA_TYPE_WORDS) {
            out.add(word);
        }
        return Set.copyOf(out);
    }

    /**
     * Normalises a place type: the name first, then the terrain description.
     *
     * @param name place name, may be null; takes priority ("半月港" gives 港口, "河神祠" gives 地标)
     *
     * @param rawType raw type text, may be null; either a short type word or a full terrain sentence
     *
     * @return a type word of at most {@link #MAX_LENGTH} characters, never null or blank
     */
    public static String normalize(String name, String rawType) {
        // The type word has to be written in the script of the place it names, so a world authored
        // in English never stores "地区" beside "The Drowned Tower". Chinese text keeps the tuned
        // rules below untouched; only text with no CJK characters takes the Latin path.
        if (!hasCjk(name) && !hasCjk(rawType) && (hasLatin(name) || hasLatin(rawType))) {
            return normalizeLatin(name, rawType);
        }
        String raw = rawType == null ? "" : rawType.trim();
        // A built facility named in the place itself beats a landform word the model guessed from
        // the surroundings: a metro station beside a river is still a station, not a river.
        String fromFacility = firstHit(name, FACILITY_KEYWORDS);
        if (fromFacility != null) {
            return fromFacility;
        }
        if (acceptsAsType(raw)) {
            return raw;
        }
        // A name ending in a known type noun states its own category ("云雾洞府", "小山门"), and that
        // beats the single-character landform keywords: without this rule "云海" in a description typed
        // a mountain cave as a bay, and "山门" as a mountain.
        String fromSuffix = typeNounAtEnd(name);
        if (fromSuffix != null) {
            return fromSuffix;
        }
        // The name says what the place is, so it is judged before the terrain description.
        String fromName = firstHit(name, NAME_KEYWORDS);
        if (fromName != null) {
            return fromName;
        }
        // The name gave no clue, so the terrain description backs it up. Facilities are multi-character
        // and precise, so they are matched before the short landform words ("一座废弃的码头" is a wharf).
        String fromRawFacility = firstHit(raw, FACILITY_KEYWORDS);
        if (fromRawFacility != null) {
            return fromRawFacility;
        }
        String fromRaw = firstHit(raw, KEYWORDS);
        if (fromRaw != null) {
            return fromRaw;
        }
        // A short first clause is still worth taking, but only if it reads as a type word.
        if (!raw.isEmpty()) {
            String first = stripSentenceMarks(raw.split("[，,；;、。.]")[0]);
            if (acceptsAsType(first)) {
                return first;
            }
        }
        return FALLBACK;
    }

    /**
     * Whether a raw value can stand as a type word: short, free of punctuation, and either a known
     * type noun or a compound ending with one.
     *
     * <p>This is the gate that keeps descriptions out of the type column. It replaced "any word of at
     * most eight characters", which let "弄堂宽不足两米" through as a type.</p>
     *
     * @param text candidate text, may be null
     *
     * @return true when the text names a category rather than describing a place
     */
    public static boolean acceptsAsType(String text) {
        String t = text == null ? "" : text.trim();
        if (!isTypeWord(t) || GENERIC.contains(t)) {
            return false;
        }
        if (containsAny(t, PHRASE_MARKERS)) {
            return false;
        }
        if (TYPE_WORDS.contains(t)) {
            return true;
        }
        // A compound whose tail is a known type noun still names a category ("东码头", "老街市").
        for (String word : TYPE_WORDS) {
            if (word.length() >= 2 && t.length() > word.length() && t.endsWith(word)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Whether the text has the shape of a type word: short and free of sentence punctuation.
     *
     * <p>Shape only — it does not consult the vocabulary. Use {@link #acceptsAsType} to decide whether
     * a value may be stored as a type.</p>
     *
     * @param type candidate text
     *
     * @return true when the text could be a type word
     */
    public static boolean isTypeWord(String type) {
        if (type == null) {
            return false;
        }
        String t = type.trim();
        return !t.isEmpty() && t.length() <= MAX_LENGTH && !containsSentenceMark(t);
    }

    /**
     * The type noun a place name ends with, if any (longest match wins).
     *
     * <p>Chinese place names put the head noun last, so the tail is the category: "粮仓前街" is a
     * street, not a granary. Only the tail counts for that reason — a type noun found anywhere else in
     * a name is usually a modifier.</p>
     *
     * @param name place name, may be null
     *
     * @return the trailing type noun, or null when the name does not end in one
     */
    private static String typeNounAtEnd(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        String trimmed = name.trim();
        String best = null;
        for (String word : NAME_TAIL_WORDS) {
            if (trimmed.endsWith(word) && (best == null || word.length() > best.length())) {
                best = word;
            }
        }
        return best;
    }

    /**
     * First hit in a keyword table (blank text or no hit gives null).
     *
     * @param text text to judge, may be null
     *
     * @param table keyword table
     *
     * @return the matching type word, or null
     */
    private static String firstHit(String text, String[][] table) {
        if (text == null || text.isBlank()) {
            return null;
        }
        for (String[] pair : table) {
            if (text.contains(pair[0])) {
                return pair[1];
            }
        }
        return null;
    }

    private static boolean containsAny(String text, String[] marks) {
        for (String mark : marks) {
            if (text.contains(mark)) {
                return true;
            }
        }
        return false;
    }

    private static boolean containsSentenceMark(String text) {
        for (int i = 0; i < SENTENCE_MARKS.length(); i++) {
            if (text.indexOf(SENTENCE_MARKS.charAt(i)) >= 0) {
                return true;
            }
        }
        return false;
    }

    private static String stripSentenceMarks(String text) {
        String t = text == null ? "" : text.trim();
        while (!t.isEmpty() && SENTENCE_MARKS.indexOf(t.charAt(t.length() - 1)) >= 0) {
            t = t.substring(0, t.length() - 1).trim();
        }
        return t;
    }

    // ==================== Latin-script path ====================

    /** Latin word boundary: letters only, so digits and punctuation split tokens. */
    private static final Pattern LATIN_WORD = Pattern.compile("[a-z]+");

    /** Keyword to type lookup built from {@link #EN_KEYWORDS}; a word maps to exactly one type. */
    private static final Map<String, String> EN_BY_WORD = buildEnglishIndex();

    /**
     * Normalises a Latin-script place: the name first, then the terrain description, then the raw
     * value itself when it already reads as a category word.
     *
     * <p>Simpler than the Chinese rules on purpose: English has no tail-noun convention to exploit,
     * and its place names are descriptive rather than compound, so whole-word keyword matching
     * already covers what the Chinese tables recover by character position and suffix.</p>
     *
     * @param name place name, may be null
     *
     * @param rawType terrain description or a type word, may be null
     *
     * @return English type word, never null or blank
     */
    private static String normalizeLatin(String name, String rawType) {
        String fromName = firstEnglishHit(name);
        if (fromName != null) {
            return fromName;
        }
        String fromRaw = firstEnglishHit(rawType);
        if (fromRaw != null) {
            return fromRaw;
        }
        String candidate = stripSentenceMarks(firstClause(rawType));
        if (isLatinTypeWord(candidate)) {
            return capitalise(candidate);
        }
        return FALLBACK_EN;
    }

    /**
     * First keyword hit in a text, scanning whole words in reading order.
     *
     * @param text text to scan, may be null
     *
     * @return the canonical type word, or null when no word matches
     */
    private static String firstEnglishHit(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        Matcher m = LATIN_WORD.matcher(text.toLowerCase(Locale.ROOT));
        while (m.find()) {
            String word = m.group();
            String hit = EN_BY_WORD.get(word);
            if (hit == null && word.length() > 3 && word.endsWith("s")) {
                hit = EN_BY_WORD.get(word.substring(0, word.length() - 1));
            }
            if (hit != null) {
                return hit;
            }
        }
        return null;
    }

    /**
     * Whether a Latin text can stand as a type word: at most two words, no sentence punctuation,
     * and not a generic placeholder or a bare stopword phrase.
     *
     * @param text candidate text, may be null
     *
     * @return true when the text names a category
     */
    private static boolean isLatinTypeWord(String text) {
        if (text == null) {
            return false;
        }
        String t = text.trim();
        if (t.isEmpty() || t.length() > MAX_LENGTH || containsSentenceMark(t)) {
            return false;
        }
        String lower = t.toLowerCase(Locale.ROOT);
        if (EN_GENERIC.contains(lower)) {
            return false;
        }
        String[] words = lower.split("\\s+");
        if (words.length == 0 || words.length > 2) {
            return false;
        }
        for (String w : words) {
            if (EN_STOPWORDS.contains(w)) {
                return false;
            }
        }
        return LATIN_WORD.matcher(lower).replaceAll("").isEmpty();
    }

    /** First clause of a description, split on the same marks the Chinese path uses. */
    private static String firstClause(String text) {
        return text == null ? "" : text.split("[，,；;、。.!?]")[0].trim();
    }

    /** Title-cases a single word or a short phrase for storage as a type label. */
    private static String capitalise(String text) {
        String t = text.trim();
        if (t.isEmpty()) {
            return t;
        }
        return Character.toUpperCase(t.charAt(0)) + t.substring(1);
    }

    /** True when the text contains at least one CJK character. */
    private static boolean hasCjk(String text) {
        if (text == null) {
            return false;
        }
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c >= '\u4e00' && c <= '\u9fff') {
                return true;
            }
        }
        return false;
    }

    /** True when the text contains at least one ASCII letter. */
    private static boolean hasLatin(String text) {
        if (text == null) {
            return false;
        }
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')) {
                return true;
            }
        }
        return false;
    }

    /** Builds the word index; a duplicate keyword keeps its first canonical type. */
    private static Map<String, String> buildEnglishIndex() {
        Map<String, String> out = new HashMap<>(EN_KEYWORDS.length * 2);
        for (String[] pair : EN_KEYWORDS) {
            out.putIfAbsent(pair[0], pair[1]);
        }
        return Map.copyOf(out);
    }
}
