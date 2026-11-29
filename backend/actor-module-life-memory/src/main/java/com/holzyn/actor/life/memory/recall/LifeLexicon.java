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

package com.holzyn.actor.life.memory.recall;

import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 生活记忆的小词表：情绪、事件类型、睡眠动作。
 *
 * <p><b>为什么集中在一处</b>：这些判定同时被写入侧（定 affect / eventKind）与召回侧
 * （按情绪加权）使用。词表分家会出现"写的时候算中性、召回时算负面"的静默偏差。</p>
 *
 * <p><b>为什么不用大模型</b>：这一步是每条观察都要跑的，成本必须为零、结果必须可复现；
 * 词表判定宁可粗一点，也不能让记忆写入依赖一次不确定的远程调用。</p>
 */
public final class LifeLexicon {

    /** 正向词（出现即加情绪价）。 */
    private static final List<String> POSITIVE = List.of(
            "笑", "高兴", "开心", "谢", "帮", "暖", "舒服", "喜欢", "夸", "送", "请客",
            "好吃", "安心", "松了", "亲近", "好客", "照顾", "答应", "守信", "称赞", "热闹");

    /** 负向词。 */
    private static final List<String> NEGATIVE = List.of(
            "冷", "疼", "骂", "吵", "怒", "哭", "怕", "欠", "骗", "打", "伤", "恨", "难受",
            "麻烦", "疑", "逼", "赶", "丢", "翻脸", "埋怨", "失望", "尴尬", "拒绝", "坏了");

    /** 睡眠动作词（大睡；小憩不算）。 */
    private static final List<String> SLEEP = List.of(
            "睡觉", "就寝", "卧床", "歇息", "入睡", "睡下", "安寝", "打烊睡");

    /** 冲突类词。 */
    private static final List<String> CONFLICT = List.of(
            "吵", "骂", "争", "翻脸", "动手", "拒绝", "埋怨", "逼");

    /** 帮助/赠予类词。 */
    private static final List<String> HELP = List.of(
            "帮", "送", "请客", "照顾", "借给", "扶", "救", "替");

    /** 承诺类词。 */
    private static final List<String> PROMISE = List.of(
            "答应", "保证", "我会", "一定", "说话算话", "包在我身上", "约好");

    /** 会面类词。 */
    private static final List<String> MEETING = List.of(
            "见", "碰头", "来访", "登门", "遇见", "碰上", "约在");

    private LifeLexicon() {
        // 纯静态工具
    }

    /**
     * 文本的情绪价（-2~2）。
     *
     * @param text 文本
     *
     * @return 情绪价；正=愉快，负=不愉快
     */
    public static int affectOf(String text) {
        if (text == null || text.isBlank()) {
            return 0;
        }
        String normalized = text.toLowerCase(Locale.ROOT);
        int positive = countHits(normalized, POSITIVE);
        int negative = countHits(normalized, NEGATIVE);
        int raw = positive - negative;
        if (raw == 0) {
            return 0;
        }
        int magnitude = Math.min(2, Math.abs(raw));
        return Integer.signum(raw) * magnitude;
    }

    /**
     * 唤醒度（0~1）：情绪越强、感叹/呼喊越多，越高。
     *
     * @param text   文本
     *
     * @param affect 情绪价（-2~2）
     *
     * @return 唤醒度
     */
    public static double arousalOf(String text, int affect) {
        double base = Math.min(1.0, Math.abs(affect) * 0.28);
        if (text == null) {
            return base;
        }
        long marks = text.chars().filter(ch -> ch == '！' || ch == '!').count();
        return Math.min(1.0, base + Math.min(0.4, marks * 0.12));
    }

    /**
     * 事件类型（写入时定，召回与渲染按类型区分语气）。
     *
     * @param text      文本
     *
     * @param importance 重要度
     *
     * @return promise / debt / conflict / help / meeting / dialogue / action / observation
     */
    public static String eventKindOf(String text, int importance) {
        String value = text == null ? "" : text;
        if (containsAny(value, PROMISE) || containsAny(value, List.of("欠", "还你", "还您", "借你"))) {
            return "promise";
        }
        if (containsAny(value, CONFLICT)) {
            return "conflict";
        }
        if (containsAny(value, HELP)) {
            return "help";
        }
        if (containsAny(value, MEETING)) {
            return "meeting";
        }
        if (value.contains("说") || value.contains("问") || value.contains("答") || value.contains("聊")) {
            return "dialogue";
        }
        return importance >= 4 ? "action" : "observation";
    }

    /**
     * 是否属于"大睡"动作。
     *
     * @param actionText 动作文本（可空）
     *
     * @return true=大睡
     */
    public static boolean isSleepAction(String actionText) {
        return actionText != null && containsAny(actionText, SLEEP);
    }

    /**
     * 文本是否包含任一关键词。
     *
     * @param text     文本
     *
     * @param keywords 关键词
     *
     * @return true=命中
     */
    public static boolean containsAny(String text, List<String> keywords) {
        if (text == null || text.isBlank()) {
            return false;
        }
        for (String keyword : keywords) {
            if (text.contains(keyword)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 统计命中次数（同一词重复出现只算一次）。
     *
     * @param text     文本
     *
     * @param keywords 关键词
     *
     * @return 命中词数
     */
    public static int countHits(String text, List<String> keywords) {
        int hits = 0;
        for (String keyword : keywords) {
            if (text.contains(keyword)) {
                hits++;
            }
        }
        return hits;
    }

    /**
     * 情绪基调（供印象使用）。
     *
     * @param affect 情绪价 -2~2
     *
     * @param impact 影响类型
     *
     * @return 基调词
     */
    public static String moodOf(int affect, String impact) {
        if ("hurt".equals(impact)) {
            return "cold";
        }
        if ("helped".equals(impact)) {
            return affect >= 0 ? "warm" : "wary";
        }
        if ("owed".equals(impact) || "owed_by".equals(impact)) {
            return "wary";
        }
        if (affect >= 1) {
            return "warm";
        }
        if (affect <= -1) {
            return "cold";
        }
        return "neutral";
    }

    /**
     * 印象分量（passing/remembered/formative/carried）。
     *
     * @param importance 重要度 1~5
     *
     * @param affectAbs  情绪强度 0~2
     *
     * @return 分量
     */
    public static String impactOf(int importance, int affectAbs) {
        int weight = importance + affectAbs;
        if (weight >= 6) {
            return "formative";
        }
        if (weight >= 4) {
            return "remembered";
        }
        return "passing";
    }

    /**
     * 影响类型（hurt/helped/owed/owed_by/none）。
     *
     * @param eventKind 事件类型
     *
     * @param affect    情绪价
     *
     * @return 影响类型
     */
    public static String impactKindOf(String eventKind, int affect) {
        if ("conflict".equals(eventKind)) {
            return "hurt";
        }
        if ("help".equals(eventKind)) {
            return "helped";
        }
        if ("promise".equals(eventKind)) {
            return affect < 0 ? "owed" : "owed_by";
        }
        return "none";
    }

    /**
     * 关键词集合的只读视图（测试与诊断用）。
     *
     * @return 睡眠词
     */
    public static Set<String> sleepWords() {
        return Set.copyOf(SLEEP);
    }
}
