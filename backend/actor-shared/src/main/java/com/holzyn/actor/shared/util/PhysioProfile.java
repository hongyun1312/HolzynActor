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

import com.holzyn.actor.shared.dto.character.PhysioDimsView;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * NPC 生理档案 → 状态模块生效系数。
 * <p><b>设计意图（用户明确要求）</b>：「生理基线的具体数据必须与 NPC 状态模块对接，不要独立出来」——
 * 因此档案 ③ 维（作息型/睡眠需求/饥饿周期/代谢快慢/耐痛/耐渴/耐寒/耐热/酒量…）<b>不落 persona_json</b>，
 * 而是写进 {@code actor_state.physio_json}，再由本类换算为<b>生效系数</b>缓存到
 * {@code actor_state.physio_coef_json}；此后每 tick 的衰减与阈值计算只读系数，
 * 即「全局默认（{@code NpcStateProperties}）× 个体系数」。</p>
 * <p><b>换算规则（确定性、可单测、有钳制，避免 AI 极端值破坏世界节律）</b>：</p>
 * <tr><th>系数</th><th>来源（档案 ③ 维）</th><th>换算</th><th>钳制</th></tr>
 * <tr><td>hungerScale</td><td>metabolism + mealCycleHours/mealsPerDay</td><td>代谢 slow .85 / normal 1 / fast 1.18，再 × (8/餐隔)</td><td>0.5~2.0</td></tr>
 * <tr><td>thirstScale</td><td>metabolism</td><td>slow .90 / normal 1 / fast 1.12</td><td>0.6~1.6</td></tr>
 * <tr><td>energyScale</td><td>sleepNeedHours + metabolism</td><td>(睡眠需求/8) × 代谢系数（睡得少→耗得慢）</td><td>0.6~1.5</td></tr>
 * <tr><td>bowelScale</td><td>metabolism</td><td>slow .90 / normal 1 / fast 1.10</td><td>0.6~1.5</td></tr>
 * <tr><td>sleepNeedHours</td><td>sleepNeedHours</td><td>原值（驱动"睡够了没"判定）</td><td>4~12</td></tr>
 * <tr><td>sleepStartHour / sleepEndHour</td><td>chronotype</td><td>早鸟 21-5／中间 22-6／夜猫 24-8</td><td>—</td></tr>
 * <tr><td>painFactor</td><td>painTolerance（0-10）</td><td>1 - (耐痛-5)/10（耐痛高→健康侵蚀慢）</td><td>0.5~1.5</td></tr>
 * <tr><td>coldSens / heatSens</td><td>coldTolerance / heatTolerance</td><td>1 - (耐受-5)/10（耐受低→环境修正放大）</td><td>0.5~1.5</td></tr>
 * <tr><td>recoverScale</td><td>appearance.endurance（体质耐力，可选）</td><td>0.8 + 耐力/25</td><td>0.7~1.3</td></tr>
 * </table>
 *
 * @param hungerScale 饥饿衰减系数
 *
 * @param thirstScale 口渴衰减系数
 *
 * @param energyScale 精力衰减系数
 *
 * @param bowelScale 膀胱衰减系数
 *
 * @param sleepNeedHours 每游戏日所需睡眠小时
 *
 * @param sleepStartHour 夜间睡眠起始小时（当日 22 → [22,24)∪[0,6) 视为睡眠）
 *
 * @param sleepEndHour 夜间睡眠结束小时
 *
 * @param painFactor 健康侵蚀系数（耐痛越高越小）
 *
 * @param coldSens 寒冷敏感系数（环境温度修正放大倍率）
 *
 * @param heatSens 炎热敏感系数
 *
 * @param recoverScale 恢复速率系数（行动/休息恢复量放大）
 *
 * @param chronotype 作息型码（审计/展示）
 *
 * @param metabolism 代谢码（审计/展示）
 */
public record PhysioProfile(
        double hungerScale,
        double thirstScale,
        double energyScale,
        double bowelScale,
        double sleepNeedHours,
        int sleepStartHour,
        int sleepEndHour,
        double painFactor,
        double coldSens,
        double heatSens,
        double recoverScale,
        String chronotype,
        String metabolism) {

    /** 默认生理档案（档案 ③ 维缺失时的兜底：全部系数 1.0，与 state 模块全局默认完全一致）。 */
    public static PhysioProfile defaults() {
        return new PhysioProfile(1.0, 1.0, 1.0, 1.0, 8.0, 22, 6, 1.0, 1.0, 1.0, 1.0, "intermediate", "normal");
    }

    /**
     * 由档案 ③ 维投影换算生效系数。
     * <p><b>入参为什么是投影而不是 JSON 文本</b>：③ 维 JSON 的键名/类型属 growth 的结构知识，
     * 状态模块自己解析等于把它变成跨模块 schema（v1→v2 键名迁移已踩过）。投影由
     * {@code PersonaPort.physioDimsOf(json)} 提供，本类只做「数值 → 系数」的换算。</p>
     * <p>投影为空/字段缺失 → 对应项取默认（<b>零阻断</b>：脏数据绝不让状态模块停摆）。</p>
     *
     * @param v 档案 ③ 维投影（可空）
     *
     * @return 生效系数
     */
    public static PhysioProfile from(PhysioDimsView v) {
        if (v == null) {
            return defaults();
        }
        // ① 代谢：基础倍率
        String meta = v.metabolism() == null ? "normal" : v.metabolism();
        double[] metaScale = switch (meta) {
            case "slow" -> new double[]{0.85, 0.90, 0.95, 0.90};
            case "fast" -> new double[]{1.18, 1.12, 1.08, 1.10};
            default -> new double[]{1.0, 1.0, 1.0, 1.0};
        };
        // ② 餐制：餐隔越短 → 饿得越快（以 8 游戏小时为基线）
        double mealScale = 1.0;
        if (v.mealCycleHours() != null && v.mealCycleHours() > 0) {
            mealScale = 8.0 / v.mealCycleHours();
        } else if (v.mealsPerDay() != null && v.mealsPerDay() > 0) {
            mealScale = v.mealsPerDay() / 3.0;
        }
        double hungerScale = clamp(metaScale[0] * mealScale, 0.5, 2.0);
        double thirstScale = clamp(metaScale[1], 0.6, 1.6);
        double bowelScale = clamp(metaScale[3], 0.6, 1.5);
        // ③ 睡眠需求：需求越短 → 精力耗得越慢（以 8 小时为基线）
        double sleepNeed = v.sleepNeedHours() == null ? 8.0 : v.sleepNeedHours();
        double energyScale = clamp((sleepNeed / 8.0) * metaScale[2], 0.6, 1.5);
        // ④ 作息相位
        String chrono = v.chronotype() == null ? "intermediate" : v.chronotype();
        int[] window = switch (chrono) {
            case "early_bird" -> new int[]{21, 5};
            case "night_owl" -> new int[]{24, 8};
            default -> new int[]{22, 6};
        };
        // ⑤ 耐受 → 系数
        double painFactor = clamp(1.0 - (val(v.painTolerance(), 5) - 5) / 10.0, 0.5, 1.5);
        double coldSens = clamp(1.0 - (val(v.coldTolerance(), 5) - 5) / 10.0, 0.5, 1.5);
        double heatSens = clamp(1.0 - (val(v.heatTolerance(), 5) - 5) / 10.0, 0.5, 1.5);
        return new PhysioProfile(hungerScale, thirstScale, energyScale, bowelScale,
                clamp(sleepNeed, 4.0, 12.0), window[0], window[1],
                painFactor, coldSens, heatSens, 1.0, chrono, meta);
    }

    /**
     * 叠加体质耐力（② 外貌与体质维）对恢复速率的影响。
     * <p>与 ③ 维分开入参，是因为 ② 与 ③ 在档案里属不同维度、权威模块也不同（② 落档案、③ 落状态模块）。</p>
     *
     * @param endurance 耐力 0-10（可空）
     *
     * @return 叠加后的档案
     */
    public PhysioProfile withEndurance(Integer endurance) {
        double scale = endurance == null ? 1.0 : clamp(0.8 + endurance / 25.0, 0.7, 1.3);
        return new PhysioProfile(hungerScale, thirstScale, energyScale, bowelScale, sleepNeedHours,
                sleepStartHour, sleepEndHour, painFactor, coldSens, heatSens, scale, chronotype, metabolism);
    }

    /**
     * 叠加年龄/机能修正。
     * <p>由 {@code GrowthGateService.ageModifiers(capacity)} 产出倍率表（recoverScale/energyScale/
     * hungerScale/coldSens/heatSens/painFactor），逐项相乘并钳制到既有区间——<b>幂等</b>：
     * 调用方必须从基准（{@code physio_json}）出发重算，不能在已修正的系数上再乘（会复合漂移）。</p>
     *
     * @param mods 年龄修正倍率表（键缺失/非法值 → 该项不修正；null/空表 → 原样返回）
     *
     * @return 叠加后的档案
     */
    public PhysioProfile withAgeModifiers(Map<String, Double> mods) {
        if (mods == null || mods.isEmpty()) {
            return this;
        }
        double mRecover = mods.getOrDefault("recoverScale", 1.0);
        double mEnergy = mods.getOrDefault("energyScale", 1.0);
        double mHunger = mods.getOrDefault("hungerScale", 1.0);
        double mCold = mods.getOrDefault("coldSens", 1.0);
        double mHeat = mods.getOrDefault("heatSens", 1.0);
        double mPain = mods.getOrDefault("painFactor", 1.0);
        return new PhysioProfile(
                clamp(hungerScale * mHunger, 0.5, 2.0),
                thirstScale,
                clamp(energyScale * mEnergy, 0.6, 1.5),
                bowelScale,
                sleepNeedHours, sleepStartHour, sleepEndHour,
                clamp(painFactor * mPain, 0.5, 1.5),
                clamp(coldSens * mCold, 0.5, 1.6),
                clamp(heatSens * mHeat, 0.5, 1.5),
                clamp(recoverScale * mRecover, 0.5, 1.3),
                chronotype, metabolism);
    }

    /**
     * 是否处于夜间睡眠时段。
     *
     * @param hourOfDay 当日小时 0-23
     *
     * @return true=睡眠时段（驱动精力恢复与膀胱不衰减）
     */
    public boolean isSleepWindow(int hourOfDay) {
        int h = ((hourOfDay % 24) + 24) % 24;
        if (sleepStartHour >= 24) {
            // 夜猫子：起始 24 → 次日 0 点后入睡
            return h < sleepEndHour;
        }
        return h >= sleepStartHour || h < sleepEndHour;
    }

    /**
     * 序列化为 JSON（写入 {@code actor_state.physio_coef_json}）。
     *
     * <p><b>为什么手写而不是用档案模块的 mapper</b>：这段 JSON 的读写方<b>只有本类</b>
     * （写：{@code recomputePhysioCoef}；读：{@link #fromCoefJson}），它是一个纯缓存列，
     * 不参与 persona 档案的 schema 演进。借 growth 的 {@code PersonaJson} 会让状态模块多一条
     * 指向档案模块的编译期依赖（正在清零），因此在类内自带一个只认「扁平
     * 数值/字符串对象」的极小读写实现；<b>输出与历史 Jackson 结果保持一致</b>
     * （键顺序不变、double 两位小数、int 原样），老库里的 {@code physio_coef_json} 照样可读。</p>
     *
     * @return JSON 文本
     */
    public String toJson() {
        StringBuilder sb = new StringBuilder(192).append('{');
        putNum(sb, "hungerScale", round(hungerScale));
        putNum(sb, "thirstScale", round(thirstScale));
        putNum(sb, "energyScale", round(energyScale));
        putNum(sb, "bowelScale", round(bowelScale));
        putNum(sb, "sleepNeedHours", round(sleepNeedHours));
        putNum(sb, "sleepStartHour", sleepStartHour);
        putNum(sb, "sleepEndHour", sleepEndHour);
        putNum(sb, "painFactor", round(painFactor));
        putNum(sb, "coldSens", round(coldSens));
        putNum(sb, "heatSens", round(heatSens));
        putNum(sb, "recoverScale", round(recoverScale));
        putText(sb, "chronotype", chronotype);
        putText(sb, "metabolism", metabolism);
        sb.setLength(sb.length() - 1); // 去掉末尾多余逗号
        return sb.append('}').toString();
    }

    /**
     * 从 {@code actor_state.physio_coef_json} 反序列化（缺失/非法 → 默认系数，零阻断）。
     *
     * @param coefJson 系数 JSON（可空）
     *
     * @return 生效系数
     */
    public static PhysioProfile fromCoefJson(String coefJson) {
        if (coefJson == null || coefJson.isBlank()) {
            return defaults();
        }
        Map<String, Object> m;
        try {
            m = parseFlatObject(coefJson);
        } catch (RuntimeException e) {
            // 手写库里可能有半截 JSON / 人工改坏的文本 → 一律降级为默认系数
            return defaults();
        }
        if (m.isEmpty()) {
            return defaults();
        }
        PhysioProfile d = defaults();
        return new PhysioProfile(
                num(m.get("hungerScale"), d.hungerScale),
                num(m.get("thirstScale"), d.thirstScale),
                num(m.get("energyScale"), d.energyScale),
                num(m.get("bowelScale"), d.bowelScale),
                num(m.get("sleepNeedHours"), d.sleepNeedHours),
                (int) num(m.get("sleepStartHour"), d.sleepStartHour),
                (int) num(m.get("sleepEndHour"), d.sleepEndHour),
                num(m.get("painFactor"), d.painFactor),
                num(m.get("coldSens"), d.coldSens),
                num(m.get("heatSens"), d.heatSens),
                num(m.get("recoverScale"), d.recoverScale),
                m.get("chronotype") == null ? d.chronotype : String.valueOf(m.get("chronotype")),
                m.get("metabolism") == null ? d.metabolism : String.valueOf(m.get("metabolism")));
    }

    /**
     * 一行摘要（调试页/日志展示"档案 ③ 维 ↔ 生效系数"对照）。
     *
     * @return 摘要文本
     */
    public String summary() {
        return "饿×" + round(hungerScale) + " 渴×" + round(thirstScale) + " 精力×" + round(energyScale)
                + " 膀胱×" + round(bowelScale) + " 睡眠 " + round(sleepNeedHours) + "h(" + sleepStartHour
                + "-" + sleepEndHour + ") 痛×" + round(painFactor) + " 寒×" + round(coldSens)
                + " 热×" + round(heatSens) + " 恢复×" + round(recoverScale)
                + " [" + chronotype + "/" + metabolism + "]";
    }

    /** 数值钳制。 */
    private static double clamp(double v, double min, double max) {
        return Math.max(min, Math.min(max, v));
    }

    /** 取整数（null → 默认）。 */
    private static int val(Integer v, int def) {
        return v == null ? def : v;
    }

    /** 四舍五入到两位小数（减少 JSON 体积）。 */
    private static double round(double v) {
        return Math.round(v * 100.0) / 100.0;
    }

    /** 从 Map 取数值。 */
    private static double num(Object o, double def) {
        return o instanceof Number n ? n.doubleValue() : def;
    }

    /** 追加 {@code "key":数值,}（整数值写成 12 而不是 12.0，与历史 Jackson 对 int 字段的输出一致）。 */
    private static void putNum(StringBuilder sb, String key, double v) {
        sb.append('"').append(key).append("\":");
        if (!Double.isInfinite(v) && !Double.isNaN(v) && v == Math.rint(v)) {
            sb.append((long) v).append(',');
        } else {
            sb.append(v).append(',');
        }
    }

    /** 追加 {@code "key":"文本",}（转义最小集：引号/反斜杠/换行）。 */
    private static void putText(StringBuilder sb, String key, String text) {
        sb.append('"').append(key).append("\":");
        if (text == null) {
            sb.append("null,");
            return;
        }
        sb.append('"');
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> sb.append(c);
            }
        }
        sb.append("\",");
    }

    /**
     * 解析扁平 JSON 对象（仅 {@code {"k":数值|字符串|null|布尔}}，不支持嵌套/数组）。
     * <p>承载范围与 {@link #toJson()} 一一对应；超出范围的文本抛 {@link IllegalArgumentException}，
     * 由调用方降级为默认系数。<b>不是通用 JSON 解析器</b>，也不应被别处复用。</p>
     *
     * @param text JSON 文本
     *
     * @return 键 → 值（保持文本顺序）
     */
    private static Map<String, Object> parseFlatObject(String text) {
        Map<String, Object> m = new LinkedHashMap<>();
        int i = skipWs(text, 0);
        expect(text, i, '{');
        i = skipWs(text, i + 1);
        if (i < text.length() && text.charAt(i) == '}') {
            return m;
        }
        while (true) {
            i = skipWs(text, i);
            expect(text, i, '"');
            int keyEnd = text.indexOf('"', i + 1);
            if (keyEnd < 0) {
                throw new IllegalArgumentException("JSON 键未闭合");
            }
            String key = text.substring(i + 1, keyEnd);
            i = skipWs(text, keyEnd + 1);
            expect(text, i, ':');
            i = skipWs(text, i + 1);
            if (i >= text.length()) {
                throw new IllegalArgumentException("JSON 值缺失: " + key);
            }
            if (text.charAt(i) == '"') {
                StringBuilder sb = new StringBuilder();
                i++;
                while (true) {
                    if (i >= text.length()) {
                        throw new IllegalArgumentException("JSON 字符串未闭合: " + key);
                    }
                    char c = text.charAt(i++);
                    if (c == '\\') {
                        if (i >= text.length()) {
                            throw new IllegalArgumentException("JSON 转义未闭合: " + key);
                        }
                        char e = text.charAt(i++);
                        sb.append(switch (e) {
                            case 'n' -> '\n';
                            case 'r' -> '\r';
                            case 't' -> '\t';
                            default -> e;
                        });
                    } else if (c == '"') {
                        break;
                    } else {
                        sb.append(c);
                    }
                }
                m.put(key, sb.toString());
            } else {
                int start = i;
                while (i < text.length() && text.charAt(i) != ',' && text.charAt(i) != '}') {
                    i++;
                }
                m.put(key, tokenValue(text.substring(start, i).trim()));
            }
            i = skipWs(text, i);
            if (i >= text.length()) {
                throw new IllegalArgumentException("JSON 对象未闭合");
            }
            char sep = text.charAt(i++);
            if (sep == '}') {
                return m;
            }
            if (sep != ',') {
                throw new IllegalArgumentException("JSON 分隔符非法: " + key);
            }
        }
    }

    /** 跳过空白。 */
    private static int skipWs(String text, int i) {
        while (i < text.length() && Character.isWhitespace(text.charAt(i))) {
            i++;
        }
        return i;
    }

    /** 断言指定位置是期望字符。 */
    private static void expect(String text, int i, char c) {
        if (i >= text.length() || text.charAt(i) != c) {
            throw new IllegalArgumentException("JSON 结构非法：期望 " + c);
        }
    }

    /** 无引号标量 → 值（null/布尔/数值）。 */
    private static Object tokenValue(String token) {
        if (token.isEmpty() || "null".equals(token)) {
            return null;
        }
        if ("true".equals(token) || "false".equals(token)) {
            return Boolean.valueOf(token);
        }
        try {
            return Double.valueOf(token);
        } catch (NumberFormatException e) {
            // 非数值标量（历史脏数据里可能出现漏引号的字符串）→ 丢给上层走默认值
            throw new IllegalArgumentException("JSON 标量非法: " + token, e);
        }
    }
}