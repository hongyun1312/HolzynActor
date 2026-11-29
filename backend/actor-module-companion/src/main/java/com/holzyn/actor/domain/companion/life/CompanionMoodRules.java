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

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 心情变化的规则化判定（模型不可用时的兜底，也是"同一句话至少能被稳定理解"的下限）。
 *
 * <p><b>为什么保留规则</b>：模型判定是"读空气"，会超时、会返回不合法的 JSON、会在没有模型的环境里
 * 完全不可用。心情若因此一动不动，状态条与提示词里的"心情"就成了装饰。规则只看三类最不会误判的信号
 * ——被凶、被夸、他说累——它们在中文里的措辞高度稳定，且误解的代价低。</p>
 *
 * <p><b>为什么规则只作用于用户说的话</b>：她自己的回复由模型生成，用规则去读它等于让规则决定规则；
 * 而用户这句话才是"这段关系里发生了什么"的源头。</p>
 */
public final class CompanionMoodRules {

    /** 负面信号（被凶、被嫌、被推开）。 */
    private static final Pattern NEGATIVE = Pattern.compile(
            "滚|闭嘴|烦死|别烦|讨厌你|不想理|走开|笨死|没用|垃圾|分手|再也不");

    /** 正面信号（被夸、被谢、被惦记）。 */
    private static final Pattern POSITIVE = Pattern.compile(
            "喜欢你|爱你|想你|想你啦|好可爱|真乖|谢谢你|辛苦了|抱抱|亲亲|你最好了|宝贝|乖");

    /** 疲惫信号（他说累，她心疼）。 */
    private static final Pattern TIRED = Pattern.compile("忙|加班|累|没空|困|熬夜|头疼|压力");

    /** 负面时的基调变化。 */
    private static final int NEGATIVE_DELTA = -8;

    /** 正面时的基调变化。 */
    private static final int POSITIVE_DELTA = 6;

    private CompanionMoodRules() {
    }

    /**
     * 规则化判定一句话带来的心情变化。
     *
     * @param userText 用户说的话（可空）
     *
     * @return 判定结果（非空；没有信号时 delta=0 且 dims 为空）
     */
    public static Verdict judge(String userText) {
        String text = userText == null ? "" : userText;
        if (text.isBlank()) {
            return Verdict.NONE;
        }
        if (NEGATIVE.matcher(text).find()) {
            Map<String, Integer> dims = new LinkedHashMap<>();
            dims.put("angry", 12);
            dims.put("sad", 4);
            return new Verdict(NEGATIVE_DELTA, dims, "他说的话有点凶", false);
        }
        if (POSITIVE.matcher(text).find()) {
            Map<String, Integer> dims = new LinkedHashMap<>();
            dims.put("happy", 6);
            dims.put("sweet", 4);
            return new Verdict(POSITIVE_DELTA, dims, "他夸我了", false);
        }
        if (TIRED.matcher(text).find()) {
            Map<String, Integer> dims = new LinkedHashMap<>();
            dims.put("worry", 5);
            dims.put("heartache", 4);
            return new Verdict(0, dims, "他好像很累", false);
        }
        return Verdict.NONE;
    }

    /**
     * 一次心情判定。
     *
     * @param delta 基调变化（已夹在模型/规则的允许范围内）
     *
     * @param dims 瞬态情绪变化
     *
     * @param reason 她心里的一句话
     *
     * @param fromModel 是否由模型判定（false=规则兜底）
     */
    public record Verdict(int delta, Map<String, Integer> dims, String reason, boolean fromModel) {

        /** 无变化。 */
        public static final Verdict NONE = new Verdict(0, Map.of(), "", false);

        public Verdict {
            dims = dims == null ? Map.of() : Map.copyOf(dims);
            reason = reason == null ? "" : reason.trim();
        }

        /**
         * 是否有实际变化。
         *
         * @return true=至少一项非零
         */
        public boolean changed() {
            return delta != 0 || dims.values().stream().anyMatch(v -> v != null && v != 0);
        }
    }
}
