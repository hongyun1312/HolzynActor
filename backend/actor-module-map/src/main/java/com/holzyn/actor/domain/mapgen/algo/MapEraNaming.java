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

package com.holzyn.actor.domain.mapgen.algo;

import com.holzyn.actor.shared.util.WorldProfile;

/**
 * Era-bound vocabulary for the words a map carries.
 *
 * Geometry is neutral, names are not: a firewood shed, a raised vegetable bed and a field-ridge path
 * are things a pre-industrial village has, and reusing that one vocabulary for every world is how a
 * modern island town ends up with a wood store behind a four-storey house and an imperial highway in
 * its legend. Every word here is chosen by the world's declared level, so the same layout can be
 * described in the words of its own age.
 *
 * The level comes from the world profile ({@link WorldProfile}). An undeclared level falls back to
 * premodern, because that vocabulary is wrong for the fewest worlds: fantasy and historical settings
 * dominate the catalogue, and a modern world at least reads as "an old-looking word" rather than a
 * modern word dropped into a medieval street.
 */
public final class MapEraNaming {

    private MapEraNaming() {
    }

    /**
     * Normalises a declared level to the band this class switches on; an empty or unknown level is
     * reported as premodern so every caller gets a usable word.
     *
     * @param eraLevel declared level (may be null)
     * @return one of {@link WorldProfile#LEVELS}
     */
    public static String band(String eraLevel) {
        String level = WorldProfile.normaliseLevel(eraLevel);
        return level.isEmpty() ? WorldProfile.LEVEL_PREMODERN : level;
    }

    /**
     * Legend entry for one road grade.
     *
     * The legend names the class of road, not a specific road: grade 0 is the narrowest service path,
     * grade 3 the widest through route. Keeping the four labels in step with the age is what stops a
     * modern town from advertising an imperial post road.
     *
     * @param grade     road grade (see {@link RoadGrade})
     * @param eraLevel  declared world level
     * @return legend label
     */
    public static String roadLabel(int grade, String eraLevel) {
        return switch (band(eraLevel)) {
            case WorldProfile.LEVEL_MODERN -> switch (RoadGrade.clamp(grade)) {
                case RoadGrade.TRACK -> "宅间小路";
                case RoadGrade.VILLAGE -> "社区支路";
                case RoadGrade.STREET -> "镇内主街";
                default -> "城市干道";
            };
            case WorldProfile.LEVEL_FUTURE -> switch (RoadGrade.clamp(grade)) {
                case RoadGrade.TRACK -> "连接步道";
                case RoadGrade.VILLAGE -> "街区通道";
                case RoadGrade.STREET -> "城市主廊";
                default -> "城际干道";
            };
            case WorldProfile.LEVEL_INDUSTRIAL -> switch (RoadGrade.clamp(grade)) {
                case RoadGrade.TRACK -> "厂区小径";
                case RoadGrade.VILLAGE -> "街巷";
                case RoadGrade.STREET -> "城镇主街";
                default -> "干线公路";
            };
            default -> switch (RoadGrade.clamp(grade)) {
                case RoadGrade.TRACK -> "田埂土路";
                case RoadGrade.VILLAGE -> "村庄道路";
                case RoadGrade.STREET -> "镇内主街";
                default -> "干线官道";
            };
        };
    }

    /**
     * Name of the outbuilding behind a dwelling: a store for fuel or a room for cooking.
     *
     * @param shed     true for the store, false for the cooking room
     * @param eraLevel declared world level
     * @return short noun used as the suffix after the household name
     */
    public static String annexName(boolean shed, String eraLevel) {
        return switch (band(eraLevel)) {
            case WorldProfile.LEVEL_MODERN -> shed ? "储物间" : "厨房";
            case WorldProfile.LEVEL_FUTURE -> shed ? "储物舱" : "加工间";
            case WorldProfile.LEVEL_INDUSTRIAL -> shed ? "煤棚" : "厨房";
            default -> shed ? "柴房" : "灶房";
        };
    }

    /**
     * Name of one wing of a courtyard house.
     *
     * @param east     true for the east wing
     * @param eraLevel declared world level
     * @return wing name
     */
    public static String wingName(boolean east, String eraLevel) {
        return switch (band(eraLevel)) {
            case WorldProfile.LEVEL_MODERN -> east ? "东侧配楼" : "西侧配楼";
            case WorldProfile.LEVEL_FUTURE -> east ? "东侧舱段" : "西侧舱段";
            case WorldProfile.LEVEL_INDUSTRIAL -> east ? "东配房" : "西配房";
            default -> east ? "东厢房" : "西厢房";
        };
    }

    /**
     * Name of the courtyard group itself.
     *
     * @param eraLevel declared world level
     * @return group name
     */
    public static String courtyardName(String eraLevel) {
        return switch (band(eraLevel)) {
            case WorldProfile.LEVEL_MODERN, WorldProfile.LEVEL_INDUSTRIAL -> "院落";
            case WorldProfile.LEVEL_FUTURE -> "居住组团";
            default -> "三合院";
        };
    }

    /**
     * Name of the rear wing of a dwelling (the room behind the main house).
     *
     * @param eraLevel declared world level
     * @return rear wing name
     */
    public static String rearWingName(String eraLevel) {
        return switch (band(eraLevel)) {
            case WorldProfile.LEVEL_MODERN -> "后屋";
            case WorldProfile.LEVEL_FUTURE -> "后舱";
            case WorldProfile.LEVEL_INDUSTRIAL -> "后房";
            default -> "后厢房";
        };
    }

    /**
     * Name of the short access track that links a village road to the field head.
     *
     * @param eraLevel declared world level
     * @return access track name
     */
    public static String fieldAccessName(String eraLevel) {
        return switch (band(eraLevel)) {
            case WorldProfile.LEVEL_PREMODERN, WorldProfile.LEVEL_FANTASY -> "下地土路";
            case WorldProfile.LEVEL_FUTURE -> "田间通道";
            default -> "田间支路";
        };
    }

    /**
     * Wording for one slot of a resident's day.
     *
     * The day's structure is the same everywhere (wake, chores, work, a midday errand, meals, a call
     * on the neighbours, sleep); only the words change. A modern town where every resident "fetches
     * water at the well and gathers firewood" reads as a village that happens to have a hospital.
     *
     * @param slot     morning / noon / afternoon / evening / chat / work_field / work_market / work_shore
     * @param eraLevel declared world level
     * @return candidate phrasings (never empty)
     */
    public static String[] routineVariants(String slot, String eraLevel) {
        return switch (band(eraLevel)) {
            case WorldProfile.LEVEL_MODERN -> switch (slot) {
                case "morning" -> new String[]{"起床、洗漱、弄早饭", "煮上咖啡，看手机上的消息", "收拾屋子、备早饭", "下楼买份早点"};
                case "noon" -> new String[]{"晌午去便利店一趟", "晌午去菜场买点菜", "晌午去驿站取个快递", "晌午到街口坐一会儿"};
                case "afternoon" -> new String[]{"去店里核一核账", "去社区中心办点事", "去邻家还个东西"};
                case "evening" -> new String[]{"去广场遛个弯", "去超市买点东西", "去街边坐一会儿"};
                case "chat" -> new String[]{"串门说说话", "去邻家坐坐", "在楼下和人聊天", "和邻居说说话", "在门口与人闲谈", "与熟人聊几句"};
                case "work_field" -> new String[]{"去菜地里忙活", "去大棚里干活"};
                case "work_market" -> new String[]{"在店里张罗", "在广场守着摊子"};
                case "work_shore" -> new String[]{"去码头看看船", "在岸边忙活"};
                default -> new String[]{"忙活"};
            };
            case WorldProfile.LEVEL_FUTURE -> switch (slot) {
                case "morning" -> new String[]{"起床、洗漱、取了早餐", "看一眼管家的晨间报告", "收拾居住舱、备早餐", "在舱段里走一圈"};
                case "noon" -> new String[]{"晌午去补给点一趟", "晌午去环线站台看看", "晌午到街区通道走一趟", "晌午去维修间取件"};
                case "afternoon" -> new String[]{"去服务点核一遍记录", "去邻舱还个东西", "去调度室办点事"};
                case "evening" -> new String[]{"去观景平台待一会儿", "去补给站买点东西", "去街区通道坐一会儿"};
                case "chat" -> new String[]{"串门说说话", "去邻舱坐坐", "在通道口与人闲谈", "和同一层的人聊几句"};
                case "work_field" -> new String[]{"去种植台看看", "在栽培区忙活"};
                case "work_market" -> new String[]{"在服务点张罗", "在交换台守着"};
                case "work_shore" -> new String[]{"去泊位看看船", "在装卸区忙活"};
                default -> new String[]{"忙活"};
            };
            case WorldProfile.LEVEL_INDUSTRIAL -> switch (slot) {
                case "morning" -> new String[]{"起床、生火、弄早饭", "收拾屋子、备早饭", "打水、扫院子"};
                case "noon" -> new String[]{"晌午去街口铺子一趟", "晌午去厂门口看看", "晌午到茶摊坐一会儿"};
                case "afternoon" -> new String[]{"去账房核一核账", "去工友家还个东西", "去公所办点事"};
                case "evening" -> new String[]{"去厂区路口站一会儿", "去杂货铺买点东西", "去街边听人说话"};
                case "chat" -> new String[]{"串门说说话", "去邻家坐坐", "在门口与人闲谈"};
                case "work_field" -> new String[]{"下地干活"};
                case "work_market" -> new String[]{"在街市张罗"};
                case "work_shore" -> new String[]{"去码头/岸边"};
                default -> new String[]{"忙活"};
            };
            default -> switch (slot) {
                case "morning" -> new String[]{"起床、挑水、喂鸡", "生火做饭、扫院", "喂牲口、拾柴火", "收拾屋子、备早饭"};
                case "noon" -> new String[]{"晌午去井台/集市一趟", "晌午到井台打一趟水", "晌午去铺子看看货", "晌午去街口听听行情"};
                case "afternoon" -> new String[]{"去磨坊/铺子办点事", "去铺子对一对账", "去邻家还个东西"};
                case "evening" -> new String[]{"去集市/井台办点事", "去街口看看行情", "去井台打水顺便歇脚"};
                case "chat" -> new String[]{"串门说说话", "去邻家坐坐", "到门口与人闲谈", "和邻里说说话", "在檐下听人说话", "与熟人絮叨几句"};
                case "work_field" -> new String[]{"下地干活"};
                case "work_market" -> new String[]{"在集市里张罗"};
                case "work_shore" -> new String[]{"去码头/岸边"};
                default -> new String[]{"忙活"};
            };
        };
    }

    /**
     * Name of the small plot a household works beside its own wall.
     *
     * @param eraLevel declared world level
     * @return plot name
     */
    public static String gardenName(String eraLevel) {
        return switch (band(eraLevel)) {
            case WorldProfile.LEVEL_MODERN -> "小菜园";
            case WorldProfile.LEVEL_FUTURE -> "种植台";
            default -> "菜畦";
        };
    }

    /**
     * Name of the production track that leaves the built-up area towards the fields.
     *
     * @param eraLevel declared world level
     * @return track name (a numbered suffix is appended by the caller)
     */
    public static String farmTrackName(String eraLevel) {
        return switch (band(eraLevel)) {
            case WorldProfile.LEVEL_PREMODERN, WorldProfile.LEVEL_FANTASY -> "田埂土路";
            default -> "田间道";
        };
    }

    /**
     * Fallback names for one building category, used when the asset library holds nothing usable for
     * the world.
     *
     * Only the modern and future bands need their own list: the premodern list is the one the whole
     * project was written against, and industrial towns still read correctly with a mix of the two.
     *
     * @param category  building category (民居 / 生产 / 工坊 / 商铺 / 公共 / 水工)
     * @param eraLevel  declared world level
     * @param premodern the premodern list for this category
     * @return names to pick from
     */
    public static String[] buildingNames(String category, String eraLevel, String[] premodern) {
        String band = band(eraLevel);
        if (WorldProfile.LEVEL_MODERN.equals(band)) {
            return switch (category) {
                case "民居" -> new String[]{"住宅", "公寓楼", "小楼", "人家", "宿舍"};
                case "生产" -> new String[]{"仓库", "厂房", "加工间", "货场", "工棚"};
                case "工坊" -> new String[]{"修理铺", "加工店", "车行", "洗衣房"};
                case "商铺" -> new String[]{"店铺", "便利店", "门面", "小超市"};
                case "公共" -> new String[]{"服务站", "办公房", "库房", "门房"};
                case "水工" -> new String[]{"泵房", "水站", "配电房", "闸房"};
                default -> premodern;
            };
        }
        if (WorldProfile.LEVEL_FUTURE.equals(band)) {
            return switch (category) {
                case "民居" -> new String[]{"居住舱", "公寓单元", "舱室", "宿舍"};
                case "生产" -> new String[]{"加工舱", "仓储舱", "车间", "货场"};
                case "工坊" -> new String[]{"维修间", "校准间", "装配间"};
                case "商铺" -> new String[]{"铺面", "服务点", "补给站"};
                case "公共" -> new String[]{"服务站", "调度室", "库房", "门房"};
                case "水工" -> new String[]{"循环站", "配给站", "配电房"};
                default -> premodern;
            };
        }
        if (WorldProfile.LEVEL_INDUSTRIAL.equals(band)) {
            return switch (category) {
                case "民居" -> new String[]{"工人住宅", "排屋", "工棚", "人家"};
                case "生产" -> new String[]{"厂房", "仓库", "货栈", "料场", "工棚"};
                case "工坊" -> new String[]{"机修铺", "铁工厂", "作坊"};
                case "商铺" -> new String[]{"店铺", "货栈", "杂货铺", "茶棚"};
                case "公共" -> new String[]{"公所", "值房", "库房", "门房"};
                case "水工" -> new String[]{"泵房", "水房", "闸房"};
                default -> premodern;
            };
        }
        return premodern;
    }
}
