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
 * 世界历文本与星期口径（剩余次批；世界域纯静态口径的唯一落点）。
 *
 * <p><b>为什么下沉到 {@code shared.util}</b>：这 12 个方法原在
 * {@code domain.world.service.WorldClockService} 里，是<b>无状态纯函数</b>——只吃
 * {@code gameSecond}/{@code gameHour}/历法名，不碰时钟行、不碰 Spring。世界域收尾前，
 * 51 个 legacy 文件为了调 {@code formatGameTime}/{@code weekdayIndex} 这类纯函数而
 * 直接 import 世界域服务，等于为了「把秒数换成中文」把整条世界时钟链路钉进消费方。
 * 口径只能有一份，所以留在原处、由 {@code WorldClockService} 委托到这里。</p>
 *
 * <p><b>与 {@code WorldClockService} 的关系</b>：后者保留同名静态方法并逐条委托，
 * 世界域内部（引擎/时间线/宏观调度）与既有单测的调用点零改动；跨模块消费方改用本类。
 * 两处实现若出现第二份，就是「同一个世界历两种写法」的开始。</p>
 *
 * <p><b>历法常量</b>：1 日 = 24 时、1 月 = 30 日、1 年 = 12 月 = 360 日。
 * 这条简化历法写在 {@code WorldClockService} 里已有多年，下沉时原样保留——
 * 它不是随手写的近似，而是「世界历不含真实历法」的显式裁定。</p>
 *
 * <p><b>为什么没有时区/真实时间方法</b>：本类只做「游戏秒 ↔ 文本」。真实时刻到游戏时刻的换算
 * 依赖世界时钟行（锚点/速率/暂停），那属于 {@code SimClock}（P07），不在这里。</p>
 */
public final class WorldTimeText {

    /** 世界历常量：1 日 = 24 游戏小时（秒数）。 */
    public static final long SECONDS_PER_DAY = 86400L;

    /** 世界历常量：1 月 = 30 日。 */
    public static final long SECONDS_PER_MONTH = 30L * SECONDS_PER_DAY;

    /** 世界历常量：1 年 = 12 月 = 360 日。 */
    public static final long SECONDS_PER_YEAR = 12L * SECONDS_PER_MONTH;

    /** 一周天数：世界历简化为 7 日周（1=周一 … 7=周日）。 */
    public static final int DAYS_PER_WEEK = 7;

    /** 默认速率：每真实小时推进的游戏小时数（=1 真实小时推进 1 游戏日）。 */
    public static final int DEFAULT_RATE = 24;

    /** 缺省历法名（世界观未命名时使用）。 */
    public static final String DEFAULT_CALENDAR = "世界历";

    private static final String[] WEEKDAY_LABELS = {"周一", "周二", "周三", "周四", "周五", "周六", "周日"};

    private WorldTimeText() {
    }

    /**
     * 世界历时间点 → 游戏总秒数（世界初始化落锚点用）。
     *
     * <p>规则与 {@link #formatWorldTime} 同源：1 日 = 24 时，1 月 = 30 日，1 年 = 12 月；
     * 各分量越界时自动夹取（year 最小 1，month 1-12，day 1-30，hour 0-23，minute/second 0-59）。</p>
     *
     * @param year 年（≥1）
     *
     * @param month 月（1-12）
     *
     * @param day 日（1-30）
     *
     * @param hour 时（0-23）
     *
     * @param minute 分（0-59）
     *
     * @param second 秒（0-59）
     *
     * @return 自纪元起的游戏总秒数
     */
    public static long calendarToGameSecond(int year, int month, int day, int hour, int minute, int second) {
        long y = Math.max(1, year);
        long mo = Math.max(1, Math.min(12, month));
        long d = Math.max(1, Math.min(30, day));
        long h = Math.max(0, Math.min(23, hour));
        long mi = Math.max(0, Math.min(59, minute));
        long s = Math.max(0, Math.min(59, second));
        return (y - 1) * SECONDS_PER_YEAR
                + (mo - 1) * SECONDS_PER_MONTH
                + (d - 1) * SECONDS_PER_DAY
                + h * 3600L
                + mi * 60L
                + s;
    }

    /**
     * 世界历时间文本（秒级 → 完整格式）：「XX历 YYYY年MM月DD日 HH时MM分SS秒」。
     *
     * @param gameSecond 自纪元起的游戏总秒数（负数按 0 处理）
     *
     * @param calendar 历法名（如「暖绒市历」；空用「世界历」）
     *
     * @return 世界历完整时间文本
     */
    public static String formatWorldTime(long gameSecond, String calendar) {
        return formatWorldTime0(gameSecond, calendar, true);
    }

    /**
     * 世界历时间文本（<b>到分</b>）：「XX历 YYYY年MM月DD日 HH时MM分」（时间线节点展示用）。
     *
     * @param gameSecond 自纪元起的游戏总秒数（负数按 0 处理）
     *
     * @param calendar 历法名（空用「世界历」）
     *
     * @return 世界历时间文本（到分）
     */
    public static String formatWorldTimeMinute(long gameSecond, String calendar) {
        return formatWorldTime0(gameSecond, calendar, false);
    }

    private static String formatWorldTime0(long gameSecond, String calendar, boolean withSecond) {
        long normalized = Math.max(0L, gameSecond);
        long sec = normalized % 60;
        long min = (normalized / 60) % 60;
        long hour = (normalized / 3600) % 24;
        long dayOfMonth = (normalized / SECONDS_PER_DAY) % 30 + 1;
        long month = (normalized / SECONDS_PER_MONTH) % 12 + 1;
        long year = normalized / SECONDS_PER_YEAR + 1;
        String cal = (calendar == null || calendar.isBlank()) ? DEFAULT_CALENDAR : calendar;
        if (withSecond) {
            return String.format("%s %04d年%02d月%02d日 %02d时%02d分%02d秒", cal, year, month, dayOfMonth, hour, min, sec);
        }
        return String.format("%s %04d年%02d月%02d日 %02d时%02d分", cal, year, month, dayOfMonth, hour, min);
    }

    /**
     * 游戏时刻 → 当日小时内分钟。
     *
     * @param gameSecond 游戏总秒数（可为负，按 floorMod 归一）
     *
     * @return 当日小时内分钟（0-59）
     */
    public static int minuteOfHour(long gameSecond) {
        return (int) Math.floorMod(gameSecond / 60L, 60L);
    }

    /**
     * 游戏时刻 → 当日分钟。
     *
     * @param gameSecond 游戏总秒数（可为负，按 floorMod 归一）
     *
     * @return 当日分钟（0-1439）
     */
    public static int dayMinuteOf(long gameSecond) {
        return (int) Math.floorMod(gameSecond / 60L, 24L * 60L);
    }

    /**
     * 是否跨越游戏日边界（用于触发「每游戏日」级推进动作：角色行动/世界事件）。
     *
     * @param fromHour 起始游戏小时
     *
     * @param toHour 结束游戏小时
     *
     * @return true 表示跨越了至少一个游戏日
     */
    public static boolean crossesDay(long fromHour, long toHour) {
        return Math.floorDiv(fromHour, 24) != Math.floorDiv(toHour, 24);
    }

    /**
     * 游戏时刻格式化：第 X 日 + 时段描述（如「第 3 日·午后」）。
     *
     * @param gameHour 游戏小时数
     *
     * @return 格式化文本
     */
    public static String formatGameTime(long gameHour) {
        long day = Math.floorDiv(gameHour, 24) + 1;
        int hourOfDay = (int) Math.floorMod(gameHour, 24);
        return "第 " + day + " 日·" + periodText(hourOfDay);
    }

    /**
     * 时段描述（游戏小时 → 中文时段）。
     *
     * @param hourOfDay 当日小时（0-23）
     *
     * @return 时段文本
     */
    public static String periodText(int hourOfDay) {
        int h = Math.floorMod(hourOfDay, 24);
        if (h >= 0 && h <= 5) {
            return "深夜";
        }
        if (h >= 6 && h <= 7) {
            return "清晨";
        }
        if (h >= 8 && h <= 11) {
            return "上午";
        }
        if (h >= 12 && h <= 13) {
            return "正午";
        }
        if (h >= 14 && h <= 17) {
            return "午后";
        }
        if (h >= 18 && h <= 19) {
            return "傍晚";
        }
        if (h >= 20 && h <= 22) {
            return "夜晚";
        }
        return "深夜";
    }

    /**
     * 世界历星期（1=周一 … 7=周日）。
     *
     * <p>换算：{@code floorDiv(gameSecond, 86400)} 为 0 基日序号，
     * {@code floorMod(day, 7) + 1} 即星期；因此 gameSecond=0（0001 年 01 月 01 日）为<b>周一</b>。</p>
     *
     * @param gameSecond 游戏总秒数（可为负，按 floorMod 归一）
     *
     * @return 1..7（1=周一，7=周日）
     */
    public static int weekdayIndex(long gameSecond) {
        long day = Math.floorDiv(gameSecond, SECONDS_PER_DAY);
        return (int) Math.floorMod(day, (long) DAYS_PER_WEEK) + 1;
    }

    /**
     * 星期中文名。
     *
     * @param weekday {@link #weekdayIndex(long)} 的返回值（越界按 7 取模归一）
     *
     * @return 「周一」…「周日」
     */
    public static String weekdayLabel(int weekday) {
        return WEEKDAY_LABELS[Math.floorMod(weekday - 1, DAYS_PER_WEEK)];
    }

    /**
     * 是否周末（周六/周日）。
     *
     * @param weekday {@link #weekdayIndex(long)} 的返回值
     *
     * @return true=周末
     */
    public static boolean isWeekend(int weekday) {
        int w = Math.floorMod(weekday - 1, DAYS_PER_WEEK) + 1;
        return w == 6 || w == 7;
    }

    /**
     * 速率归一化：{@code null} 或非正数一律取默认 24（1 真实小时 = 1 游戏日）。
     *
     * @param rate 数据库里的速率（可能为 null）
     *
     * @return 归一化后的速率（≥ 1）
     */
    public static int normalizeRate(Integer rate) {
        return rate == null || rate <= 0 ? DEFAULT_RATE : rate;
    }
}
