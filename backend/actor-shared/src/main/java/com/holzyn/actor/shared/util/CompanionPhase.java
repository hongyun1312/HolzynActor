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

import com.holzyn.actor.shared.contract.FrozenApi;

import java.util.Locale;
import java.util.Optional;

/**
 * 陪伴角色的作息相位（四态）。
 *
 * <p><b>四态是怎么来的</b>：一天被切成「睡着 / 刚醒 / 醒着 / 快睡了」四段，判定只看<b>本地时刻</b>
 * 与<b>当天的作息表</b>：醒来到起床后 40 分钟内算 {@link #WAKING}；离入睡时刻不足 60 分钟算
 * {@link #SLEEPY}；其余醒着的时间算 {@link #AWAKE}；入睡时刻之后到次日醒来之前算 {@link #ASLEEP}。
 * 入睡时刻取「<b>第二天</b>休不休」——周五晚上按周末的作息晚睡，周日晚上按工作日的作息早睡，
 * 这条判反了会让角色在周日夜里精神抖擞、周一早上叫不醒。</p>
 *
 * <p><b>「被吵醒」为什么不是第五态</b>：被吵醒只改变<b>语气与回复策略</b>（迷糊、慢、可能说"让我再睡会"），
 * 不改变「她在睡觉」这个事实——相位仍是 {@link #ASLEEP}，另由
 * {@link com.holzyn.actor.shared.dto.CompanionStatusView#woken()} 单独标记（被吵醒后的 25 分钟内为真）。
 * 把它并进相位会让「现在能不能主动找她」这类判断把"被吵醒"也算成清醒，夜里就会开始发消息。</p>
 *
 * <p><b>为什么不是 {@code busy}</b>：「在忙」（写笔记、整理记忆）是独立于作息的标志，可与任意相位
 * 同时为真（包括睡着时的"梦里也在想事"这类表现），因此它是状态位，不是相位。</p>
 */
@FrozenApi(since = "1.2.0", owner = "companion", status = FrozenApi.Status.DRAFT,
        note = "落库值见 {@code cmp.companion_state.phase}；四态与窗口参数绑定，改态必须同步改窗口")
public enum CompanionPhase {

    /** 睡着了（含被吵醒的情形，由 {@code woken} 区分）。 */
    ASLEEP("asleep"),

    /** 刚起床（起床后的短窗口内），语气偏迷糊、回复偏慢。 */
    WAKING("waking"),

    /** 醒着，正常作息。 */
    AWAKE("awake"),

    /** 快到睡觉时间了，困倦但还醒着。 */
    SLEEPY("sleepy");

    /** 落库与接口上的取值。 */
    private final String token;

    CompanionPhase(String token) {
        this.token = token;
    }

    /**
     * 落库与接口上的取值。
     *
     * @return 小写取值（{@code asleep} / {@code waking} / {@code awake} / {@code sleepy}）
     */
    public String token() {
        return token;
    }

    /**
     * 按落库取值反查枚举（大小写与首尾空白容忍）。
     *
     * @param token 落库取值（可空）
     *
     * @return 枚举；无法识别时为空
     */
    public static Optional<CompanionPhase> fromToken(String token) {
        if (token == null) {
            return Optional.empty();
        }
        String normalized = token.trim().toLowerCase(Locale.ROOT);
        for (CompanionPhase phase : values()) {
            if (phase.token.equals(normalized)) {
                return Optional.of(phase);
            }
        }
        return Optional.empty();
    }
}
