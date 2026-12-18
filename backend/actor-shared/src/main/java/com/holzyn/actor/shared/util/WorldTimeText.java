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

import com.holzyn.actor.shared.view.ContentLanguage;

/**
 * World calendar text and weekday vocabulary.
 *
 * <p>These are pure functions over a game second: no clock row, no Spring. They were extracted from
 * the world clock service because dozens of legacy classes imported a world-domain service only to
 * turn a number into a date, which pinned the whole clock chain into every consumer.</p>
 *
 * <p>Calendar constants: 24 hours a day, 30 days a month, 12 months a year. The simplified calendar
 * is deliberate: a world calendar is not a real one.</p>
 *
 * <p>Two renderings exist for every text, chosen by the world's content language. The Chinese
 * rendering is the historical one and must stay byte-identical, because it is stored in chronicles,
 * summaries and prompt inputs of worlds that already exist.</p>
 */
public final class WorldTimeText {

    /** Seconds in a game day. */
    public static final long SECONDS_PER_DAY = 86400L;

    /** Seconds in a game month (30 days). */
    public static final long SECONDS_PER_MONTH = 30L * SECONDS_PER_DAY;

    /** Seconds in a game year (12 months of 30 days). */
    public static final long SECONDS_PER_YEAR = 12L * SECONDS_PER_MONTH;

    /** Days in a week; 1 = Monday through 7 = Sunday. */
    public static final int DAYS_PER_WEEK = 7;

    /** Default rate: game hours advanced per real hour. */
    public static final int DEFAULT_RATE = 24;

    /** Calendar name used when the world never named one. */
    public static final String DEFAULT_CALENDAR = "世界历";

    /** Calendar name used for English worlds that never named one. */
    public static final String DEFAULT_CALENDAR_EN = "World calendar";

    private static final String[] WEEKDAY_LABELS = {"周一", "周二", "周三", "周四", "周五", "周六", "周日"};

    private static final String[] WEEKDAY_LABELS_EN = {"Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"};

    private WorldTimeText() {
    }

    /**
     * Converts one calendar moment to a game second.
     *
     * @param year year, at least 1
     *
     * @param month month, 1 to 12
     *
     * @param day day, 1 to 30
     *
     * @param hour hour, 0 to 23
     *
     * @param minute minute, 0 to 59
     *
     * @param second second, 0 to 59
     *
     * @return game second counted from the epoch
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
     * Full world calendar text, down to the second.
     *
     * @param gameSecond game second, negatives treated as zero
     *
     * @param calendar calendar name, blank uses the default one
     *
     * @return Chinese calendar text
     */
    public static String formatWorldTime(long gameSecond, String calendar) {
        return formatWorldTime0(gameSecond, calendar, true, ContentLanguage.ZH_CN);
    }

    /**
     * World calendar text down to the minute.
     *
     * @param gameSecond game second, negatives treated as zero
     *
     * @param calendar calendar name, blank uses the default one
     *
     * @return Chinese calendar text without seconds
     */
    public static String formatWorldTimeMinute(long gameSecond, String calendar) {
        return formatWorldTime0(gameSecond, calendar, false, ContentLanguage.ZH_CN);
    }

    /**
     * Full world calendar text in the given language.
     *
     * @param gameSecond game second, negatives treated as zero
     *
     * @param calendar calendar name, blank uses the default one
     *
     * @param language world content language
     *
     * @return calendar text in that language
     */
    public static String formatWorldTime(long gameSecond, String calendar, ContentLanguage language) {
        return formatWorldTime0(gameSecond, calendar, true, language);
    }

    /**
     * Calendar text down to the minute in the given language.
     *
     * @param gameSecond game second, negatives treated as zero
     *
     * @param calendar calendar name, blank uses the default one
     *
     * @param language world content language
     *
     * @return calendar text in that language
     */
    public static String formatWorldTimeMinute(long gameSecond, String calendar, ContentLanguage language) {
        return formatWorldTime0(gameSecond, calendar, false, language);
    }

    private static String formatWorldTime0(long gameSecond, String calendar, boolean withSecond,
                                           ContentLanguage language) {
        long normalized = Math.max(0L, gameSecond);
        long sec = normalized % 60;
        long min = (normalized / 60) % 60;
        long hour = (normalized / 3600) % 24;
        long dayOfMonth = (normalized / SECONDS_PER_DAY) % 30 + 1;
        long month = (normalized / SECONDS_PER_MONTH) % 12 + 1;
        long year = normalized / SECONDS_PER_YEAR + 1;
        boolean english = language == ContentLanguage.EN_US;
        String cal = calendar == null || calendar.isBlank()
                ? (english ? DEFAULT_CALENDAR_EN : DEFAULT_CALENDAR)
                : calendar;
        if (english) {
            return withSecond
                    ? String.format("%s, year %04d, month %02d, day %02d, %02d:%02d:%02d",
                    cal, year, month, dayOfMonth, hour, min, sec)
                    : String.format("%s, year %04d, month %02d, day %02d, %02d:%02d",
                    cal, year, month, dayOfMonth, hour, min);
        }
        if (withSecond) {
            return String.format("%s %04d年%02d月%02d日 %02d时%02d分%02d秒", cal, year, month, dayOfMonth, hour, min, sec);
        }
        return String.format("%s %04d年%02d月%02d日 %02d时%02d分", cal, year, month, dayOfMonth, hour, min);
    }

    /**
     * Minute within the hour of a game moment.
     *
     * @param gameSecond game second, negatives normalised by floorMod
     *
     * @return minute of hour, 0 to 59
     */
    public static int minuteOfHour(long gameSecond) {
        return (int) Math.floorMod(gameSecond / 60L, 60L);
    }

    /**
     * Minute within the day of a game moment.
     *
     * @param gameSecond game second, negatives normalised by floorMod
     *
     * @return minute of day, 0 to 1439
     */
    public static int dayMinuteOf(long gameSecond) {
        return (int) Math.floorMod(gameSecond / 60L, 24L * 60L);
    }

    /**
     * Whether two game hours fall on different game days.
     *
     * <p>Drives everything that happens once per game day: character actions and world events.</p>
     *
     * @param fromHour starting game hour
     *
     * @param toHour ending game hour
     *
     * @return true when at least one game day boundary was crossed
     */
    public static boolean crossesDay(long fromHour, long toHour) {
        return Math.floorDiv(fromHour, 24) != Math.floorDiv(toHour, 24);
    }

    /**
     * Day number and time of day, such as {@code 第 3 日·午后}.
     *
     * @param gameHour total game hours
     *
     * @return Chinese day-and-period text
     */
    public static String formatGameTime(long gameHour) {
        return formatGameTime(gameHour, ContentLanguage.ZH_CN);
    }

    /**
     * Day number and time of day in the given language.
     *
     * @param gameHour total game hours
     *
     * @param language world content language
     *
     * @return day-and-period text in that language
     */
    public static String formatGameTime(long gameHour, ContentLanguage language) {
        long day = Math.floorDiv(gameHour, 24) + 1;
        int hourOfDay = (int) Math.floorMod(gameHour, 24);
        if (language == ContentLanguage.EN_US) {
            return "day " + day + " · " + periodText(hourOfDay, language);
        }
        return "第 " + day + " 日·" + periodText(hourOfDay);
    }

    /**
     * Time of day for an hour of the day.
     *
     * @param hourOfDay hour, 0 to 23
     *
     * @return Chinese period text
     */
    public static String periodText(int hourOfDay) {
        return periodText(hourOfDay, ContentLanguage.ZH_CN);
    }

    /**
     * Time of day in the given language.
     *
     * @param hourOfDay hour, 0 to 23
     *
     * @param language world content language
     *
     * @return period text in that language
     */
    public static String periodText(int hourOfDay, ContentLanguage language) {
        int h = Math.floorMod(hourOfDay, 24);
        return language == ContentLanguage.EN_US ? englishPeriod(h) : chinesePeriod(h);
    }

    private static String chinesePeriod(int h) {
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

    private static String englishPeriod(int h) {
        if (h >= 0 && h <= 5) {
            return "deep night";
        }
        if (h >= 6 && h <= 7) {
            return "early morning";
        }
        if (h >= 8 && h <= 11) {
            return "morning";
        }
        if (h >= 12 && h <= 13) {
            return "midday";
        }
        if (h >= 14 && h <= 17) {
            return "afternoon";
        }
        if (h >= 18 && h <= 19) {
            return "dusk";
        }
        if (h >= 20 && h <= 22) {
            return "night";
        }
        return "deep night";
    }

    /**
     * Weekday index of a game moment, 1 = Monday through 7 = Sunday.
     *
     * <p>Game second zero (year 1, month 1, day 1) falls on a Monday.</p>
     *
     * @param gameSecond game second, negatives normalised by floorMod
     *
     * @return weekday, 1 to 7
     */
    public static int weekdayIndex(long gameSecond) {
        long day = Math.floorDiv(gameSecond, SECONDS_PER_DAY);
        return (int) Math.floorMod(day, (long) DAYS_PER_WEEK) + 1;
    }

    /**
     * Weekday name.
     *
     * @param weekday value from {@link #weekdayIndex}, out-of-range values normalised
     *
     * @return Chinese weekday name
     */
    public static String weekdayLabel(int weekday) {
        return WEEKDAY_LABELS[Math.floorMod(weekday - 1, DAYS_PER_WEEK)];
    }

    /**
     * Weekday name in the given language.
     *
     * @param weekday value from {@link #weekdayIndex}, out-of-range values normalised
     *
     * @param language world content language
     *
     * @return weekday name in that language
     */
    public static String weekdayLabel(int weekday, ContentLanguage language) {
        return (language == ContentLanguage.EN_US ? WEEKDAY_LABELS_EN : WEEKDAY_LABELS)[
                Math.floorMod(weekday - 1, DAYS_PER_WEEK)];
    }

    /**
     * Whether a weekday is part of the weekend.
     *
     * @param weekday value from {@link #weekdayIndex}
     *
     * @return true for Saturday and Sunday
     */
    public static boolean isWeekend(int weekday) {
        int w = Math.floorMod(weekday - 1, DAYS_PER_WEEK) + 1;
        return w == 6 || w == 7;
    }

    /**
     * Rate normalisation: null or non-positive values become the default of 24.
     *
     * @param rate stored rate, may be null
     *
     * @return rate, at least 1
     */
    public static int normalizeRate(Integer rate) {
        return rate == null || rate <= 0 ? DEFAULT_RATE : rate;
    }
}
