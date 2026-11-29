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

import com.holzyn.actor.domain.companion.entity.CompanionSchedule;

import java.time.DayOfWeek;
import java.time.LocalDate;

/**
 * 作息表的可计算形态（把实体上的 {@code HH:mm} 字符串解析成分钟数）。
 *
 * <p><b>为什么单独一层</b>：实体的字段要能存用户手写的值，算法需要的是分钟数。直接在每个用到的地方
 * 解析字符串，会出现「有一处解析失败就用默认值、另一处直接抛」的分叉；这一层把解析集中到一处，
 * 非法值在构造时就被拒绝——作息是用户可编辑的，写错必须立刻告诉他，而不是让她按默认作息过一年。</p>
 *
 * <p><b>「休班日」的口径</b>：默认只看周末。节假日（含调休）需要一份年度表，那张表属于日历能力，
 * 由 {@link #offDayResolver} 注入；没有注入时退化为「周末即休班」，不会因为缺表而算错相位。</p>
 */
public final class CompanionScheduleSpec {

    /** 一天的分钟数。 */
    static final int DAY_MINUTES = 24 * 60;

    /** 中午 12 点（入睡时刻过了午夜要加一天的分界线）。 */
    static final int NOON_MINUTES = 12 * 60;

    private final int weekdayWake;
    private final int weekdaySleep;
    private final int weekendWake;
    private final int weekendSleep;
    private final OffDayResolver offDayResolver;

    /**
     * 构造作息。
     *
     * @param weekdayWake 工作日起床（HH:mm）
     *
     * @param weekdaySleep 工作日入睡（HH:mm）
     *
     * @param weekendWake 周末起床（HH:mm）
     *
     * @param weekendSleep 周末入睡（HH:mm）
     *
     * @param offDayResolver 休班日判定（可空＝只看周末）
     */
    public CompanionScheduleSpec(String weekdayWake, String weekdaySleep, String weekendWake, String weekendSleep,
                                 OffDayResolver offDayResolver) {
        this.weekdayWake = parse(weekdayWake, "工作日起床");
        this.weekdaySleep = parse(weekdaySleep, "工作日入睡");
        this.weekendWake = parse(weekendWake, "周末起床");
        this.weekendSleep = parse(weekendSleep, "周末入睡");
        this.offDayResolver = offDayResolver;
    }

    /**
     * 由作息实体构造（实体的字段可能为空，空按默认值）。
     *
     * @param schedule 作息实体（非空）
     *
     * @param offDayResolver 休班日判定（可空）
     *
     * @return 可计算作息
     */
    public static CompanionScheduleSpec from(CompanionSchedule schedule, OffDayResolver offDayResolver) {
        return new CompanionScheduleSpec(
                schedule.getWeekdayWake(), schedule.getWeekdaySleep(),
                schedule.getWeekendWake(), schedule.getWeekendSleep(), offDayResolver);
    }

    /**
     * 某天是否休班。
     *
     * @param date 日期（非空）
     *
     * @return true=休班（周末或节假日）
     */
    public boolean isOffDay(LocalDate date) {
        if (offDayResolver != null) {
            Boolean resolved = offDayResolver.isOffDay(date);
            if (resolved != null) {
                return resolved;
            }
        }
        DayOfWeek day = date.getDayOfWeek();
        return day == DayOfWeek.SATURDAY || day == DayOfWeek.SUNDAY;
    }

    /**
     * 某天的起床时刻（当天 0 点为起点的分钟数）。
     *
     * @param date 日期
     *
     * @return 分钟数
     */
    public int wakeMinutesOf(LocalDate date) {
        return isOffDay(date) ? weekendWake : weekdayWake;
    }

    /**
     * 某天的入睡时刻（以当天 0 点为起点的分钟数；过了午夜会超过 1440）。
     *
     * <p><b>看的是「第二天休不休」</b>：周五夜里按周末作息晚睡，周日夜里按工作日起早。
     * 这条判反了，她会在周日夜里精神抖擞、周一早上叫不醒。</p>
     *
     * @param date 日期
     *
     * @return 分钟数（可能 &gt; 1440）
     */
    public int sleepMinutesOf(LocalDate date) {
        LocalDate next = date.plusDays(1);
        int minutes = isOffDay(next) ? weekendSleep : weekdaySleep;
        return minutes < NOON_MINUTES ? minutes + DAY_MINUTES : minutes;
    }

    /** 起床时刻的展示文本（用于提示词）。 */
    String wakeText(LocalDate date) {
        return format(wakeMinutesOf(date));
    }

    /** 入睡时刻的展示文本（去掉跨夜的 +1440）。 */
    String sleepText(LocalDate date) {
        return format(sleepMinutesOf(date) % DAY_MINUTES);
    }

    /**
     * 解析 {@code HH:mm}。
     *
     * @param value 文本
     *
     * @param field 字段名（报错用）
     *
     * @return 分钟数（0–1439）
     *
     * @throws IllegalArgumentException 格式非法或越界
     */
    public static int parse(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " 不能为空（格式 HH:mm）");
        }
        String text = value.trim();
        java.util.regex.Matcher matcher = java.util.regex.Pattern.compile("^(\\d{1,2})[:：](\\d{2})$").matcher(text);
        if (!matcher.matches()) {
            throw new IllegalArgumentException(field + " 格式必须是 HH:mm，实际=" + value);
        }
        int hour = Integer.parseInt(matcher.group(1));
        int minute = Integer.parseInt(matcher.group(2));
        if (hour > 23 || minute > 59) {
            throw new IllegalArgumentException(field + " 越界：小时 0–23、分钟 0–59，实际=" + value);
        }
        return hour * 60 + minute;
    }

    /** 分钟数格式化为 {@code HH:mm}。 */
    static String format(int minutes) {
        int normalized = Math.floorMod(minutes, DAY_MINUTES);
        return String.format("%02d:%02d", normalized / 60, normalized % 60);
    }

    /**
     * 休班日判定扩展（节假日/调休表）。
     *
     * <p>返回 {@code null} 表示"这张表没有这一天的数据"，由作息自己按周末判断——
     * 这与"这一天是工作日"是两件事，用返回值区分，避免缺表时把节假日当成上班日。</p>
     */
    @FunctionalInterface
    public interface OffDayResolver {

        /**
         * 判断某天是否休班。
         *
         * @param date 日期
         *
         * @return true=休班 / false=上班 / null=无数据（按周末判断）
         */
        Boolean isOffDay(LocalDate date);
    }
}
