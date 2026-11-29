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

import java.util.Map;

/**
 * 季节换算（从 {@code world.SeasonService} 下沉的纯函数）。
 *
 * <p><b>为什么在 {@code shared.util} 而不是端口</b>：它是<b>确定性算术</b>——「游戏秒 → 月份 →
 * 季节 → 中文名」，没有状态、没有 IO、没有配置。为两个静态函数开一个端口，等于让每个调用方
 * 注入一个无状态对象；而调用方（unity 的天气下行）本来就只需要一个字符串。</p>
 *
 * <p><b>为什么可以下沉而不会分叉</b>：{@code SeasonService} 保留原有公开方法并 1:1 委托到本类，
 * 20+ 个 legacy 调用点零改动；口径只有一份，谁改都得改这里。日历常量与
 * {@code WorldClockService} 同源（1 月=30 日、1 年=12 月）——这条注释在 {@code SeasonService}
 * 里已经写了三年，下沉时原样保留，避免下一个维护者以为「12 个月」是随手写的。</p>
 */
public final class Seasons {

    /** 季节 code：春 */
    public static final String SPRING = "spring";

    /** 季节 code：夏 */
    public static final String SUMMER = "summer";

    /** 季节 code：秋 */
    public static final String AUTUMN = "autumn";

    /** 季节 code：冬 */
    public static final String WINTER = "winter";

    /** 季节中文名（展示/事件标题用） */
    private static final Map<String, String> DISPLAY_NAMES = Map.of(
            SPRING, "春", SUMMER, "夏", AUTUMN, "秋", WINTER, "冬");

    /** 1 月秒数（30 日） */
    private static final long SECONDS_PER_MONTH = 30L * 86400L;

    private Seasons() {
    }

    /**
     * 游戏秒 → 游戏月（1-12；1 年 = 12 月 × 30 日）。
     *
     * @param gameSecond 游戏总秒数（{@code null}/负数按 0）
     *
     * @return 游戏月 1-12
     */
    public static int monthOf(Long gameSecond) {
        long s = gameSecond == null || gameSecond < 0 ? 0L : gameSecond;
        return (int) (s / SECONDS_PER_MONTH) % 12 + 1;
    }

    /**
     * 游戏月 → 季节（1-3 春 / 4-6 夏 / 7-9 秋 / 10-12 冬）。
     *
     * @param month 游戏月
     *
     * @return 季节 code（非法月 → 秋，中性兜底）
     */
    public static String seasonOfMonth(int month) {
        if (month < 1 || month > 12) {
            return AUTUMN;
        }
        if (month <= 3) {
            return SPRING;
        }
        if (month <= 6) {
            return SUMMER;
        }
        if (month <= 9) {
            return AUTUMN;
        }
        return WINTER;
    }

    /**
     * 游戏秒 → 季节。
     *
     * @param gameSecond 游戏总秒数
     *
     * @return 季节 code
     */
    public static String seasonOf(Long gameSecond) {
        return seasonOfMonth(monthOf(gameSecond));
    }

    /**
     * 季节中文名。
     *
     * @param season 季节 code
     *
     * @return 中文名（未知/空 → 「未知」）
     */
    public static String displayName(String season) {
        if (season == null) {
            return "未知";
        }
        return DISPLAY_NAMES.getOrDefault(season.trim(), "未知");
    }
}
