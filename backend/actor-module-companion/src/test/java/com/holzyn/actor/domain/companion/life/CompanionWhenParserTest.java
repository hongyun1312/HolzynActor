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

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 「明早八点」这类说法的解析：认对了才谈得上提醒，认错了就是半夜吵人。
 *
 * <p>断言里刻意区分"没提日期的时间顺延"与"提了日期不存在的时刻"：前者是人的理解方式，
 * 后者应当直接放弃。</p>
 */
class CompanionWhenParserTest {

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    private static ZonedDateTime at(int year, int month, int day, int hour, int minute) {
        return LocalDateTime.of(year, month, day, hour, minute).atZone(ZONE);
    }

    @Test
    @DisplayName("相对时间：30 分钟后 / 2 小时后")
    void relativeTime() {
        ZonedDateTime now = at(2026, 11, 22, 15, 0);
        assertEquals(LocalDateTime.of(2026, 11, 22, 15, 30),
                CompanionWhenParser.parse("30 分钟后提醒我", now).orElseThrow());
        assertEquals(LocalDateTime.of(2026, 11, 22, 17, 0),
                CompanionWhenParser.parse("两个小时以后叫我", now).orElseThrow());
        assertEquals(LocalDateTime.of(2026, 11, 22, 15, 30),
                CompanionWhenParser.parse("半小时后叫我", now).orElseThrow());
    }

    @Test
    @DisplayName("明早八点 → 明天 08:00")
    void tomorrowMorning() {
        ZonedDateTime now = at(2026, 11, 22, 21, 0);
        assertEquals(LocalDateTime.of(2026, 11, 23, 8, 0),
                CompanionWhenParser.parse("明早八点叫我", now).orElseThrow());
    }

    @Test
    @DisplayName("只说「八点」且已经过点：顺延到明天早上八点")
    void clockTimeRollsToTomorrow() {
        ZonedDateTime now = at(2026, 11, 22, 9, 0);
        assertEquals(LocalDateTime.of(2026, 11, 23, 8, 0),
                CompanionWhenParser.parse("八点提醒我", now).orElseThrow());
    }

    @Test
    @DisplayName("下午三点 / 晚上八点半：12 小时制纠正与「半」")
    void afternoonAndHalf() {
        ZonedDateTime now = at(2026, 11, 22, 9, 0);
        assertEquals(LocalDateTime.of(2026, 11, 22, 15, 0),
                CompanionWhenParser.parse("今天下午三点提醒我", now).orElseThrow());
        assertEquals(LocalDateTime.of(2026, 11, 22, 20, 30),
                CompanionWhenParser.parse("今晚八点半叫我", now).orElseThrow());
    }

    @Test
    @DisplayName("HH:mm 也算：18:45")
    void clockFormat() {
        ZonedDateTime now = at(2026, 11, 22, 9, 0);
        assertEquals(LocalDateTime.of(2026, 11, 22, 18, 45),
                CompanionWhenParser.parse("18:45 提醒我", now).orElseThrow());
    }

    @Test
    @DisplayName("只说明早、没给钟点：按语段取早上八点")
    void morningWordOnly() {
        ZonedDateTime now = at(2026, 11, 22, 22, 0);
        assertEquals(LocalDateTime.of(2026, 11, 23, 8, 0),
                CompanionWhenParser.parse("明早叫我", now).orElseThrow());
    }

    @Test
    @DisplayName("后天下午 + 大后天")
    void dayOffsets() {
        ZonedDateTime now = at(2026, 11, 22, 10, 0);
        assertEquals(LocalDateTime.of(2026, 11, 24, 15, 0),
                CompanionWhenParser.parse("后天下午三点提醒我", now).orElseThrow());
        assertEquals(LocalDateTime.of(2026, 11, 25, 20, 0),
                CompanionWhenParser.parse("大后天晚上八点叫我", now).orElseThrow());
    }

    @Test
    @DisplayName("没有任何时间线索：返回空（宁可不记，也不要猜错时间）")
    void noTimeNoResult() {
        ZonedDateTime now = at(2026, 11, 22, 10, 0);
        assertTrue(CompanionWhenParser.parse("在干嘛呢", now).isEmpty());
        assertTrue(CompanionWhenParser.parse("", now).isEmpty());
        assertTrue(CompanionWhenParser.parse(null, now).isEmpty());
    }

    @Test
    @DisplayName("只说了日期没说钟点：按语段给一个默认时刻（明早 → 08:00）")
    void dayOnlyUsesDefaultHour() {
        ZonedDateTime now = at(2026, 11, 22, 10, 0);
        assertEquals(LocalDateTime.of(2026, 11, 23, 9, 0),
                CompanionWhenParser.parse("明天面试", now).orElseThrow());
    }

    @Test
    @DisplayName("中文数字：八点 / 十二点半 / 两点")
    void chineseNumerals() {
        ZonedDateTime now = at(2026, 11, 22, 6, 0);
        assertEquals(LocalDateTime.of(2026, 11, 22, 8, 0),
                CompanionWhenParser.parse("八点提醒我", now).orElseThrow());
        assertEquals(LocalDateTime.of(2026, 11, 22, 12, 30),
                CompanionWhenParser.parse("中午十二点半叫我", now).orElseThrow());
        assertEquals(LocalDateTime.of(2026, 11, 22, 14, 0),
                CompanionWhenParser.parse("下午两点提醒我", now).orElseThrow());
    }

    @Test
    @DisplayName("日期词识别：明早算明天、今晚算今天")
    void dayWord() {
        assertTrue(CompanionWhenParser.hasDayWord("明早八点"));
        assertTrue(CompanionWhenParser.hasDayWord("今晚八点"));
        assertFalse(CompanionWhenParser.hasDayWord("八点"));
    }

    @Test
    @DisplayName("跨年：12 月 31 日的「明早」落到次年 1 月 1 日")
    void crossYear() {
        ZonedDateTime now = at(2026, 12, 31, 22, 0);
        assertEquals(LocalDate.of(2027, 1, 1),
                CompanionWhenParser.parse("明早八点叫我", now).orElseThrow().toLocalDate());
    }
}
