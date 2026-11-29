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

package com.holzyn.actor.domain.companion.rhythm;

import com.holzyn.actor.shared.util.CompanionPhase;

/**
 * 陪伴节奏器：把「她写好的话」换算成「等多久再发出去」。
 *
 * <p><b>它只调度时机，不改变内容</b>：节奏器不改 prompt、不额外调模型，只决定一条已经生成好的
 * 文本要等多久才出现在对方屏幕上。这是成本最低、体验收益最高的一块——同一句话，立刻弹出来
 * 像机器人，按字数等一会儿像人。</p>
 *
 * <p><b>为什么随机数由调用方传入</b>：本类是纯函数。把随机源留在外面，测试才能断言「同一段文本、
 * 同一相位、同样的抖动，算出来的时长完全一致」；否则每次跑测试都在和随机数对抗，只能断言区间，
 * 而区间断言抓不到「倍率乘错位置」这类真正会露馅的错。</p>
 *
 * <p><b>计算式</b>（与参考实现同口径）：</p>
 * <pre>
 * typingMs = clamp(len / cps * 1000 * (1 ± jitter), min, max)
 * delayMs  = clamp(typingMs * phaseMultiplier * (busy ? busyMultiplier : 1), min, maxDelayMs)
 * </pre>
 * <p>相位倍率：{@code awake=1.0}、{@code waking=1.4}、{@code sleepy=1.6}、{@code asleep=asleepMultiplier}。</p>
 */
public final class PresencePacer {

    /** 各相位对打字时长的倍率（睡着时用配置值，其余固定）。 */
    private static final double MULTIPLIER_WAKING = 1.4;

    /** 睡前困倦时的倍率。 */
    private static final double MULTIPLIER_SLEEPY = 1.6;

    private final CompanionRhythmSettings settings;

    /**
     * 构造节奏器。
     *
     * @param settings 节奏参数（非空）
     */
    public PresencePacer(CompanionRhythmSettings settings) {
        if (settings == null) {
            throw new IllegalArgumentException("节奏参数不能为空");
        }
        this.settings = settings;
    }

    /**
     * 一条消息的「正在输入」时长。
     *
     * @param charCount 字符数（按码点计，emoji 算一个）
     *
     * @param roll 随机数（0–1，用于抖动；传 0.5 表示不抖动）
     *
     * @return 毫秒（落在 {@code [typingMinMs, typingMaxMs]}）
     */
    public long typingMs(int charCount, double roll) {
        int chars = Math.max(0, charCount);
        double base = chars / settings.typingCps() * 1000.0;
        double jitter = 1.0 + clampRoll(roll) * 2.0 * settings.preSendJitterRatio() - settings.preSendJitterRatio();
        double value = base * jitter;
        return Math.round(clamp(value, settings.typingMinMs(), settings.typingMaxMs()));
    }

    /**
     * 一条消息实际要等多久（含相位与「在忙」倍率）。
     *
     * @param charCount 字符数
     *
     * @param phase 当前作息相位（非空）
     *
     * @param busy 是否正在「自己的时间」里（写笔记、整理记忆）
     *
     * @param roll 随机数（0–1）
     *
     * @return 毫秒（落在 {@code [typingMinMs, maxDelayMs]}）
     */
    public long delayMs(int charCount, CompanionPhase phase, boolean busy, double roll) {
        double value = typingMs(charCount, roll) * multiplierOf(phase) * (busy ? settings.busyMultiplier() : 1.0);
        return Math.round(clamp(value, settings.typingMinMs(), settings.maxDelayMs()));
    }

    /**
     * 分段之间的停顿（一行一条，条与条之间停一下）。
     *
     * @param roll 随机数（0–1）
     *
     * @return 毫秒（落在 {@code [segmentPauseMinMs, segmentPauseMaxMs]}）
     */
    public long segmentPauseMs(double roll) {
        double span = settings.segmentPauseMaxMs() - settings.segmentPauseMinMs();
        return Math.round(settings.segmentPauseMinMs() + clampRoll(roll) * span);
    }

    /**
     * 某相位对打字时长的倍率。
     *
     * @param phase 相位（非空；未知回退 1.0）
     *
     * @return 倍率
     */
    public double multiplierOf(CompanionPhase phase) {
        if (phase == null) {
            return 1.0;
        }
        return switch (phase) {
            case ASLEEP -> settings.asleepMultiplier();
            case WAKING -> MULTIPLIER_WAKING;
            case SLEEPY -> MULTIPLIER_SLEEPY;
            case AWAKE -> 1.0;
        };
    }

    /** 按码点数字符（emoji 与组合字符算一个，避免"表情算三倍时长"）。 */
    public static int charCount(String text) {
        if (text == null || text.isEmpty()) {
            return 0;
        }
        return text.codePointCount(0, text.length());
    }

    private static double clampRoll(double roll) {
        if (Double.isNaN(roll)) {
            return 0.5;
        }
        return Math.max(0.0, Math.min(1.0, roll));
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }
}
