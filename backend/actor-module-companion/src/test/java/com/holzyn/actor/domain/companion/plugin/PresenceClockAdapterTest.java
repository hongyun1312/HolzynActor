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

package com.holzyn.actor.domain.companion.plugin;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 换日规则与真实时间口径的用例。
 *
 * <p><b>为什么这些用例值得存在</b>：换日判错不会抛异常，只会让「日记按日唯一」这条约束在
 * 某个小时段里要么拒绝写入、要么写出两份；而它每天只在凌晨四点多的那几分钟里显形，
 * 靠人工验证基本等于没有验证。所以把边界（04:59 与 05:00）直接锁进用例。</p>
 */
class PresenceClockAdapterTest {

    private static final ZoneId SHANGHAI = ZoneId.of("Asia/Shanghai");

    private static long millisOf(int month, int day, int hour, int minute) {
        return ZonedDateTime.of(2026, month, day, hour, minute, 0, 0, SHANGHAI)
                .toInstant()
                .toEpochMilli();
    }

    @Test
    @DisplayName("换日前后的同一时刻被切成两天：04:59 属于前一天，05:00 属于当天")
    void rotatesDayAtFiveInTheMorning() {
        PresenceClockAdapter clock = new PresenceClockAdapter(5);

        assertEquals(LocalDate.of(2026, 11, 21), clock.localDayOf("Asia/Shanghai", millisOf(11, 22, 4, 59)),
                "凌晨 04:59 还属于前一天夜里——睡着了写日记应该记在昨天那一页");
        assertEquals(LocalDate.of(2026, 11, 22), clock.localDayOf("Asia/Shanghai", millisOf(11, 22, 5, 0)),
                "05:00 起算新的一天");
    }

    @Test
    @DisplayName("换日时刻可配：0 点换日时 00:01 就是新一天")
    void rotateHourIsConfigurable() {
        PresenceClockAdapter midnight = new PresenceClockAdapter(0);

        assertEquals(LocalDate.of(2026, 11, 22), midnight.localDayOf("Asia/Shanghai", millisOf(11, 22, 0, 1)));
        assertEquals(LocalDate.of(2026, 11, 21), midnight.localDayOf("Asia/Shanghai", millisOf(11, 21, 23, 59)));
    }

    @Test
    @DisplayName("时区参与切日：同一时刻在东京已是 11-22，在上海还是 11-21 夜里")
    void timeZoneShiftsTheDay() {
        PresenceClockAdapter clock = new PresenceClockAdapter(0);
        // 2026-11-21 23:30 上海 = 2026-11-22 00:30 东京
        long instant = millisOf(11, 21, 23, 30);

        assertEquals(LocalDate.of(2026, 11, 21), clock.localDayOf("Asia/Shanghai", instant));
        assertEquals(LocalDate.of(2026, 11, 22), clock.localDayOf("Asia/Tokyo", instant));
    }

    @Test
    @DisplayName("空时区回落服务器时区，非法时区直接拒绝")
    void blankTimeZoneFallsBackAndInvalidOneFails() {
        PresenceClockAdapter clock = new PresenceClockAdapter(5);
        long instant = millisOf(11, 22, 10, 0);

        LocalDate expected = Instant.ofEpochMilli(instant)
                .minus(Duration.ofHours(5))
                .atZone(ZoneId.systemDefault())
                .toLocalDate();
        assertEquals(expected, clock.localDayOf(null, instant));
        assertEquals(expected, clock.localDayOf("   ", instant));

        assertThrows(IllegalArgumentException.class, () -> clock.localDayOf("Mars/Olympus", instant),
                "非法时区必须报错：静默回落会让用户设了时区却按另一套算，且无从排查");
    }

    @Test
    @DisplayName("换日时刻越界在装配期就失败，不等到第一次算日子")
    void rotateHourOutOfRangeRejectedAtConstruction() {
        assertThrows(IllegalArgumentException.class, () -> new PresenceClockAdapter(-1));
        assertThrows(IllegalArgumentException.class, () -> new PresenceClockAdapter(24));
        assertEquals(0, new PresenceClockAdapter(0).dayRotateHour());
        assertEquals(23, new PresenceClockAdapter(23).dayRotateHour());
    }

    @Test
    @DisplayName("nowEpochMilli 返回真实毫秒时钟，单调不回退")
    void nowEpochMilliIsWallClock() {
        PresenceClockAdapter clock = new PresenceClockAdapter(5);

        long before = System.currentTimeMillis();
        long actual = clock.nowEpochMilli();
        long after = System.currentTimeMillis();

        assertTrue(actual >= before && actual <= after,
                "时钟读数应落在调用前后的系统时刻之间：" + before + " / " + actual + " / " + after);
    }

    @Test
    @DisplayName("回放偏移：整域时间一起搬，换日与提示词里的「此刻」都跟着走")
    void offsetShiftsWholeDomain() {
        long offset = 7L * 24 * 3600_000L;
        PresenceClockAdapter clock = new PresenceClockAdapter(5, offset);
        long before = System.currentTimeMillis();

        long actual = clock.nowEpochMilli();

        assertTrue(actual - before >= offset, "读数应至少前移一个偏移量：" + (actual - before) + " vs " + offset);
        assertEquals(offset, clock.offsetMillis());
        assertEquals(0L, new PresenceClockAdapter(5).offsetMillis(), "默认不偏移");
    }
}
