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

/**
 * 十二时辰/日段换算（纯函数，零依赖）。
 *
 * <p>职责：把权威世界时间（游戏秒）换算成中文时辰与「现在的光景」，供对话/决策的提示词
 * 注入「此刻」锚点。</p>
 *
 * <p><b>为什么需要它</b>：实测缺陷 D19——会话冻结在 23:57，角色却在群里说「午间」「日头正毒」，
 * 因为上下文里只有一串世界历文本，模型没有「这个点该是什么光景」的锚。把时辰和
 * 「深夜/清晨/正午/夜里」直接写进提示词，模型才有据可依。</p>
 *
 * <p>住在 {@code shared.util}：dialogue（对谈/群聊）与 agent（自主群聊、世界动态行）两条链路
 * 都要同一套换算；各写一份必然漂移（一边子时一边子夜，审计口径就对不上）。
 * 与 {@link TextEcho} / {@link MemoryDedup} 同层同风格：纯静态、无状态、无 Bean。</p>
 */
public final class TimeOfDay {

    /** 一游戏日的秒数。 */
    private static final long SECONDS_PER_DAY = 86400L;

    /** 十二时辰（子时起）。 */
    private static final String[] SHICHEN = {
            "子时", "丑时", "寅时", "卯时", "辰时", "巳时",
            "午时", "未时", "申时", "酉时", "戌时", "亥时"
    };

    private TimeOfDay() {
    }

    /**
     * 游戏时刻 → 当日小时（0~23）。
     *
     * @param gameSecond 游戏秒（可空）
     *
     * @return 小时；null 返回 -1
     */
    public static int hourOf(Long gameSecond) {
        if (gameSecond == null || gameSecond <= 0) {
            return -1;
        }
        return (int) ((gameSecond % SECONDS_PER_DAY) / 3600L);
    }

    /**
     * 游戏时刻 → 当日分钟（0~59）。
     *
     * @param gameSecond 游戏秒（可空）
     *
     * @return 分钟；null 返回 0
     */
    public static int minuteOf(Long gameSecond) {
        if (gameSecond == null || gameSecond <= 0) {
            return 0;
        }
        return (int) ((gameSecond % 3600L) / 60);
    }

    /**
     * 游戏时刻 → 十二时辰名（子时/丑时/…）。
     *
     * @param gameSecond 游戏秒（可空）
     *
     * @return 时辰名；null 返回空串
     */
    public static String shichenOf(Long gameSecond) {
        int hour = hourOf(gameSecond);
        if (hour < 0) {
            return "";
        }
        return SHICHEN[((hour + 1) / 2) % 12];
    }

    /**
     * 游戏时刻 → 日段描述（深夜/清晨/上午/正午/下午/傍晚/夜里）。
     *
     * @param gameSecond 游戏秒（可空）
     *
     * @return 日段描述；null 返回空串
     */
    public static String daypartOf(Long gameSecond) {
        int hour = hourOf(gameSecond);
        if (hour < 0) {
            return "";
        }
        if (hour >= 23 || hour < 5) {
            return "深夜";
        }
        if (hour < 8) {
            return "清晨";
        }
        if (hour < 11) {
            return "上午";
        }
        if (hour < 13) {
            return "正午";
        }
        if (hour < 17) {
            return "下午";
        }
        if (hour < 19) {
            return "傍晚";
        }
        return "夜里";
    }

    /**
     * 游戏时刻 → {@code HH:mm} 文本（24 小时制）。
     *
     * @param gameSecond 游戏秒（可空）
     *
     * @return 时刻文本（null 返回空串）
     */
    public static String clockOf(Long gameSecond) {
        int hour = hourOf(gameSecond);
        if (hour < 0) {
            return "";
        }
        return String.format("%02d:%02d", hour, minuteOf(gameSecond));
    }
}
