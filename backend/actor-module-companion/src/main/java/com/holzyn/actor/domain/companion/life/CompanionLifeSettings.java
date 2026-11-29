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

/**
 * 个人层节拍参数（节拍间隔、离线结算上限、心情基线、自己的时间与日记开关）。
 *
 * <p><b>为什么这些值集中在一个 record 里而不是散在 {@code @Value} 上</b>：它们彼此有约束——
 * 节拍间隔必须小于"离线判定"的粒度，否则每次启动都会被判成离线；离线事件上限必须 ≥3，否则
 * 「她几点睡的、几点醒的」都放不下。写在构造器里校验，非法组合在装配期就失败，不会等到某天
 * 用户发现她一天写了七篇日记。</p>
 *
 * <p><b>为什么心情基线也在这一组</b>：它是"正常状态"的定义，和节拍一样属于角色的长期参数，
 * 而不是某一次对话的输入。改它不需要动库，重启即生效。</p>
 */
public record CompanionLifeSettings(long tickIntervalMs,
                                    int maxOfflineEvents,
                                    int maxSettleHours,
                                    int moodBase,
                                    double moodHalfLifeHours,
                                    int selfTimeDailyMax,
                                    boolean diaryEnabled) {

    /** 节拍间隔下限（秒）：再短就变成空转。 */
    public static final long MIN_TICK_MS = 30_000L;

    /** 节拍间隔上限（秒）：再长「刚睡着」这种瞬间会整段错过。 */
    public static final long MAX_TICK_MS = 300_000L;

    /** 离线事件条数下限。 */
    public static final int MIN_OFFLINE_EVENTS = 3;

    /** 离线事件条数上限。 */
    public static final int MAX_OFFLINE_EVENTS = 10;

    /** 离线补算的小时上限（再久远的过去只补最近这一段）。 */
    public static final int MAX_SETTLE_HOURS = 24 * 30;

    /**
     * 校验并构造。
     *
     * @param tickIntervalMs 节拍间隔（毫秒）
     *
     * @param maxOfflineEvents 离线结算条数上限
     *
     * @param maxSettleHours 离线补算的小时上限
     *
     * @param moodBase 心情基线（0–100）
     *
     * @param moodHalfLifeHours 基调半衰期（小时）
     *
     * @param selfTimeDailyMax 每天最多写几条自己的时间笔记
     *
     * @param diaryEnabled 是否自动写日记
     *
     * @throws IllegalArgumentException 参数越界
     */
    public CompanionLifeSettings {
        if (tickIntervalMs < MIN_TICK_MS || tickIntervalMs > MAX_TICK_MS) {
            throw new IllegalArgumentException("holzyn.actor.companion.life.tick-ms 必须在 "
                    + MIN_TICK_MS + "–" + MAX_TICK_MS + " 之间，实际=" + tickIntervalMs);
        }
        if (maxOfflineEvents < MIN_OFFLINE_EVENTS || maxOfflineEvents > MAX_OFFLINE_EVENTS) {
            throw new IllegalArgumentException("holzyn.actor.companion.life.max-offline-events 必须在 "
                    + MIN_OFFLINE_EVENTS + "–" + MAX_OFFLINE_EVENTS + " 之间，实际=" + maxOfflineEvents);
        }
        if (maxSettleHours < 1 || maxSettleHours > MAX_SETTLE_HOURS) {
            throw new IllegalArgumentException("holzyn.actor.companion.life.max-settle-hours 必须在 1–"
                    + MAX_SETTLE_HOURS + " 之间，实际=" + maxSettleHours);
        }
        if (moodBase < 20 || moodBase > 95) {
            throw new IllegalArgumentException("holzyn.actor.companion.life.mood-base 必须在 20–95 之间，实际="
                    + moodBase);
        }
        if (moodHalfLifeHours < 0.5 || moodHalfLifeHours > 72) {
            throw new IllegalArgumentException(
                    "holzyn.actor.companion.life.mood-half-life-hours 必须在 0.5–72 之间，实际="
                            + moodHalfLifeHours);
        }
        if (selfTimeDailyMax < 0 || selfTimeDailyMax > 12) {
            throw new IllegalArgumentException("holzyn.actor.companion.life.self-time.daily-max 必须在 0–12 之间，实际="
                    + selfTimeDailyMax);
        }
    }
}
