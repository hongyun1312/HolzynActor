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

package com.holzyn.actor.shared.dto.decision;

/**
 * 布尔判定的结果（P116）。
 *
 * <p><b>{@code enabled} 与 {@code adopted} 是两个不同的问题</b>：前者是「这个场景这次开没开」，
 * 后者是「开了、问了、模型给了可用答案」。调用方对二者的处置是相反的——未启用时按程序化兜底
 * （省一次 AI），已启用但未采纳时按「模型没把握」兜底（可能升更强的模型）。压成一个
 * {@code boolean} 会让「关闭的场景」与「失败的场景」在日志里永远分不开。</p>
 *
 * <p><b>{@code pTrue} 可空</b>：只有逆概率采样会给出真实概率，argmax 采样下它没有意义，
 * 硬塞 1.0/0.0 会让「概率」在统计里变成假数据。</p>
 *
 * <p><b>{@code top1Prob} 与 {@code pTrue} 不是一回事</b>：前者是「模型有多自信」（最大概率质量），
 * 后者是「判 true 的概率」。调用方拿前者做置信度加权（如心动强度），拿后者做采样回执。</p>
 *
 * @param enabled 该场景本次是否启用
 *
 * @param adopted 结论是否可采纳（false=未采纳/升级/失败）
 *
 * @param value 判定值（{@code adopted=false} 时可空）
 *
 * @param pTrue 判 true 的概率（可空=该采样模式不给概率）
 *
 * @param top1Prob 模型置信度（可空=未记录）
 */
public record BooleanVerdictView(boolean enabled, boolean adopted, Boolean value, Double pTrue,
                                 Double top1Prob) {

    /**
     * 未启用（调用方按程序化兜底，不产生 AI 调用）。
     *
     * @return 未启用结果
     */
    public static BooleanVerdictView disabled() {
        return new BooleanVerdictView(false, false, null, null, null);
    }

    /**
     * 已启用但未采纳（升级/解析失败/超时）。
     *
     * @return 未采纳结果
     */
    public static BooleanVerdictView rejected() {
        return new BooleanVerdictView(true, false, null, null, null);
    }
}
