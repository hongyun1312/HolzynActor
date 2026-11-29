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

package com.holzyn.actor.domain.companion.life;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 陪伴心情模型：一维基调 + 多维瞬态情绪。
 *
 * <p><b>为什么不是一个效价/唤醒的二维坐标</b>：「开心」与「有点想他」可以同时成立，
 * 二维坐标必须先合成一个点再解释，反而丢信息。基调回答"她这阵子过得好不好"（0–100，慢慢回到基线），
 * 瞬态回答"这一阵像什么"（开心、想念、吃醋…，各自很快散掉）。</p>
 *
 * <p><b>回归在读取时计算，不写盘</b>：每次读状态都写库，会让"看一眼她怎么样"变成一次写事务；
 * 而回归本身只是时间函数。因此 {@link #decayed} 只算不存，真正落库发生在对话与节拍里。</p>
 *
 * <p><b>聊天来源只吃一半</b>：一句话就能让她从难过变开心，看起来像没有性格。聊天带来的基调变化
 * 乘 0.5（{@link #SOURCE_CHAT}），几次累积才挪得动；事件来源（看到什么、想起什么）照全额。</p>
 */
public final class CompanionMoodModel {

    /** 聊天来源（基调变化减半）。 */
    public static final String SOURCE_CHAT = "chat";

    /** 事件来源（基调变化全额）。 */
    public static final String SOURCE_EVENT = "event";

    /** 基调基线（0–100）。 */
    public static final int DEFAULT_BASE = 65;

    /** 基调回归半衰期（小时）。 */
    public static final double DEFAULT_HALF_LIFE_HOURS = 8.0;

    /** 基线允许范围（过低会一直难过，过高会一直在云端）。 */
    private static final int BASE_MIN = 20;

    /** 基线上限。 */
    private static final int BASE_MAX = 95;

    /** 半衰期下限（小时）。 */
    private static final double HALF_LIFE_MIN = 0.5;

    /** 半衰期上限（小时）。 */
    private static final double HALF_LIFE_MAX = 72;

    /** 单次基调变化上限（±）。 */
    public static final int MAX_DELTA = 25;

    /** 单次瞬态变化上限（+）。 */
    public static final int MAX_DIM_GAIN = 40;

    /** 单次瞬态变化下限（−）。 */
    public static final int MAX_DIM_LOSS = -30;

    /** 瞬态情绪：键 → 中文标签（顺序即界面展示顺序）。 */
    private static final Map<String, String> DIMS;

    /** 散得快的两项（害羞、生气）。 */
    private static final List<String> FAST_DIMS = List.of("angry", "shy");

    /** 快项的散失半衰期（分钟）。 */
    private static final double FAST_HALF_LIFE_MINUTES = 45;

    /** 其余项的散失半衰期（分钟）。 */
    private static final double SLOW_HALF_LIFE_MINUTES = 120;

    /** 进入提示词的情绪门槛。 */
    private static final int TOP_DIM_THRESHOLD = 15;

    static {
        Map<String, String> dims = new LinkedHashMap<>();
        dims.put("happy", "开心");
        dims.put("calm", "踏实");
        dims.put("sweet", "甜蜜");
        dims.put("miss", "想念");
        dims.put("shy", "害羞");
        dims.put("worry", "担心");
        dims.put("sad", "难过");
        dims.put("jealous", "吃醋");
        dims.put("angry", "生气");
        dims.put("bored", "无聊");
        dims.put("heartache", "心疼");
        // 保持声明顺序：界面与提示词里的情绪次序必须稳定，Map.copyOf 会给一个无序实现
        DIMS = Collections.unmodifiableMap(dims);
    }

    private CompanionMoodModel() {
    }

    /**
     * 全部瞬态情绪键（固定顺序）。
     *
     * @return 不可变列表
     */
    public static List<String> dimKeys() {
        return new ArrayList<>(DIMS.keySet());
    }

    /**
     * 某键的中文标签。
     *
     * @param key 键
     *
     * @return 标签（未知键原样返回）
     */
    public static String labelOfDim(String key) {
        return DIMS.getOrDefault(key, key);
    }

    /**
     * 按时间回稳后的心情。
     *
     * @param mood 落库基调（0–100）
     *
     * @param dims 落库瞬态
     *
     * @param lastDecayEpochMs 上次回归时刻（Unix 毫秒；0 表示按当前值）
     *
     * @param nowEpochMs 当前时刻（Unix 毫秒）
     *
     * @param base 基线（越界会被夹回 20–95）
     *
     * @param halfLifeHours 基调半衰期（0.5–72 小时）
     *
     * @return 回稳后的心情快照
     */
    public static Mood decayed(int mood, Map<String, Double> dims, long lastDecayEpochMs, long nowEpochMs,
                               int base, double halfLifeHours) {
        int baseline = clamp(base, BASE_MIN, BASE_MAX);
        double half = Math.max(HALF_LIFE_MIN, Math.min(HALF_LIFE_MAX, halfLifeHours));
        long ageMs = lastDecayEpochMs <= 0 ? 0 : Math.max(0, nowEpochMs - lastDecayEpochMs);
        double ageMin = ageMs / 60_000.0;
        double kMood = 1 - Math.exp(-(Math.log(2) * ageMin) / (half * 60));
        double current = clamp(mood, 0, 100);
        double value = current + (baseline - current) * kMood;

        Map<String, Double> decayed = new LinkedHashMap<>();
        for (String key : DIMS.keySet()) {
            double raw = dims == null ? 0 : Math.max(0, dims.getOrDefault(key, 0.0));
            double halfMinutes = FAST_DIMS.contains(key) ? FAST_HALF_LIFE_MINUTES : SLOW_HALF_LIFE_MINUTES;
            double k = 1 - Math.exp(-(Math.log(2) * ageMin) / halfMinutes);
            decayed.put(key, Math.max(0, raw * (1 - k)));
        }
        int rounded = (int) Math.round(clamp(value, 0, 100));
        return new Mood(rounded, decayed);
    }

    /**
     * 施加一次心情变化。
     *
     * @param current 当前快照（非空）
     *
     * @param delta 基调变化（会被夹到 ±25；聊天来源再乘 0.5）
     *
     * @param deltaDims 瞬态变化（每项夹到 −30~+40）
     *
     * @param source 来源（{@link #SOURCE_CHAT} / {@link #SOURCE_EVENT}）
     *
     * @return 变化后的快照
     */
    public static Mood apply(Mood current, int delta, Map<String, Integer> deltaDims, String source) {
        int clamped = clamp(delta, -MAX_DELTA, MAX_DELTA);
        double effective = SOURCE_CHAT.equals(source) ? clamped * 0.5 : clamped;
        int value = (int) Math.round(clamp(current.value() + effective, 0, 100));

        Map<String, Double> dims = new LinkedHashMap<>(current.dims());
        if (deltaDims != null) {
            for (Map.Entry<String, Integer> entry : deltaDims.entrySet()) {
                if (!DIMS.containsKey(entry.getKey()) || entry.getValue() == null) {
                    continue;
                }
                int change = clamp(entry.getValue(), MAX_DIM_LOSS, MAX_DIM_GAIN);
                double base = dims.getOrDefault(entry.getKey(), 0.0);
                dims.put(entry.getKey(), clamp(base + change, 0, 100));
            }
        }
        return new Mood(value, dims);
    }

    /**
     * 仍有值的瞬态情绪（按强度倒序，取前 N）。
     *
     * @param mood 心情快照（非空）
     *
     * @param limit 条数上限
     *
     * @return 情绪列表（已散尽的项不返回）
     */
    public static List<DimView> top(Mood mood, int limit) {
        return mood.dims().entrySet().stream()
                .filter(e -> e.getValue() >= TOP_DIM_THRESHOLD)
                .sorted((a, b) -> Double.compare(b.getValue(), a.getValue()))
                .limit(Math.max(0, limit))
                .map(e -> new DimView(e.getKey(), labelOfDim(e.getKey()), (int) Math.round(e.getValue())))
                .toList();
    }

    /**
     * 基调的中文标签。
     *
     * @param value 基调 0–100
     *
     * @return 标签
     */
    public static String label(int value) {
        return value >= 82 ? "特别开心"
                : value >= 66 ? "挺开心"
                : value >= 50 ? "还行"
                : value >= 35 ? "有点低落"
                : value >= 20 ? "难过" : "很难过";
    }

    /**
     * 基调的表情符号。
     *
     * @param value 基调 0–100
     *
     * @return 表情
     */
    public static String emoji(int value) {
        return value >= 82 ? "😊"
                : value >= 66 ? "🙂"
                : value >= 50 ? "😌"
                : value >= 35 ? "😕"
                : value >= 20 ? "🥺" : "😢";
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    /**
     * 心情快照（基调 + 瞬态）。
     *
     * @param value 基调 0–100
     *
     * @param dims 瞬态（键 → 0–100）
     */
    public record Mood(int value, Map<String, Double> dims) {

        public Mood {
            dims = dims == null ? Map.of() : Map.copyOf(dims);
        }
    }

    /**
     * 单条瞬态情绪视图。
     *
     * @param key 键
     *
     * @param label 中文标签
     *
     * @param value 强度 0–100
     */
    public record DimView(String key, String label, int value) {
    }
}
