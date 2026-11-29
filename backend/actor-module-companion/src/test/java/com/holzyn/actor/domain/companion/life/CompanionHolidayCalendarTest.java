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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 法定节假日表：决定"明天上不上班"，进而决定今晚几点睡。
 *
 * <p>断言建立在实际发布的资源文件上（{@code holidays/cn-2026.json}）：调休日必须能被认出来，
 * 否则她会把放假的那天当工作日早起。</p>
 */
class CompanionHolidayCalendarTest {

    private final CompanionHolidayCalendar calendar = CompanionHolidayCalendar.loading(2026, 2027);

    @Test
    @DisplayName("国庆节是假日、元旦调休上班日是工作日")
    void holidayAndMakeUpWorkday() {
        assertEquals(Boolean.TRUE, calendar.isOffDay(LocalDate.of(2026, 10, 1)));
        assertEquals(Boolean.FALSE, calendar.isOffDay(LocalDate.of(2026, 1, 4)));
        assertEquals("国庆节", calendar.labelOf(LocalDate.of(2026, 10, 1)));
        assertTrue(calendar.labelOf(LocalDate.of(2026, 1, 4)).contains("调休上班"));
    }

    @Test
    @DisplayName("表里没有的日期返回 null：交给作息按周末判断，而不是默认「上班」")
    void unspecifiedDayIsUnknown() {
        assertNull(calendar.isOffDay(LocalDate.of(2026, 6, 17)));
    }

    @Test
    @DisplayName("跨年：2027 年的元旦也能判断")
    void nextYearLoaded() {
        assertEquals(Boolean.TRUE, calendar.isOffDay(LocalDate.of(2027, 1, 1)));
        assertTrue(calendar.loadedYears().contains(2027));
    }

    @Test
    @DisplayName("没有年度表的年份退化为空表（按周末判断），不抛异常")
    void missingYearDegrades() {
        CompanionHolidayCalendar empty = CompanionHolidayCalendar.loading(1999);
        assertNull(empty.isOffDay(LocalDate.of(1999, 10, 1)));
        assertTrue(empty.loadedYears().isEmpty());
    }

    @Test
    @DisplayName("周末或假日：无表数据时按星期几（周六周日）")
    void weekendOrHolidayFallsBackToWeekday() {
        assertTrue(calendar.isWeekendOrHoliday(LocalDate.of(2026, 11, 21)));
        assertFalse(calendar.isWeekendOrHoliday(LocalDate.of(2026, 11, 18)));
    }
}
