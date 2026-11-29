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

package com.holzyn.actor.domain.companion.chat;

/**
 * 对话上下文的压缩参数（触发水位、保留的近期消息条数、空闲多久算"很久没聊"）。
 *
 * <p><b>为什么窗口大小要配置而不是问模型</b>：模型目录里的 {@code contextWindow} 允许为空
 * （本地自建网关普遍不报），拿不到就无从算比例。这里给一个保守的窗口值，再由用户按实际线路改，
 * 比在代码里假定"所有模型都是 128k"安全——那个假定一旦偏大，压缩永远不触发，最后是请求超限。</p>
 *
 * <p><b>为什么阈值按实测输入 token 算</b>：网关每次调用都会带回 {@code promptTokens}，
 * 那是这一轮真正发出去的规模；用字符数折算会把中英文混排估错三成以上，40% 的水位就形同虚设。</p>
 *
 * @param windowTokens 模型上下文窗口（token）
 *
 * @param thresholdRatio 触发压缩的占比（0–1，默认 0.4）
 *
 * @param keepTail 压缩后原样保留的最近消息条数
 *
 * @param idleHours 空闲多少小时后，下一次对话先压缩（0=不按空闲触发）
 *
 * @param minSpanMessages 至少要压掉多少条才值得压（太少时摘要比原文还贵）
 */
public record CompanionContextSettings(int windowTokens,
                                       double thresholdRatio,
                                       int keepTail,
                                       int idleHours,
                                       int minSpanMessages) {

    /** 窗口下限：再小的窗口连设定卡与记忆都放不下。 */
    public static final int MIN_WINDOW_TOKENS = 8_000;

    /** 窗口上限：防止把单位写成 1（那会让每轮都压缩）。 */
    public static final int MAX_WINDOW_TOKENS = 1_000_000;

    /** 默认窗口：按常见 64k 线路取值，偏保守。 */
    public static final int DEFAULT_WINDOW_TOKENS = 64_000;

    /** 默认水位：四成。 */
    public static final double DEFAULT_THRESHOLD_RATIO = 0.4;

    /** 默认保留尾部条数。 */
    public static final int DEFAULT_KEEP_TAIL = 12;

    /** 默认空闲阈值（小时）：隔夜再聊，先把昨天的事压成一段。 */
    public static final int DEFAULT_IDLE_HOURS = 8;

    /** 默认最小压缩跨度。 */
    public static final int DEFAULT_MIN_SPAN_MESSAGES = 6;

    /**
     * 校验并构造。
     *
     * @param windowTokens 模型上下文窗口（token）
     *
     * @param thresholdRatio 触发压缩的占比
     *
     * @param keepTail 压缩后原样保留的最近消息条数
     *
     * @param idleHours 空闲触发小时数
     *
     * @param minSpanMessages 最小压缩跨度
     *
     * @throws IllegalArgumentException 参数越界
     */
    public CompanionContextSettings {
        if (windowTokens < MIN_WINDOW_TOKENS || windowTokens > MAX_WINDOW_TOKENS) {
            throw new IllegalArgumentException("holzyn.actor.companion.context.window-tokens 必须在 "
                    + MIN_WINDOW_TOKENS + "–" + MAX_WINDOW_TOKENS + " 之间，实际=" + windowTokens);
        }
        if (thresholdRatio < 0.1 || thresholdRatio > 0.9) {
            throw new IllegalArgumentException("holzyn.actor.companion.context.threshold-ratio 必须在 0.1–0.9 之间，实际="
                    + thresholdRatio);
        }
        if (keepTail < 2 || keepTail > 100) {
            throw new IllegalArgumentException("holzyn.actor.companion.context.keep-tail 必须在 2–100 之间，实际=" + keepTail);
        }
        if (idleHours < 0 || idleHours > 24 * 30) {
            throw new IllegalArgumentException("holzyn.actor.companion.context.idle-hours 必须在 0–720 之间，实际=" + idleHours);
        }
        if (minSpanMessages < 2 || minSpanMessages > 200) {
            throw new IllegalArgumentException("holzyn.actor.companion.context.min-span-messages 必须在 2–200 之间，实际="
                    + minSpanMessages);
        }
    }

    /**
     * 触发压缩的 token 水位。
     *
     * @return 水位（token）
     */
    public int thresholdTokens() {
        return (int) Math.round(windowTokens * thresholdRatio);
    }
}
