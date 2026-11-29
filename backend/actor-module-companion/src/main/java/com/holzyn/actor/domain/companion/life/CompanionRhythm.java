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

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZonedDateTime;

/**
 * 作息相位推导（纯函数）。
 *
 * <p><b>四态怎么分</b>：一天被切成「睡着 / 刚醒 / 醒着 / 快睡了」。判定只看<b>本地时刻</b>与
 * <b>当天的作息表</b>——起床后 40 分钟内是 {@link CompanionPhase#WAKING}；离入睡不足 60 分钟是
 * {@link CompanionPhase#SLEEPY}；入睡之后到次日醒来之前是 {@link CompanionPhase#ASLEEP}；其余是
 * {@link CompanionPhase#AWAKE}。</p>
 *
 * <p><b>为什么「被吵醒」不是第五态</b>：被吵醒只改变语气（迷糊、慢、可能说"让我再睡会"），
 * 不改变"她在睡觉"这个事实。把它并进相位，会让「现在能不能主动找她」这类判断把"被吵醒"算成清醒，
 * 于是夜里开始发消息。因此相位仍是 {@code ASLEEP}，另由 {@link CompanionPresence#woken()} 标记。</p>
 *
 * <p><b>为什么凌晨要先 +1440</b>：入睡时刻可能是 00:30，也就是"今天的第 1470 分钟"。不先换算，
 * 跨午夜的判断会把 00:10 判成"醒着"——她明明刚睡下。</p>
 */
public final class CompanionRhythm {

    /** 刚起床的窗口（分钟）。 */
    public static final int WAKING_WINDOW_MINUTES = 40;

    /** 入睡前的困倦窗口（分钟）。 */
    public static final int SLEEPY_WINDOW_MINUTES = 60;

    /** 被吵醒后仍算迷糊的窗口（分钟）。 */
    public static final int WOKEN_WINDOW_MINUTES = 25;

    private CompanionRhythm() {
    }

    /**
     * 推导「此刻」她处于什么相位。
     *
     * @param spec 作息（非空）
     *
     * @param now 她的本地时间（非空）
     *
     * @param wokenAt 最近一次被吵醒的时刻（可空）
     *
     * @return 相位与可直接进提示词的描述（非空）
     */
    public static CompanionPresence presenceOf(CompanionScheduleSpec spec, ZonedDateTime now, Instant wokenAt) {
        LocalDate today = now.toLocalDate();
        LocalDate yesterday = today.minusDays(1);
        int minutes = now.getHour() * 60 + now.getMinute();
        int wake = spec.wakeMinutesOf(today);
        int sleep = spec.sleepMinutesOf(today);
        int previousSleep = spec.sleepMinutesOf(yesterday) - CompanionScheduleSpec.DAY_MINUTES;

        CompanionPhase phase;
        LocalDate sleepDay;
        LocalDate wakeDay;
        if (minutes < wake && minutes >= previousSleep) {
            // 还在昨晚那一觉里（入睡时刻可能在午夜之前，所以 previousSleep 可能为负）
            phase = CompanionPhase.ASLEEP;
            sleepDay = yesterday;
            wakeDay = today;
        } else if (minutes >= sleep) {
            // 已经到了今晚的入睡时刻（入睡在午夜之前时才会命中这一支）
            phase = CompanionPhase.ASLEEP;
            sleepDay = today;
            wakeDay = today.plusDays(1);
        } else if (minutes < wake) {
            // 凌晨、还没到起床时刻，且已过了昨晚的入睡点：离睡觉很近就算困
            phase = previousSleep - minutes <= SLEEPY_WINDOW_MINUTES ? CompanionPhase.SLEEPY : CompanionPhase.AWAKE;
            sleepDay = yesterday;
            wakeDay = today;
        } else if (minutes < wake + WAKING_WINDOW_MINUTES) {
            phase = CompanionPhase.WAKING;
            sleepDay = today;
            wakeDay = today;
        } else if (minutes >= sleep - SLEEPY_WINDOW_MINUTES) {
            phase = CompanionPhase.SLEEPY;
            sleepDay = today;
            wakeDay = today.plusDays(1);
        } else {
            phase = CompanionPhase.AWAKE;
            sleepDay = today;
            wakeDay = today;
        }

        boolean woken = phase == CompanionPhase.ASLEEP && wokenAt != null
                && !wokenAt.isAfter(now.toInstant())
                && now.toInstant().isBefore(wokenAt.plusSeconds(WOKEN_WINDOW_MINUTES * 60L));
        return new CompanionPresence(phase, woken, describe(phase, woken, spec, sleepDay, wakeDay));
    }

    /**
     * 生成一句可直接进提示词的中文描述。
     *
     * @param phase 相位
     *
     * @param woken 是否刚被吵醒
     *
     * @param spec 作息
     *
     * @param sleepDay 入睡发生在哪一天
     *
     * @param wakeDay 起床发生在哪一天
     *
     * @return 中文描述
     */
    static String describe(CompanionPhase phase, boolean woken, CompanionScheduleSpec spec,
                           LocalDate sleepDay, LocalDate wakeDay) {
        String sleepAt = spec.sleepText(sleepDay);
        String wakeAt = spec.wakeText(wakeDay);
        String wakeWord = wakeDay.isAfter(sleepDay) ? "明天 " + wakeAt : wakeAt;
        return switch (phase) {
            case ASLEEP -> woken
                    ? "本来在睡觉（" + sleepAt + " 睡的），被消息吵醒了，迷迷糊糊的"
                    : "在睡觉（" + sleepAt + " 睡的，" + wakeWord + " 起）";
            case WAKING -> "刚起床没多久（" + wakeAt + " 起的），还有点迷糊";
            case SLEEPY -> "快到睡觉时间了（平时 " + sleepAt + " 睡），有点困";
            case AWAKE -> "醒着（今天 " + wakeAt + " 起的，打算 " + sleepAt + " 睡）";
        };
    }
}
