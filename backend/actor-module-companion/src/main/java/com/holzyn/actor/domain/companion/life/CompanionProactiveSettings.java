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
 * 主动找你与惦记的参数。
 *
 * <p><b>为什么是"概率 + 抑制清单"而不是"打分求和"</b>：打分模型需要为每个信号定权重，权重一变
 * 就要重新解释所有历史行为；概率模型只有"基础概率 × 沉默倍数 + 情绪加成"，调参时用户能直接感觉到
 * 「她找我的频率变了」，而不会出现"某个信号突然压过全部其他信号"。</p>
 *
 * <p><b>为什么上限与基础概率都在这里校验</b>：{@code base-chance} 大于 {@code cap} 会让上限形同虚设，
 * {@code quiet-start == quiet-end} 则表示"没有安静时段"——这两种配置错误都不会报错，只会让她的行为
 * 变得不像人，因此必须在这里拒绝。</p>
 */
public record CompanionProactiveSettings(boolean enabled,
                                         int dailyCap,
                                         double baseChance,
                                         double maxChance,
                                         int rollIntervalMin,
                                         int minSilenceMin,
                                         int quietStartHour,
                                         int quietEndHour,
                                         double noteShareChance) {

    /** 每日上限的允许范围。 */
    public static final int MAX_DAILY_CAP = 20;

    /**
     * 校验并构造。
     *
     * @param enabled 是否允许主动
     *
     * @param dailyCap 每天最多主动几次（含惦记）
     *
     * @param baseChance 基础概率
     *
     * @param maxChance 概率上限
     *
     * @param rollIntervalMin 掷骰间隔（分钟）
     *
     * @param minSilenceMin 距上次对话不足这么久不主动（分钟）
     *
     * @param quietStartHour 安静时段开始（小时，含）
     *
     * @param quietEndHour 安静时段结束（小时，不含）
     *
     * @param noteShareChance 笔记攒下后想分享的额外概率
     *
     * @throws IllegalArgumentException 参数越界
     */
    public CompanionProactiveSettings {
        if (dailyCap < 1 || dailyCap > MAX_DAILY_CAP) {
            throw new IllegalArgumentException("holzyn.actor.companion.proactive.daily-cap 必须在 1–"
                    + MAX_DAILY_CAP + " 之间，实际=" + dailyCap);
        }
        if (baseChance < 0 || baseChance > 1) {
            throw new IllegalArgumentException("holzyn.actor.companion.proactive.base-chance 必须在 0–1 之间，实际="
                    + baseChance);
        }
        if (maxChance < 0.1 || maxChance > 1) {
            throw new IllegalArgumentException("holzyn.actor.companion.proactive.cap 必须在 0.1–1 之间，实际="
                    + maxChance);
        }
        if (baseChance > maxChance) {
            throw new IllegalArgumentException("holzyn.actor.companion.proactive.base-chance（" + baseChance
                    + "）不能大于 cap（" + maxChance + "）：上限会形同虚设");
        }
        if (rollIntervalMin < 5 || rollIntervalMin > 24 * 60) {
            throw new IllegalArgumentException("holzyn.actor.companion.proactive.roll-interval-min 必须在 5–1440 之间，实际="
                    + rollIntervalMin);
        }
        if (minSilenceMin < 0 || minSilenceMin > 24 * 60) {
            throw new IllegalArgumentException(
                    "holzyn.actor.companion.proactive.min-silence-min 必须在 0–1440 之间，实际=" + minSilenceMin);
        }
        if (quietStartHour < 0 || quietStartHour > 23 || quietEndHour < 0 || quietEndHour > 23) {
            throw new IllegalArgumentException("holzyn.actor.companion.proactive.quiet-* 必须是 0–23 的小时，实际="
                    + quietStartHour + "–" + quietEndHour);
        }
        if (noteShareChance < 0 || noteShareChance > 1) {
            throw new IllegalArgumentException(
                    "holzyn.actor.companion.proactive.note-share-chance 必须在 0–1 之间，实际=" + noteShareChance);
        }
    }

    /**
     * 某个本地小时是否落在安静时段（支持跨午夜）。
     *
     * @param hour 本地小时 0–23
     *
     * @return true=安静时段
     */
    public boolean quietAt(int hour) {
        if (quietStartHour == quietEndHour) {
            return false;
        }
        return quietStartHour < quietEndHour
                ? hour >= quietStartHour && hour < quietEndHour
                : hour >= quietStartHour || hour < quietEndHour;
    }
}
