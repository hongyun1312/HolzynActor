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

package com.holzyn.actor.domain.companion.bond;

import java.util.List;

/**
 * 关系变化的规则化兜底（模型不可用、超时或输出非法时使用）。
 *
 * <p><b>为什么必须有兜底</b>：判定跑在回复之后，模型偶发失败不该让"这一轮白聊了"——
 * 用户看到的是她回了话，关系却一点没动，而且没有任何解释。规则化版本读不懂空气，
 * 但至少"被夸会开心、被凶会难受"这两件事成立且完全可预测。</p>
 *
 * <p><b>为什么数值这么小</b>：规则命中是二值的（有词/没词），一次给太多会让"刷词"变成最快的
 * 养成路径——用户只要每轮打一句"你真棒"，三天就能到知己。模型判定可以给到 +4，
 * 因为它看的是整段对话的走向；规则只给 +1、−2，靠时间累积而不是靠重复关键词。</p>
 */
public final class CompanionBondRules {

    /** 被夸/被谢/被关心时的亲密度增量。 */
    static final int WARM_INTIMACY = 1;

    /** 被凶/被骂时的亲密度增量。 */
    static final int COLD_INTIMACY = -2;

    /** 长倾诉时的默契增量（他愿意讲，说明把她当自己人）。 */
    static final int SHARE_RAPPORT = 1;

    /** 长倾诉的字数门槛。 */
    static final int SHARE_CHARS = 40;

    /** 正向词表（出现任一即算被暖到）。 */
    private static final List<String> WARM_WORDS = List.of(
            "谢谢", "谢了", "辛苦了", "真好", "好可爱", "喜欢你", "想你了", "晚安",
            "别累着", "早点睡", "吃饭了吗", "注意身体", "心疼", "抱抱", "乖");

    /** 负向词表（出现任一即算被凶到）。 */
    private static final List<String> COLD_WORDS = List.of(
            "烦死了", "闭嘴", "滚", "别烦我", "讨厌你", "不想理你", "你怎么这么",
            "没用", "笨死了", "无聊");

    private CompanionBondRules() {
    }

    /**
     * 规则化判定一轮的用户输入。
     *
     * @param userText 用户这一轮说的话（可空）
     *
     * @return 判定结果（非空；无变化时两项都是 0）
     */
    public static Verdict judge(String userText) {
        String text = userText == null ? "" : userText.trim();
        if (text.isEmpty()) {
            return Verdict.NONE;
        }
        boolean cold = WARM_WORDS.stream().noneMatch(text::contains)
                && COLD_WORDS.stream().anyMatch(text::contains);
        if (cold) {
            return new Verdict(COLD_INTIMACY, 0, "被凶了一下，有点难受");
        }
        boolean warm = WARM_WORDS.stream().anyMatch(text::contains);
        int rapport = text.length() >= SHARE_CHARS ? SHARE_RAPPORT : 0;
        if (!warm && rapport == 0) {
            return Verdict.NONE;
        }
        return new Verdict(warm ? WARM_INTIMACY : 0, rapport,
                warm ? "他这句话让人心里软了一下" : "他愿意跟我说这些");
    }

    /**
     * 一次规则判定的结果。
     *
     * @param intimacyDelta 亲密度增量
     *
     * @param rapportDelta  默契增量
     *
     * @param reason        她心里的一句话
     */
    public record Verdict(int intimacyDelta, int rapportDelta, String reason) {

        /** 无变化。 */
        public static final Verdict NONE = new Verdict(0, 0, "");

        /**
         * 是否有变化。
         *
         * @return true = 至少有一项不为 0
         */
        public boolean changed() {
            return intimacyDelta != 0 || rapportDelta != 0;
        }
    }
}
