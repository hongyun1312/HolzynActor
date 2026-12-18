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
 * 评分判定的结果（P116）。
 *
 * <p><b>为什么同时给 {@code level} 与 {@code score}</b>：调用方要的是「档位」（注意力 1–3 档、
 * 证据强度 0–3 档），判定层给的是原始评分（0–10）+ 档位映射。只给档位，调用方无法在不改契约的
 * 情况下调整分档；只给评分，每个调用方都要把「几分算第几档」再抄一遍——这套映射是判定层的
 * 场景配置，抄出去就会漂移。</p>
 *
 * @param enabled 该场景本次是否启用
 *
 * @param adopted 结论是否可采纳
 *
 * @param level 档位（{@code adopted=false} 时可空）
 *
 * @param score 原始评分（可空=该题不给分或未采纳）
 */
public record ScoreVerdictView(boolean enabled, boolean adopted, Integer level, Double score) {

    /**
     * 未启用。
     *
     * @return 未启用结果
     */
    public static ScoreVerdictView disabled() {
        return new ScoreVerdictView(false, false, null, null);
    }

    /**
     * 已启用但未采纳。
     *
     * @return 未采纳结果
     */
    public static ScoreVerdictView rejected() {
        return new ScoreVerdictView(true, false, null, null);
    }
}
