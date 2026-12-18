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

package com.holzyn.actor.shared.dto.growth;


/**
 * 硬门控裁决（P121 成长合规）。
 *
 * <p><b>它是什么</b>：护栏问「这个决策/这句话能不能放行」，答案是「拦不拦 + 为什么」。
 * 成长侧原本用嵌套 record {@code GrowthGuardService.DecisionGuardResult(blocked, reason)}
 * 回答，本视图就是它的跨构件投影。</p>
 *
 * <p><b>为什么 {@code reason} 可空</b>：放行时没有理由可说，硬塞空串会让日志里出现
 * 「拦截原因=（空）」这种没法区分的记录。</p>
 *
 * @param blocked true=拦截（调用方走程序化兜底）
 *
 * @param reason 拦截原因（放行时 {@code null}）
 */
public record GuardVerdictView(boolean blocked, String reason) {

    /** 放行。 */
    public static final GuardVerdictView PASS = new GuardVerdictView(false, null);
}
