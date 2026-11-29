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

import com.holzyn.actor.shared.util.CompanionPhase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 作息相位推导：四态边界、「第二天休不休」、跨午夜与「被吵醒」窗口。
 *
 * <p>这些断言之所以要写死时刻，是因为相位判错的后果全都很隐蔽：她会在深夜精神抖擞
 * （入睡时刻看错了当天）、在周一早上叫不醒（周末作息没换回来）、被吵醒之后整夜都在说话
 * （把"被吵醒"当成了清醒）。</p>
 */
class CompanionRhythmTest {

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    /** 工作日 07:30 起、23:30 睡；周末 09:00 起、00:30 睡。 */
    private static final CompanionScheduleSpec SPEC =
            new CompanionScheduleSpec("07:30", "23:30", "09:00", "00:30", null);

    @Test
    @DisplayName("凌晨还在昨晚那一觉里（00:10 还没醒）")
    void earlyMorningIsStillAsleep() {
        CompanionPresence presence = CompanionRhythm.presenceOf(SPEC, at(2026, 11, 23, 0, 10), null);
        assertEquals(CompanionPhase.ASLEEP, presence.phase());
        assertTrue(presence.text().contains("睡觉"), presence.text());
    }

    @Test
    @DisplayName("起床 40 分钟内算刚醒，之后算醒着")
    void wakingWindowIsFortyMinutes() {
        assertEquals(CompanionPhase.WAKING,
                CompanionRhythm.presenceOf(SPEC, at(2026, 11, 23, 7, 59), null).phase());
        assertEquals(CompanionPhase.AWAKE,
                CompanionRhythm.presenceOf(SPEC, at(2026, 11, 23, 8, 20), null).phase());
    }

    @Test
    @DisplayName("入睡前 60 分钟算困了")
    void sleepyWindowIsOneHourBeforeSleep() {
        assertEquals(CompanionPhase.SLEEPY,
                CompanionRhythm.presenceOf(SPEC, at(2026, 11, 23, 22, 40), null).phase());
        assertEquals(CompanionPhase.AWAKE,
                CompanionRhythm.presenceOf(SPEC, at(2026, 11, 23, 22, 20), null).phase());
    }

    @Test
    @DisplayName("过了入睡时刻就算睡下（23:40 → 睡着）")
    void pastSleepTimeIsAsleep() {
        assertEquals(CompanionPhase.ASLEEP,
                CompanionRhythm.presenceOf(SPEC, at(2026, 11, 23, 23, 40), null).phase());
    }

    @Test
    @DisplayName("入睡时刻看「第二天休不休」：周五夜里按周末作息（23:50 只是困，00:10 才是睡前）")
    void fridayNightFollowsWeekendSchedule() {
        // 2026-11-27 是周五，11-28 是周六（休班）→ 入睡 00:30
        assertEquals(CompanionPhase.SLEEPY,
                CompanionRhythm.presenceOf(SPEC, at(2026, 11, 27, 23, 50), null).phase());
        // 周六 00:10：还差 20 分钟到 00:30 → 困了（而不是已经在睡）
        assertEquals(CompanionPhase.SLEEPY,
                CompanionRhythm.presenceOf(SPEC, at(2026, 11, 28, 0, 10), null).phase());
        // 周六 01:00：睡下了
        assertEquals(CompanionPhase.ASLEEP,
                CompanionRhythm.presenceOf(SPEC, at(2026, 11, 28, 1, 0), null).phase());
    }

    @Test
    @DisplayName("周日夜按工作日起睡（23:29 还困着，23:30 整就睡下）")
    void sundayNightFollowsWeekdaySchedule() {
        // 2026-11-29 是周日，11-30 是周一（上班）→ 入睡 23:30
        assertEquals(CompanionPhase.SLEEPY,
                CompanionRhythm.presenceOf(SPEC, at(2026, 11, 29, 23, 29), null).phase());
        assertEquals(CompanionPhase.ASLEEP,
                CompanionRhythm.presenceOf(SPEC, at(2026, 11, 29, 23, 30), null).phase());
    }

    @Test
    @DisplayName("周末起得晚：09:00 才刚起床")
    void weekendWakeIsLater() {
        assertEquals(CompanionPhase.ASLEEP,
                CompanionRhythm.presenceOf(SPEC, at(2026, 11, 28, 8, 0), null).phase());
        assertEquals(CompanionPhase.WAKING,
                CompanionRhythm.presenceOf(SPEC, at(2026, 11, 28, 9, 10), null).phase());
    }

    @Test
    @DisplayName("被吵醒只是标记，不改变「她在睡」这个事实；25 分钟后失效")
    void wokenIsAFlagNotAPhase() {
        ZonedDateTime now = at(2026, 11, 23, 3, 0);
        Instant fresh = now.toInstant().minusSeconds(10 * 60);
        CompanionPresence woken = CompanionRhythm.presenceOf(SPEC, now, fresh);
        assertEquals(CompanionPhase.ASLEEP, woken.phase());
        assertTrue(woken.woken());
        assertTrue(woken.text().contains("吵醒"), woken.text());

        Instant stale = now.toInstant().minusSeconds(30 * 60);
        CompanionPresence notWoken = CompanionRhythm.presenceOf(SPEC, now, stale);
        assertEquals(CompanionPhase.ASLEEP, notWoken.phase());
        assertFalse(notWoken.woken());
    }

    @Test
    @DisplayName("作息文本非法时立刻拒绝（用户手写的值不允许静默变成默认作息）")
    void invalidClockIsRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> new CompanionScheduleSpec("25:00", "23:30", "09:00", "00:30", null));
        assertThrows(IllegalArgumentException.class,
                () -> new CompanionScheduleSpec("7点半", "23:30", "09:00", "00:30", null));
    }

    @Test
    @DisplayName("节假日表返回 null 时按周末判断（缺表不等于「这天要上班」）")
    void missingHolidayDataFallsBackToWeekend() {
        // 11-26（周四）在表里是休班 → 11-25 的入睡时刻看「第二天休不休」→ 按周末 00:30
        CompanionScheduleSpec withCalendar = new CompanionScheduleSpec("07:30", "23:30", "09:00", "00:30",
                date -> date.equals(LocalDate.of(2026, 11, 26)) ? Boolean.TRUE : null);
        assertEquals(CompanionPhase.SLEEPY,
                CompanionRhythm.presenceOf(withCalendar, at(2026, 11, 25, 23, 50), null).phase());
        // 11-26 是休班 → 按周末 09:00 起，08:00 还在睡
        assertEquals(CompanionPhase.ASLEEP,
                CompanionRhythm.presenceOf(withCalendar, at(2026, 11, 26, 8, 0), null).phase());
        // 11-24（周二）表里没有数据 → 按周末判断（工作日）→ 23:40 已睡
        assertEquals(CompanionPhase.ASLEEP,
                CompanionRhythm.presenceOf(withCalendar, at(2026, 11, 24, 23, 40), null).phase());
    }

    private static ZonedDateTime at(int year, int month, int day, int hour, int minute) {
        return ZonedDateTime.of(LocalDateTime.of(year, month, day, hour, minute), ZONE);
    }
}
