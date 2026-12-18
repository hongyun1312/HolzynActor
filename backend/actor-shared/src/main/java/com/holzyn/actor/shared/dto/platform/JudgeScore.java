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

package com.holzyn.actor.shared.dto.platform;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 一次 Judge 评分的结果（P136 {@code JudgePort#score} 的返回值）。
 *
 * <p><b>为什么解析结果要进契约</b>：judge 的原始输出是一段自由文本（模型偶尔会加代码围栏、
 * 截断、把键写成无引号）。把「原文」交给调用方等于把解析规则复制到每个消费方，而解析规则
 * 恰恰是评分口径的一部分（分数钳制到 1–5、缺失维不回填）——口径必须只有一份，住在提供方。</p>
 *
 * <p><b>为什么字段是 Map</b>：逐维分数/理由的键集随评分 rubric 演进（当前五维），
 * 钉成定长字段等于每次调 rubric 都改契约。{@code Map<String,Integer>} 不是契约禁则里的
 * {@code Map<String,Object>}——值的类型是确定的，消费方不需要强转。</p>
 *
 * @param scores 逐维分数（仅合法维键，已钳制到 1–5；解析失败为空 Map）
 *
 * @param reasons 逐维理由（可空／空 Map）
 *
 * @param summary 一句话总评（可空）
 *
 * @param raw 模型原始输出全文（回放／审计用）
 */
public record JudgeScore(Map<String, Integer> scores, Map<String, String> reasons,
                         String summary, String raw) {

    /** 空结果（解析失败／无输出时的确定值，避免调用方各自造 null）。 */
    public static final JudgeScore EMPTY = new JudgeScore(Map.of(), Map.of(), null, null);

    /** 紧凑构造：集合字段归一成不可变副本，避免调用方把结果当可变容器改。 */
    public JudgeScore {
        scores = scores == null ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(scores));
        reasons = reasons == null ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(reasons));
    }

    /**
     * 总分：出现维度均值 ×10 取整（1–50；无维度=0）。
     *
     * <p>口径与 legacy 的 {@code JudgeScoreParse.JudgeResult#total()} 逐位一致：
     * 缺失维<b>不回填</b>，因此「只评了两维」与「五维全是 1」不会得到同一个总分。</p>
     *
     * @return 总分
     */
    public int total() {
        if (scores.isEmpty()) {
            return 0;
        }
        double sum = 0;
        for (int s : scores.values()) {
            sum += s;
        }
        return (int) Math.round(sum / scores.size() * 10.0);
    }
}
