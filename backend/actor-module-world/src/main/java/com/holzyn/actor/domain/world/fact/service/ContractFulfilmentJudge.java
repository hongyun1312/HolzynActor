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

package com.holzyn.actor.domain.world.fact.service;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 承诺「履行」判定器（D33）：从承诺原文与承诺人的行动流水里，判断这件事到底做没做。
 *
 * <p><b>为什么需要它</b>：{@code world_fact} 的 {@code contract} 过去只有「立」与「到期」
 * 两种结局——到期一律写 {@code expire}，理由恒为「到期自动失效」。于是角色许下的愿
 * 永远不会被「办完」，{@code world_fact_log} 里 {@code create 24 / expire 17 / update 1}，
 * 一条 {@code fulfilled} 都没有。角色与世界之间的承诺链在数据上是断的。</p>
 *
 * <p><b>为什么不问 AI</b>：这条判定每个游戏小时都要对「当日到期的契约」跑一遍，
 * 走 AI 既贵又不可复现；而承诺文本与行动文本本来就出自同一套语言，中文二元组的
 * Dice 相似度足以区分「把第一板豆腐留给旅行者」和「给旅行者端碗水」。判定错的方向
 * 也是可控的：<b>宁可判「没做」（照旧过期）也不轻易判「做了」</b>——把没做的事记成
 * 办完了，比没记录更伤真实感。</p>
 *
 * <p><b>判定三条件</b>（全部满足才算履行）：</p>
 * <ol>
 *   <li>相似度：承诺与行动的<b>字符二元组 Dice 系数</b> ≥ {@value #MIN_DICE}；</li>
 *   <li>重合量：至少 {@value #MIN_SHARED_GRAMS} 个二元组重合（防止两个短句偶然撞上一两个词）；</li>
 *   <li>交付语义：行动里出现「给/递/送/留/交给…」这类把东西交到别人手上的动词；
 *       且不出现「没给/忘了/没能」这类否定交付。</li>
 * </ol>
 *
 * <p>本类是纯函数（零 IO、零 Spring），方便单测穷举；真正的取数与落库在
 * {@link FactSweepService}。</p>
 */
public final class ContractFulfilmentJudge {

    /** 相似度下限（字符二元组 Dice）。0.25 ≈ 「一句话里有四分之一是同一串字」。 */
    static final double MIN_DICE = 0.25;

    /** 最少重合二元组数。 */
    static final int MIN_SHARED_GRAMS = 3;

    /** 交付语义动词（把承诺里的东西交出去）。 */
    private static final Pattern DELIVERY = Pattern.compile(
            "给|递给|送给|交给|拿给|端给|带给|捎给|留|备好|备下|装上|包好|摆上|送到|送过去|送去");

    /** 否定交付（说了但没做）。命中即否决，宁可不判履行。 */
    private static final Pattern NOT_DELIVERED = Pattern.compile(
            "(没|未|不曾|没能|忘记|忘了|没来得及)[^，。；！？]{0,6}(留|给|送|递|带|备|端)");

    private ContractFulfilmentJudge() {
    }

    /**
     * 在行动流水里找「兑现了这条承诺」的那一句。
     *
     * @param promiseText 承诺原文（{@code world_fact.state_text}）
     *
     * @param actionTexts 承诺人在承诺成立之后说过/做过的行动文本（按时间正序或倒序均可）
     *
     * @return 命中的行动原文；未命中返回 {@link Optional#empty()}
     */
    public static Optional<String> match(String promiseText, List<String> actionTexts) {
        if (promiseText == null || promiseText.isBlank() || actionTexts == null || actionTexts.isEmpty()) {
            return Optional.empty();
        }
        String promise = normalize(promiseText);
        if (promise.length() < 4) {
            // 太短的承诺（「好」「行」）没有可比对的内容，一律不判履行
            return Optional.empty();
        }
        Set<String> promiseGrams = bigrams(promise);
        String best = null;
        double bestScore = 0;
        for (String raw : actionTexts) {
            if (raw == null || raw.isBlank()) {
                continue;
            }
            String action = normalize(raw);
            if (action.length() < 4 || !DELIVERY.matcher(action).find()
                    || NOT_DELIVERED.matcher(action).find()) {
                continue;
            }
            Set<String> actionGrams = bigrams(action);
            int shared = 0;
            for (String g : promiseGrams) {
                if (actionGrams.contains(g)) {
                    shared++;
                }
            }
            if (shared < MIN_SHARED_GRAMS) {
                continue;
            }
            double score = dice(promiseGrams, actionGrams);
            if (score >= MIN_DICE && score > bestScore) {
                bestScore = score;
                best = raw;
            }
        }
        return best == null ? Optional.empty() : Optional.of(best);
    }

    /**
     * 字符二元组 Dice 系数。
     *
     * @param a 文本 A（已归一化）
     *
     * @param b 文本 B（已归一化）
     *
     * @return 0~1；任一侧为空返回 0
     */
    static double dice(Set<String> a, Set<String> b) {
        if (a.isEmpty() || b.isEmpty()) {
            return 0;
        }
        int shared = 0;
        for (String g : a) {
            if (b.contains(g)) {
                shared++;
            }
        }
        return 2.0 * shared / (a.size() + b.size());
    }

    /**
     * 字符二元组集合（只取汉字/字母/数字；标点与空白不参与）。
     *
     * @param normalized 已归一化文本
     *
     * @return 二元组集合
     */
    static Set<String> bigrams(String normalized) {
        Set<String> out = new HashSet<>();
        for (int i = 0; i + 1 < normalized.length(); i++) {
            out.add(normalized.substring(i, i + 2));
        }
        return out;
    }

    /**
     * 归一化：小写、只留汉字/字母/数字。
     *
     * <p><b>为什么丢掉标点</b>：承诺原文常带句读（「…留着，点上卤水。」），行动文本不带；
     * 标点参与比对会让同一句话因为一个逗号变成两个不重合的二元组。</p>
     *
     * @param text 原文
     *
     * @return 归一化文本（可能为空串）
     */
    static String normalize(String text) {
        if (text == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (Character.isLetterOrDigit(c)) {
                sb.append(Character.toLowerCase(c));
            }
        }
        return sb.toString();
    }

    /**
     * 从 {@code attributes_json} 里取承诺人（{@code parties[0]}）。
     *
     * <p>抽取层保证 {@code parties} 的第一个永远是「许下这句承诺的人」；D33 修过自指后
     * 数组里不会再有重复项，据此可以安全地取第一个作为行动流水的查询对象。</p>
     *
     * @param attributesJson 事实的结构化属性 JSON（可空）
     *
     * @return 承诺人 ref（如 {@code npc:11}）；取不到返回空串
     */
    public static String promisorOf(String attributesJson) {
        if (attributesJson == null || attributesJson.isBlank()) {
            return "";
        }
        int start = attributesJson.indexOf("\"parties\"");
        if (start < 0) {
            return "";
        }
        int bracket = attributesJson.indexOf('[', start);
        if (bracket < 0) {
            return "";
        }
        int end = attributesJson.indexOf(']', bracket);
        if (end < 0) {
            return "";
        }
        String array = attributesJson.substring(bracket + 1, end);
        List<String> items = new ArrayList<>();
        int i = 0;
        while (i < array.length()) {
            int open = array.indexOf('"', i);
            if (open < 0) {
                break;
            }
            int close = array.indexOf('"', open + 1);
            if (close < 0) {
                break;
            }
            items.add(array.substring(open + 1, close).trim());
            i = close + 1;
        }
        return items.isEmpty() ? "" : items.get(0).toLowerCase(Locale.ROOT);
    }
}
